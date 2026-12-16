package de.cayu.cms.core.auth.control;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.TenantConfigResolver;
import io.quarkus.oidc.runtime.OidcTenantConfig.ApplicationType;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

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

    @Inject
    OidcSettingsService oidcSettingsService;

    /** The admin's address: behind Caddy with https, the address the provider sends people back to must be https too. */
    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    @Override
    public Uni<OidcTenantConfig> resolve(final RoutingContext context, final OidcRequestContext<OidcTenantConfig> requestContext) {
        final boolean confirming = CONFIRM_PATH.equals(context.normalizedPath());
        final Uni<Optional<OidcSettingsService.Provider>> active = this.oidcSettingsService.active();
        return active.map(provider -> provider.map(found -> this.config(found, confirming)).orElse(null));
    }

    /**
     * Signing in, or — on its own path, as its own tenant — confirming: then the provider must ask for the password again ({@code prompt=login},
     * {@code max_age=0}, OpenID Connect Core 1.0 §3.1.2.1) and comes back to the confirming path.
     */
    private OidcTenantConfig config(final OidcSettingsService.Provider provider, final boolean confirming) {
        String tenant = TENANT + tenantHash(provider);
        String redirectPath = OidcSettingsService.CALLBACK_PATH;
        Map<String, String> extra = Map.of();
        if (confirming) {
            tenant = tenant + CONFIRM_TENANT;
            redirectPath = CONFIRM_PATH;
            extra = Map.of(PROMPT, LOGIN, MAX_AGE, NOW);
        }
        return OidcTenantConfig.authServerUrl(provider.issuer())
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
                    .end()
                .build();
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
