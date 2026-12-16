package de.cayu.cms.core.auth;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.HttpCookie;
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

import org.eclipse.microprofile.config.ConfigProvider;
import org.jsoup.Jsoup;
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
 * The whole way over a real provider (Keycloak of Quarkus Dev Services, realm "quarkus", user alice): to the provider, sign in there, back — a
 * connected person gets CaYu's session, anyone else the answer of every failed sign-in; the session of quarkus-oidc never stays.
 */
@QuarkusTest
@TestProfile(OidcFlowTest.WithKeycloak.class)
class OidcFlowTest {

    private static final String REALM = "/realms/quarkus";
    /** Client and user the Dev Services Keycloak brings along. */
    private static final String CLIENT = "quarkus-app";
    private static final String CLIENT_SECRET = "secret";
    private static final String USER = "alice";
    /** CaYu's session cookie (quarkus.webauthn.cookie-name default) and the one of quarkus-oidc, which must not stay. */
    private static final String CAYU_SESSION = "quarkus-credential";
    private static final String OIDC_SESSION = "q_session";
    private static final int FOUND = 302;
    private static final int OK = 200;
    /** The test server (quarkus.http.test-port, the origin of the tests). */
    private static final String BASE = "http://localhost:8091";

    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    public static class WithKeycloak implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // the default tenant on only here: without it Dev Services start no Keycloak
            return Map.of("quarkus.keycloak.devservices.enabled", "true", "quarkus.oidc.tenant-enabled", "true",
                    "quarkus.log.category.\"io.quarkus.oidc\".level", "DEBUG",
                    "cayu.oidc.issuer", "${keycloak.url}" + REALM, "cayu.oidc.client-id", CLIENT, "cayu.oidc.secret", CLIENT_SECRET);
        }
    }

    @Test
    void connectedPersonGetsCayusSessionOthersAreRefused() throws Throwable {
        // not connected yet: the answer of every failed sign-in, no session at all
        final Map<String, String> refused = this.signInAtProvider();
        assertThat(refused.get("page")).contains("/admin/?signIn=failed");
        assertThat(refused).doesNotContainKey(CAYU_SESSION);

        final AppUser person = this.connected(this.subjectOfAlice());
        try {
            final Map<String, String> signedIn = this.signInAtProvider();
            assertThat(signedIn.get("page")).contains("url=/admin/\"");
            assertThat(signedIn.get(CAYU_SESSION)).isNotEmpty();
            assertThat(signedIn.get(OIDC_SESSION)).isNullOrEmpty();
            RestAssured.given().cookie(CAYU_SESSION, signedIn.get(CAYU_SESSION)).when().get("/api/auth/me")
                    .then().statusCode(OK).body("name", org.hamcrest.Matchers.is(person.getName()));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                    .flatMap(session -> session.find(AppUser.class, person.getId()).call(session::remove))));
        }
    }

    /**
     * What a browser does: CaYu sends it to the provider, alice signs in there, the provider sends it back. Returns CaYu's cookies at the end and,
     * under "page", the page shown.
     */
    private Map<String, String> signInAtProvider() throws Exception {
        final Map<String, String> cayu = new HashMap<>();
        final HttpResponse<String> start = this.get(BASE + "/api/auth/oidc/login", cayu);
        assertThat(start.statusCode()).isEqualTo(FOUND);

        final Map<String, String> provider = new HashMap<>();
        final HttpResponse<String> form = this.get(start.headers().firstValue("Location").orElseThrow(), provider);
        final String action = Jsoup.parse(form.body()).selectFirst("form#kc-form-login").attr("action");
        final String typed = "username=" + USER + "&password=" + USER;
        final HttpRequest login = HttpRequest.newBuilder(URI.create(action)).header("Content-Type", "application/x-www-form-urlencoded")
                .header("Cookie", cookieHeader(provider)).POST(HttpRequest.BodyPublishers.ofString(typed)).build();
        final HttpResponse<String> back = this.client.send(login, HttpResponse.BodyHandlers.ofString());
        assertThat(back.statusCode()).isEqualTo(FOUND);

        // back at CaYu, as long as CaYu sends the browser on (quarkus-oidc first drops code and state from the address)
        String location = back.headers().firstValue("Location").orElseThrow();
        HttpResponse<String> answer;
        do {
            answer = this.get(location, cayu);
            location = answer.headers().firstValue("Location").map(next -> URI.create(BASE).resolve(next).toString()).orElse(null);
        } while (answer.statusCode() == FOUND);
        assertThat(answer.statusCode()).isEqualTo(OK);
        cayu.put("page", answer.body());
        return cayu;
    }

    /** A GET as the browser sends it: the address exactly as given, the cookies of CaYu; the cookies set in the answer kept. */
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

    /** alice's fixed id at the provider, from an ID token of her own. */
    private String subjectOfAlice() {
        final String url = ConfigProvider.getConfig().getValue("keycloak.url", String.class) + REALM + "/protocol/openid-connect/token";
        final String idToken = RestAssured.given().formParam("grant_type", "password").formParam("client_id", CLIENT)
                .formParam("client_secret", CLIENT_SECRET).formParam("username", USER).formParam("password", USER).formParam("scope", "openid")
                .when().post(url).then().statusCode(OK).extract().path("id_token");
        final String payload = idToken.split("\\.")[1];
        final JsonNode claims = JsonMapper.builder().build().readTree(new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8));
        return claims.path("sub").asString();
    }

    private AppUser connected(final String subject) throws Throwable {
        final String issuer = ConfigProvider.getConfig().getValue("keycloak.url", String.class) + REALM;
        final AppUser user = new AppUser();
        user.setName("OIDC " + UUID.randomUUID().toString().substring(0, 6));
        user.setMainRole(Role.EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.persist(user).chain(() -> session.persist(OidcLogin.of(user, issuer, subject))))));
        return user;
    }
}
