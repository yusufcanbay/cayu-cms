package de.cayu.cms.core.auth.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.PasswordLogin;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The switch "sign in only with a passkey" (setting {@value #KEY}): off unless it was switched on. While on, password + code is refused everywhere — signing
 * in, confirming, setting it up — so nothing can be guessed from outside. The stored logins stay: switched off, they work again. Belongs to the
 * installation, not to the content: not part of an export or a website template.
 */
@ApplicationScoped
public class PasskeyOnlySettings {

    public static final String KEY = "passkeyOnly";
    /** Password + code asked for while only passkeys are allowed. */
    public static final String PASSKEY_ONLY = "auth.passkeyOnly";
    /** Switching on refused: someone signs in with password + code only (their names in {@value #NAMES}). */
    static final String BLOCKED = "auth.passkeyOnlyBlocked";
    /** In the details of {@value #BLOCKED}: the names of the people without a passkey, comma separated. */
    static final String NAMES = "names";
    /** The name in the setting {@value #KEY}. */
    private static final String ENABLED = "enabled";
    /** Between the names in {@value #NAMES}. */
    private static final String NAME_SEPARATOR = ", ";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PasswordLoginRepository loginRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** In the caller's session, or in its own (signing in has none). */
    @WithSession
    public Uni<Boolean> enabled() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(found -> found != null && found.getValue().path(ENABLED).asBoolean(false));
    }

    /** Fails with {@value #PASSKEY_ONLY} while only passkeys are allowed — checked first, before any name, password or invitation is looked at. */
    public Uni<Void> requirePasswordAllowed() {
        final Uni<Boolean> enabled = this.enabled();
        return enabled.invoke(on -> {
            if (on) {
                throw ApiErrors.forbidden(PASSKEY_ONLY);
            }
        }).replaceWithVoid();
    }

    /** Switched on only while every person with password + code has a passkey too — else nobody could get in without one. */
    @WithTransaction
    public Uni<Boolean> save(final boolean enabled) {
        final Uni<?> stored;
        if (enabled) {
            final Uni<List<PasswordLogin>> passwordOnly = this.loginRepository.listWithoutPasskey();
            stored = passwordOnly
                    .invoke(PasskeyOnlySettings::requireNone)
                    .chain(() -> this.siteSettingRepository.upsert(KEY, this.value()));
        } else {
            stored = this.siteSettingRepository.deleteById(KEY);
        }
        return stored
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("sign-in only with a passkey: %s", enabled ? "on" : "off"))
                .replaceWith(enabled);
    }

    private ObjectNode value() {
        return this.objectMapper.createObjectNode().put(ENABLED, true);
    }

    private static void requireNone(final List<PasswordLogin> passwordOnly) {
        if (passwordOnly.isEmpty()) {
            return;
        }
        final List<String> names = passwordOnly.stream().map(login -> login.getUser().getName()).toList();
        final String joined = String.join(NAME_SEPARATOR, names);
        Log.infof("sign-in only with a passkey refused: %d person(s) without a passkey", names.size());
        throw ApiErrors.conflict(BLOCKED, Map.of(NAMES, joined));
    }
}
