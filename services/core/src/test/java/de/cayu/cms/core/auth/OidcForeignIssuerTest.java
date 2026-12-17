package de.cayu.cms.core.auth;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import de.cayu.cms.core.auth.entity.AppUser;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A provider of one's own that names the school's login as its issuer (its discovery document copied from the real Keycloak): signing in over it
 * must not give the session of a person connected to the school's login — the token must come from the address stored, not from the claimed issuer.
 */
@QuarkusTest
@TestProfile(OidcForeignIssuerTest.WithForeignProvider.class)
class OidcForeignIssuerTest {

    /** A free port next to the test server (8091) for the provider of one's own. */
    private static final int FOREIGN_PORT = 8094;
    private static final String DISCOVERY = "/.well-known/openid-configuration";
    private static final int OK = 200;

    private static final HttpServer FOREIGN = startForeign();
    /** Keycloak's address, read in the test (the threads of the provider of one's own see no Quarkus config). */
    private static volatile String school;

    public static class WithForeignProvider implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // the default tenant on only here: without it Dev Services start no Keycloak; the provider stored is the one of one's own
            return Map.of("quarkus.keycloak.devservices.enabled", "true", "quarkus.oidc.tenant-enabled", "true",
                    "cayu.oidc.issuer", "http://localhost:" + FOREIGN_PORT + OidcBrowser.REALM, "cayu.oidc.client-id", OidcBrowser.CLIENT,
                    "cayu.oidc.secret", OidcBrowser.CLIENT_SECRET);
        }
    }

    @AfterAll
    static void stopForeign() {
        FOREIGN.stop(0);
    }

    @Test
    void aProviderClaimingTheSchoolsIssuerSignsNobodyIn() throws Throwable {
        // the owner is connected to the school's real login (Keycloak), the provider stored names that one as its issuer
        school = OidcBrowser.keycloakIssuer();
        final AppUser owner = OidcBrowser.connected(school, true);
        try {
            final Map<String, String> answer = new OidcBrowser().signIn();
            // refused by quarkus-oidc already (the "iss" of the answer is not the address stored): no page into the admin, no session
            assertThat(answer.get("page")).doesNotContain(OidcBrowser.INTO_ADMIN);
            assertThat(answer).doesNotContainKey(OidcBrowser.CAYU_SESSION);
        } finally {
            OidcBrowser.remove(owner);
        }
    }

    /** Serves the discovery document of the real Keycloak unchanged under its own address — issuer and endpoints are Keycloak's. */
    private static HttpServer startForeign() {
        try {
            final HttpServer server = HttpServer.create(new InetSocketAddress("localhost", FOREIGN_PORT), 0);
            server.createContext(OidcBrowser.REALM + DISCOVERY, exchange -> {
                final byte[] body = keycloakDiscovery();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(OK, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return server;
        } catch (final IOException exception) {
            throw new IllegalStateException("provider of one's own not started", exception);
        }
    }

    private static byte[] keycloakDiscovery() throws IOException {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(school + DISCOVERY)).build();
        try {
            return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray()).body();
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("discovery document of Keycloak not fetched", exception);
        }
    }
}
