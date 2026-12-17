package de.cayu.cms.core.auth;

import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.auth.boundary.OidcSettingsDto;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.entity.AppUser;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A provider set up in the admin (not by the installation): CaYu fetches its discovery document itself, checks every endpoint like a webhook address
 * and hands quarkus-oidc these — signing in over them works as with discovery. The installation allows its own network here (the Keycloak runs on this
 * machine); the refusal of endpoints in it is tested in OidcCheckFetchTest.
 */
@QuarkusTest
@TestProfile(OidcAdminProviderTest.WithKeycloakSetUpInTheAdmin.class)
class OidcAdminProviderTest {

    @Inject
    OidcSettingsService oidcSettingsService;

    public static class WithKeycloakSetUpInTheAdmin implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // the default tenant on only here: without it Dev Services start no Keycloak; no provider of the installation
            return Map.of("quarkus.keycloak.devservices.enabled", "true", "quarkus.oidc.tenant-enabled", "true", "cayu.webhook.allow-private", "true");
        }
    }

    @Test
    void signingInWorksOverTheEndpointsCayuChecked() throws Throwable {
        final String issuer = OidcBrowser.keycloakIssuer();
        final OidcSettingsDto provider = new OidcSettingsDto(issuer, OidcBrowser.CLIENT, OidcBrowser.CLIENT_SECRET, "Schule", null, null, null);
        VertxContextSupport.subscribeAndAwait(() -> this.oidcSettingsService.save(provider));
        final AppUser person = OidcBrowser.connected(issuer, false);
        try {
            final Map<String, String> answer = new OidcBrowser().signIn();
            assertThat(answer.get("page")).contains(OidcBrowser.INTO_ADMIN);
            assertThat(answer.get(OidcBrowser.CAYU_SESSION)).isNotEmpty();
        } finally {
            OidcBrowser.remove(person);
            VertxContextSupport.subscribeAndAwait(() -> this.oidcSettingsService.reset());
        }
    }
}
