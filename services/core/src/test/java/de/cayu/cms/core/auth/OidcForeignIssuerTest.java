package de.cayu.cms.core.auth;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.eclipse.microprofile.config.ConfigProvider;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.RestAssured;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.Role;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A provider of one's own that names the school's login as its issuer (its discovery document copied from the real Keycloak): signing in over it
 * must not give the session of a person connected to the school's login — the token must come from the address stored, not from the claimed issuer.
 */
@QuarkusTest
@TestProfile(OidcForeignIssuerTest.WithForeignProvider.class)
class OidcForeignIssuerTest {

    private static final String REALM = "/realms/quarkus";
    /** Client and user the Dev Services Keycloak brings along (password = name). */
    private static final String CLIENT = "quarkus-app";
    private static final String CLIENT_SECRET = "secret";
    private static final String USER = "alice";
    /** A free port next to the test server (8091) for the provider of one's own. */
    private static final int FOREIGN_PORT = 8094;
    private static final String DISCOVERY = "/.well-known/openid-configuration";
    private static final String CAYU_SESSION = "quarkus-credential";
    /** The page CaYu shows after a sign-in that worked. */
    private static final String INTO_ADMIN = "url=/admin/\"";
    private static final int FOUND = 302;
    private static final int OK = 200;
    /** Characters of a random id in the names of test people. */
    private static final int NAME_SUFFIX = 6;
    private static final String BASE = "http://localhost:8091";

    private static final HttpServer FOREIGN = startForeign();
    /** Keycloak's address, read in the test (the threads of the provider of one's own see no Quarkus config). */
    private static volatile String school;

    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    public static class WithForeignProvider implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // the default tenant on only here: without it Dev Services start no Keycloak; the provider stored is the one of one's own
            return Map.of("quarkus.keycloak.devservices.enabled", "true", "quarkus.oidc.tenant-enabled", "true",
                    "cayu.oidc.issuer", "http://localhost:" + FOREIGN_PORT + REALM, "cayu.oidc.client-id", CLIENT, "cayu.oidc.secret", CLIENT_SECRET);
        }
    }

    @AfterAll
    static void stopForeign() {
        FOREIGN.stop(0);
    }

    @Test
    void aProviderClaimingTheSchoolsIssuerSignsNobodyIn() throws Throwable {
        // the owner is connected to the school's real login (Keycloak), the provider stored names that one as its issuer
        school = keycloak() + REALM;
        final AppUser owner = this.owner(school, this.subjectOfAlice());
        try {
            final Map<String, String> answer = this.signInAtProvider();
            // refused by quarkus-oidc already (the "iss" of the answer is not the address stored): no page into the admin, no session
            assertThat(answer.get("page")).doesNotContain(INTO_ADMIN);
            assertThat(answer).doesNotContainKey(CAYU_SESSION);
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                    .flatMap(session -> session.find(AppUser.class, owner.getId()).call(session::remove))));
        }
    }

    /** Serves the discovery document of the real Keycloak unchanged under its own address — issuer and endpoints are Keycloak's. */
    private static HttpServer startForeign() {
        try {
            final HttpServer server = HttpServer.create(new InetSocketAddress("localhost", FOREIGN_PORT), 0);
            server.createContext(REALM + DISCOVERY, exchange -> {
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

    private static String keycloak() {
        return ConfigProvider.getConfig().getValue("keycloak.url", String.class);
    }

    private AppUser owner(final String issuer, final String subject) throws Throwable {
        final AppUser user = new AppUser();
        user.setName("OIDC " + UUID.randomUUID().toString().substring(0, NAME_SUFFIX));
        user.setMainRole(Role.ADMIN);
        user.becomeOwner();
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.persist(user).flatMap(_ -> session.persist(OidcLogin.of(user, issuer, subject))))));
        return user;
    }

    /** What a browser does: CaYu sends it to the provider, alice signs in there, back at CaYu; CaYu's cookies and, under "page", the page shown. */
    private Map<String, String> signInAtProvider() throws Exception {
        final Map<String, String> cayu = new HashMap<>();
        final HttpResponse<String> start = this.get(BASE + "/api/auth/oidc/login", cayu);
        assertThat(start.statusCode()).isEqualTo(FOUND);
        final Map<String, String> provider = new HashMap<>();
        final HttpResponse<String> form = this.get(start.headers().firstValue("Location").orElseThrow(), provider);
        final String action = Jsoup.parse(form.body()).selectFirst("form#kc-form-login").attr("action");
        final HttpRequest login = HttpRequest.newBuilder(URI.create(action)).header("Content-Type", "application/x-www-form-urlencoded")
                .header("Cookie", cookieHeader(provider)).POST(HttpRequest.BodyPublishers.ofString("username=" + USER + "&password=" + USER)).build();
        final HttpResponse<String> back = this.client.send(login, HttpResponse.BodyHandlers.ofString());
        assertThat(back.statusCode()).isEqualTo(FOUND);
        String location = back.headers().firstValue("Location").orElseThrow();
        HttpResponse<String> answer;
        do {
            answer = this.get(location, cayu);
            location = answer.headers().firstValue("Location").map(next -> URI.create(BASE).resolve(next).toString()).orElse(null);
        } while (answer.statusCode() == FOUND);
        cayu.put("page", answer.body());
        return cayu;
    }

    private HttpResponse<String> get(final String address, final Map<String, String> cookies) throws Exception {
        final HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address)).GET();
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookieHeader(cookies));
        }
        final HttpResponse<String> answer = this.client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        for (final String set : answer.headers().allValues("Set-Cookie")) {
            final HttpCookie cookie = HttpCookie.parse(set).getFirst();
            cookies.put(cookie.getName(), cookie.getValue());
        }
        return answer;
    }

    private static String cookieHeader(final Map<String, String> cookies) {
        return cookies.entrySet().stream().map(cookie -> cookie.getKey() + "=" + cookie.getValue()).collect(Collectors.joining("; "));
    }

    /** The fixed id of alice at Keycloak, from an ID token of her own. */
    private String subjectOfAlice() {
        final String idToken = RestAssured.given().formParam("grant_type", "password").formParam("client_id", CLIENT).formParam("client_secret", CLIENT_SECRET)
                .formParam("username", USER).formParam("password", USER).formParam("scope", "openid")
                .when().post(keycloak() + REALM + "/protocol/openid-connect/token").then().statusCode(OK).extract().path("id_token");
        final String payload = idToken.split("\\.")[1];
        final JsonNode claims = JsonMapper.builder().build().readTree(new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8));
        return claims.path("sub").asString();
    }
}
