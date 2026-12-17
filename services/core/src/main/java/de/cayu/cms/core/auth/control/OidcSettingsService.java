package de.cayu.cms.core.auth.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.boundary.OidcSettingsDto;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.mail.control.SecretBox;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The OIDC provider of the installation (#33): given by the installation (CAYU_OIDC_*) — then it holds and the admin cannot change it, so a central
 * place running many installations decides alone — else the one set in the admin (site setting "oidc", secret sealed by {@link SecretBox}), else none.
 * Changing it needs no restart.
 */
@ApplicationScoped
public class OidcSettingsService {

    public static final String KEY = "oidc";
    public static final String ADMIN = "admin";
    public static final String INSTALLATION = "installation";
    public static final String NONE = "none";
    /** Where the provider sends people back to; entered at the provider. */
    public static final String CALLBACK_PATH = "/api/auth/oidc/callback";
    /** Names in the setting {@value #KEY}; the secret is kept sealed (SecretBox). */
    private static final String ISSUER = "issuer";
    private static final String CLIENT_ID = "clientId";
    private static final String SECRET = "secret";
    private static final String NAME = "name";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SecretBox secretBox;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    OidcCheck oidcCheck;

    @Inject
    SignInWays signInWays;

    @ConfigProperty(name = "cayu.oidc.issuer")
    Optional<String> installedIssuer;

    @ConfigProperty(name = "cayu.oidc.client-id")
    Optional<String> installedClientId;

    @ConfigProperty(name = "cayu.oidc.secret")
    Optional<String> installedSecret;

    @ConfigProperty(name = "cayu.oidc.name")
    Optional<String> installedName;

    /** The admin's address — the first of the passkey origins — the callback lies under. */
    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    /**
     * A provider with its secret in plain — only for signing in, never handed out. {@code installed}: given by the installation (CAYU_OIDC_*), whose
     * addresses the server's owner chose; otherwise set up in the admin, so its endpoints are checked before CaYu calls them (OidcCheck.endpoints).
     */
    public record Provider(String issuer, String clientId, String secret, String name, boolean installed) {
    }

    /** What the admin shows: the provider of the installation, else the one set there, else none — never a secret. */
    @WithSession
    public Uni<OidcSettingsDto> get() {
        return this.siteSettingRepository.findById(KEY).map(this::toDto);
    }

    /** The provider people sign in with: set up and not switched off in the ways to sign in (SignInWays). */
    @WithSession
    public Uni<Optional<Provider>> active() {
        final Uni<SignInWays.Ways> ways = this.signInWays.current();
        return ways.flatMap(allowed -> {
            if (!allowed.oidc()) {
                return Uni.createFrom().item(Optional.<Provider>empty());
            }
            return this.provider();
        });
    }

    /** The provider set up (complete, with a secret that can be opened) — switched off or not. */
    @WithSession
    public Uni<Optional<Provider>> provider() {
        final Optional<Provider> installed = this.installed();
        if (installed.isPresent()) {
            return Uni.createFrom().item(installed);
        }
        return this.siteSettingRepository.findById(KEY).map(setting -> this.stored(setting)
                .filter(provider -> provider.secret() != null));
    }

    /**
     * Saves the provider; refused while the installation gives one, and for an address CaYu must not fetch from (OidcCheck: https, not the own
     * network). The stored secret is only kept for the same issuer and client.
     */
    public Uni<OidcSettingsDto> save(final OidcSettingsDto given) {
        if (this.installed().isPresent()) {
            return Uni.createFrom().failure(ApiErrors.conflict("oidc.installation"));
        }
        final Uni<String> problem = this.oidcCheck.problem(given.issuer().strip());
        return problem.flatMap(found -> {
            if (found != null) {
                return Uni.createFrom().failure(ApiErrors.badRequest(found));
            }
            return this.store(given);
        });
    }

    /** The address checked: stored. */
    @WithTransaction
    Uni<OidcSettingsDto> store(final OidcSettingsDto given) {
        return this.siteSettingRepository.findById(KEY)
                .flatMap(existing -> this.siteSettingRepository.upsert(KEY, this.value(given, existing)))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(_ -> Log.infof("oidc provider saved: %s", given.issuer()))
                .map(this::toDto);
    }

    /** No provider set in the admin any more (the installation's, if it gives one, stays). */
    @WithTransaction
    public Uni<OidcSettingsDto> reset() {
        return this.siteSettingRepository.deleteById(KEY)
                .call(deleted -> deleted ? this.auditService.record(AuditAction.DELETED, AuditEntity.SITE_SETTING, KEY) : Uni.createFrom().voidItem())
                .invoke(_ -> Log.infof("oidc provider of the admin removed"))
                .map(ignored -> this.toDto(null));
    }

    /** The provider of the installation: only when issuer, client and secret are all given — a half one is no provider. */
    private Optional<Provider> installed() {
        final Optional<String> issuer = filled(this.installedIssuer);
        final Optional<String> clientId = filled(this.installedClientId);
        final Optional<String> secret = filled(this.installedSecret);
        if (issuer.isEmpty() || clientId.isEmpty() || secret.isEmpty()) {
            return Optional.empty();
        }
        final String name = filled(this.installedName).orElseGet(() -> hostOf(issuer.get()));
        return Optional.of(new Provider(issuer.get(), clientId.get(), secret.get(), name, true));
    }

    private Optional<Provider> stored(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            return Optional.empty();
        }
        final JsonNode value = setting.getValue();
        final String secret = this.secretBox.open(textOrNull(value, SECRET));
        return Optional.of(new Provider(value.path(ISSUER).asString(), value.path(CLIENT_ID).asString(), secret, value.path(NAME).asString(), false));
    }

    private ObjectNode value(final OidcSettingsDto given, final SiteSetting existing) {
        final String issuer = given.issuer().strip();
        final String clientId = given.clientId().strip();
        final ObjectNode value = this.objectMapper.createObjectNode()
                .put(ISSUER, issuer)
                .put(CLIENT_ID, clientId)
                .put(NAME, given.name().strip());
        final String sealed = this.secretBox.resealed(given.secret(), this.keptSecret(existing, issuer, clientId));
        if (sealed != null) {
            value.put(SECRET, sealed);
        }
        return value;
    }

    /** The stored secret (sealed) if it was given for this issuer and client — whoever changes either types the secret again. */
    private String keptSecret(final SiteSetting existing, final String issuer, final String clientId) {
        if (existing == null || existing.getValue() == null) {
            return null;
        }
        final JsonNode value = existing.getValue();
        if (issuer.equals(value.path(ISSUER).asString()) && clientId.equals(value.path(CLIENT_ID).asString())) {
            return textOrNull(value, SECRET);
        }
        return null;
    }

    private OidcSettingsDto toDto(final SiteSetting setting) {
        final String redirectUri = this.origins.getFirst() + CALLBACK_PATH;
        final Optional<Provider> installed = this.installed();
        if (installed.isPresent()) {
            final Provider provider = installed.get();
            return new OidcSettingsDto(provider.issuer(), provider.clientId(), null, provider.name(), true, INSTALLATION, redirectUri);
        }
        final Optional<Provider> stored = this.stored(setting);
        if (stored.isEmpty()) {
            return new OidcSettingsDto("", "", null, "", false, NONE, redirectUri);
        }
        final Provider provider = stored.get();
        // a secret sealed with another key cannot be used: it counts as missing, so it is typed in again
        return new OidcSettingsDto(provider.issuer(), provider.clientId(), null, provider.name(), provider.secret() != null, ADMIN, redirectUri);
    }

    private static Optional<String> filled(final Optional<String> text) {
        return text.map(String::strip).filter(stripped -> !stripped.isEmpty());
    }

    private static String hostOf(final String issuer) {
        final String host = URI.create(issuer).getHost();
        if (host == null) {
            return issuer;
        }
        return host;
    }

    private static String textOrNull(final JsonNode value, final String field) {
        final JsonNode node = value.get(field);
        if (node == null || !node.isString() || node.asString().isEmpty()) {
            return null;
        }
        return node.asString();
    }
}
