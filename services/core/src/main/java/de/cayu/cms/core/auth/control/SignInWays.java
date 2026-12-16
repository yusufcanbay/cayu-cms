package de.cayu.cms.core.auth.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.PasswordLogin;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The allowed ways to sign in (setting {@value #KEY}): password + code and the login of the school or company (OIDC, ticket #33), each on or off, freely
 * combined; a passkey always works (the owner needs one). Both on unless switched off. Password + code off: refused everywhere — signing in,
 * confirming, setting it up — so nothing can be guessed from outside. The login off: treated as not set up (no button, no connecting, no confirming).
 * What is stored stays: switched on again, it works again. Belongs to the installation, not to the content: not part of an export or a website
 * template.
 */
@ApplicationScoped
public class SignInWays {

    public static final String KEY = "signInWays";
    /** Password + code asked for while it is switched off. */
    public static final String PASSWORD_OFF = "auth.passwordOff";
    /** Switching a way off refused: someone would have no way in left (their names in {@value #NAMES}). */
    static final String BLOCKED = "auth.signInWaysBlocked";
    /** In the details of {@value #BLOCKED}: the names of the people without a way in, comma separated. */
    static final String NAMES = "names";
    /** The names in the setting {@value #KEY}. */
    private static final String PASSWORD = "password";
    private static final String OIDC = "oidc";
    /** Between the names in {@value #NAMES}. */
    private static final String NAME_SEPARATOR = ", ";

    /** The two switches; a passkey is no switch, it always works. */
    public record Ways(boolean password, boolean oidc) {

        /** Nothing switched off. */
        public static final Ways ALL = new Ways(true, true);
    }

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PasswordLoginRepository passwordLoginRepository;

    @Inject
    OidcLoginRepository oidcLoginRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** In the caller's session, or in its own (signing in has none). */
    @WithSession
    public Uni<Ways> current() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(SignInWays::toWays);
    }

    /** Whether password + code is allowed. */
    public Uni<Boolean> passwordAllowed() {
        return this.current().map(Ways::password);
    }

    /** Fails with {@value #PASSWORD_OFF} while password + code is off — checked first, before any name, password or invitation is looked at. */
    public Uni<Void> requirePasswordAllowed() {
        final Uni<Boolean> allowed = this.passwordAllowed();
        return allowed.invoke(on -> {
            if (!on) {
                throw ApiErrors.forbidden(PASSWORD_OFF);
            }
        }).replaceWithVoid();
    }

    /** Saved only while everyone keeps a way in: a passkey, password + code if it stays on, the login if it stays on. */
    @WithTransaction
    public Uni<Ways> save(final Ways ways) {
        final Uni<List<PasswordLogin>> withPassword = this.passwordLoginRepository.listWithoutPasskey();
        final Uni<List<OidcLogin>> withOidc = this.oidcLoginRepository.listWithoutPasskey();
        final Uni<?> stored = withPassword.flatMap(passwords -> withOidc.invoke(logins -> requireWayLeft(ways, passwords, logins)))
                .chain(() -> this.store(ways));
        return stored
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("ways to sign in: password + code %s, login %s", onOff(ways.password()), onOff(ways.oidc())))
                .replaceWith(ways);
    }

    /** Nothing switched off: no setting at all, like a new installation. */
    private Uni<?> store(final Ways ways) {
        if (ways.equals(Ways.ALL)) {
            return this.siteSettingRepository.deleteById(KEY);
        }
        final ObjectNode value = this.objectMapper.createObjectNode().put(PASSWORD, ways.password()).put(OIDC, ways.oidc());
        return this.siteSettingRepository.upsert(KEY, value);
    }

    private static Ways toWays(final SiteSetting setting) {
        if (setting == null) {
            return Ways.ALL;
        }
        final JsonNode value = setting.getValue();
        return new Ways(value.path(PASSWORD).asBoolean(true), value.path(OIDC).asBoolean(true));
    }

    /**
     * The people without a passkey keep a way in: with password + code it must stay on — or their login must stay on; the same the other way round. Only
     * the switches count, not whether the login is set up right now (else an admin could not save while the login is being changed). Fails naming the
     * others.
     */
    static void requireWayLeft(final Ways ways, final List<PasswordLogin> withPassword, final List<OidcLogin> withOidc) {
        final boolean oidcWorks = ways.oidc();
        final Set<UUID> connected = withOidc.stream().map(login -> login.getUser().getId()).collect(Collectors.toSet());
        final Set<UUID> password = withPassword.stream().map(login -> login.getUser().getId()).collect(Collectors.toSet());
        final TreeSet<String> locked = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (final PasswordLogin login : withPassword) {
            final boolean byLogin = oidcWorks && connected.contains(login.getUser().getId());
            if (!ways.password() && !byLogin) {
                locked.add(login.getUser().getName());
            }
        }
        for (final OidcLogin login : withOidc) {
            final boolean byPassword = ways.password() && password.contains(login.getUser().getId());
            if (!oidcWorks && !byPassword) {
                locked.add(login.getUser().getName());
            }
        }
        if (locked.isEmpty()) {
            return;
        }
        Log.infof("ways to sign in refused: %d person(s) would have no way in", locked.size());
        throw ApiErrors.conflict(BLOCKED, Map.of(NAMES, String.join(NAME_SEPARATOR, locked)));
    }

    private static String onOff(final boolean on) {
        if (on) {
            return "on";
        }
        return "off";
    }
}
