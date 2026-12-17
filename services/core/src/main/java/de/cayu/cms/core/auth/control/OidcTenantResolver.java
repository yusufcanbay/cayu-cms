package de.cayu.cms.core.auth.control;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.logging.Log;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.OidcTenantConfigBuilder;
import io.quarkus.oidc.TenantConfigResolver;
import io.quarkus.oidc.runtime.OidcTenantConfig.ApplicationType;
import io.quarkus.oidc.runtime.OidcTenantConfig.TokenStateManager.Strategy;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.form.control.WebhookSender;

/**
 * Hands quarkus-oidc the provider of {@link OidcSettingsService} for the code flow (#33) — read on every sign-in, so a changed provider holds without a
 * restart. Without a provider: none, the default tenant is off and the request is refused.
 */
@ApplicationScoped
public class OidcTenantResolver implements TenantConfigResolver {

    /** Prefix of the tenant id; the rest names the provider, so quarkus-oidc builds a new tenant whenever the provider changes. */
    private static final String TENANT = "cayu-";
    /** Characters of the digest kept in the tenant id — enough to tell providers apart, not a secret. */
    private static final int TENANT_HASH_LENGTH = 16;
    private static final String HTTPS = "https:";
    /** Confirming an action by signing in again: its own path and tenant (application.properties guards the path too). */
    private static final String CONFIRM_PATH = "/api/auth/oidc/confirm";
    private static final String CONFIRM_TENANT = "-confirm";
    private static final String PROMPT = "prompt";
    private static final String LOGIN = "login";
    private static final String MAX_AGE = "max_age";
    /** max_age 0: an earlier sign-in at the provider never counts. */
    private static final String NOW = "0";
    /** The paths quarkus-oidc works on (application.properties guards them). */
    private static final String OIDC_PATHS = "/api/auth/oidc/";
    private static final String HMAC = "HmacSHA256";
    /** What each derived key is for: the state cookie of the way to the provider, the cookie with the ID token on the way back. */
    private static final String STATE_PURPOSE = "cayu-oidc-state";
    private static final String TOKENS_PURPOSE = "cayu-oidc-tokens";
    /** Length of the key of one start without a session key: 256 bits. */
    private static final int KEY_BYTES = 32;

    @Inject
    OidcSettingsService oidcSettingsService;

    @Inject
    OidcCheck oidcCheck;

    @Inject
    WebhookSender webhookSender;

    /** The admin's address: behind Caddy with https, the address the provider sends people back to must be https too. */
    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    /** The session key of the installation (CAYU_SESSION_KEY) the keys of the cookies of quarkus-oidc are made from; empty in development. */
    @ConfigProperty(name = "quarkus.http.auth.session.encryption-key")
    Optional<String> sessionKey;

    /**
     * The configuration built per tenant, handed out again as long as the provider stays the same: quarkus-oidc builds a tenant anew for every new
     * object — with new keys for its cookies, so the state of the step before could not be read any more and signing in would go round in circles.
     */
    private final Map<String, OidcTenantConfig> built = new ConcurrentHashMap<>();
    /** Without a session key (development, tests): one per start — a restart in the middle of signing in means signing in again. */
    private final String startKey = randomKey();

    @Override
    public Uni<OidcTenantConfig> resolve(final RoutingContext context, final OidcRequestContext<OidcTenantConfig> requestContext) {
        final String path = context.normalizedPath();
        if (!path.startsWith(OIDC_PATHS)) {
            // every other request: no provider to read — CaYu's own session counts there
            return Uni.createFrom().nullItem();
        }
        final boolean confirming = CONFIRM_PATH.equals(path);
        final Uni<Optional<OidcSettingsService.Provider>> active = this.oidcSettingsService.active();
        return active.flatMap(provider -> {
            if (provider.isEmpty()) {
                return Uni.createFrom().nullItem();
            }
            return this.configOf(provider.get(), confirming);
        });
    }

