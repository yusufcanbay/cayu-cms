package de.cayu.cms.core.auth.control;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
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

    @Inject
    OidcSettingsService oidcSettingsService;

    /** The admin's address: behind Caddy with https, the address the provider sends people back to must be https too. */
    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    @Override
    public Uni<OidcTenantConfig> resolve(final RoutingContext context, final OidcRequestContext<OidcTenantConfig> requestContext) {
        final Uni<Optional<OidcSettingsService.Provider>> active = this.oidcSettingsService.active();
        return active.map(provider -> provider.map(this::config).orElse(null));
    }

    private OidcTenantConfig config(final OidcSettingsService.Provider provider) {
        return OidcTenantConfig.authServerUrl(provider.issuer())
                .tenantId(TENANT + tenantHash(provider))
                .applicationType(ApplicationType.WEB_APP)
                .clientId(provider.clientId())
                .credentials(provider.secret())
                .authentication()
                    .redirectPath(OidcSettingsService.CALLBACK_PATH)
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