    /**
     * The tenant of the provider, built once. The installation's provider is found by discovery in quarkus-oidc; one set up in the admin gets its
     * endpoints from CaYu, checked like webhook addresses — refused, there is no provider (signing in is refused, the reason is in the log).
     */
    private Uni<OidcTenantConfig> configOf(final OidcSettingsService.Provider provider, final boolean confirming) {
        String tenant = TENANT + tenantHash(provider);
        if (confirming) {
            tenant = tenant + CONFIRM_TENANT;
        }
        final String id = tenant;
        final OidcTenantConfig known = this.built.get(id);
        if (known != null) {
            return Uni.createFrom().item(known);
        }
        if (provider.installed()) {
            return Uni.createFrom().item(this.built.computeIfAbsent(id, _ -> this.config(provider, id, confirming, null)));
        }
        final boolean allowPrivate = this.webhookSender.allowsPrivate();
        final Uni<OidcCheck.Endpoints> endpoints = Workers.blocking(() -> this.oidcCheck.endpoints(provider.issuer(), allowPrivate));
        return endpoints
                .map(checked -> this.built.computeIfAbsent(id, _ -> this.config(provider, id, confirming, checked)))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("oidc provider %s not used: %s", WebhookSender.serverOf(provider.issuer()), failure.getMessage());
                    return null;
                });
    }

    /**
     * Signing in, or — on its own path, as its own tenant — confirming: then the provider must ask for the password again ({@code prompt=login},
     * {@code max_age=0}, OpenID Connect Core 1.0 §3.1.2.1) and comes back to the confirming path.
     */
    private OidcTenantConfig config(final OidcSettingsService.Provider provider, final String tenant, final boolean confirming,
            final OidcCheck.Endpoints endpoints) {
        String redirectPath = OidcSettingsService.CALLBACK_PATH;
        Map<String, String> extra = Map.of();
        if (confirming) {
            redirectPath = CONFIRM_PATH;
            extra = Map.of(PROMPT, LOGIN, MAX_AGE, NOW);
        }
        final OidcTenantConfigBuilder builder = OidcTenantConfig.authServerUrl(provider.issuer());
        if (endpoints != null) {
            // the endpoints checked by CaYu, not those quarkus-oidc would read from the discovery document itself
            builder.discoveryEnabled(false).authorizationPath(endpoints.authorization()).tokenPath(endpoints.token()).jwksPath(endpoints.jwks());
        }
        return builder
                .tenantId(tenant)
                .applicationType(ApplicationType.WEB_APP)
                .clientId(provider.clientId())
                .credentials(provider.secret())
                .authentication()
                    .redirectPath(redirectPath)
                    .extraParams(extra)
                    .restorePathAfterRedirect(false)
                    .pkceRequired()
                    .nonceRequired()
                    .forceRedirectHttpsScheme(this.origins.getFirst().startsWith(HTTPS))
                    .stateSecret(this.keyFor(STATE_PURPOSE))
                    .end()
                // the token must come from the address stored, not from whatever issuer its discovery document claims: else a provider of
                // one's own could name the school's login as issuer and sign in as anyone connected to it (OpenID Connect Core 1.0 §3.1.3.7)
                .token()
                    .issuer(provider.issuer())
                    .end()
                // only the ID token is needed (who signed in), and its session lives only until CaYu's own starts: one small cookie
                .tokenStateManager()
                    .strategy(Strategy.ID_TOKEN)
                    .encryptionSecret(this.keyFor(TOKENS_PURPOSE))
                    .end()
                .build();
    }

    /** A key of its own for each cookie, made from the session key (HMAC-SHA256): the same after a restart, never the session key itself. */
    private String keyFor(final String purpose) {
        final String key = this.sessionKey.filter(text -> !text.isBlank()).orElse(this.startKey);
        try {
            final Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC));
            return HexFormat.of().formatHex(mac.doFinal(purpose.getBytes(StandardCharsets.UTF_8)));
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 missing", exception);
        }
    }

    private static String randomKey() {
        final byte[] bytes = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** A short digest of everything that makes the provider, the secret included — never the secret itself. */
    private static String tenantHash(final OidcSettingsService.Provider provider) {
        final String joined = String.join("\n", provider.issuer(), provider.clientId(), provider.secret());
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, TENANT_HASH_LENGTH);
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 missing", exception);
        }
    }
}
