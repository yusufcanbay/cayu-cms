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
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.RestAssured;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.Role;

import static org.assertj.core.api.Assertions.assertThat;

/** A browser signing in at the Keycloak of Quarkus Dev Services (realm "quarkus", user alice), for the tests of the login over OIDC. */
final class OidcBrowser {

    static final String REALM = "/realms/quarkus";
    /** Client and user the Dev Services Keycloak brings along (password = name). */
    static final String CLIENT = "quarkus-app";
    static final String CLIENT_SECRET = "secret";
    static final String USER = "alice";
    /** CaYu's session cookie (quarkus.webauthn.cookie-name default). */
    static final String CAYU_SESSION = "quarkus-credential";
    /** The page CaYu shows after a sign-in that worked. */
    static final String INTO_ADMIN = "url=/admin/\"";
    /** The test server (quarkus.http.test-port, the origin of the tests). */
    private static final String BASE = "http://localhost:8091";
    private static final int FOUND = 302;
    private static final int OK = 200;
    /** Characters of a random id in the names of test people. */
    private static final int NAME_SUFFIX = 6;

    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    /** The address of the Keycloak's realm — the issuer it names. */
    static String keycloakIssuer() {
        return ConfigProvider.getConfig().getValue("keycloak.url", String.class) + REALM;
    }

    /** A person connected to alice at this issuer; {@code owner}: the owner of the website. */
    static AppUser connected(final String issuer, final boolean owner) throws Throwable {
        final AppUser user = new AppUser();
        user.setName("OIDC " + UUID.randomUUID().toString().substring(0, NAME_SUFFIX));
        user.setMainRole(Role.ADMIN);
        if (owner) {
            user.becomeOwner();
        }
        final String subject = subjectOfAlice();
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.persist(user).flatMap(_ -> session.persist(OidcLogin.of(user, issuer, subject))))));
        return user;
    }

    static void remove(final AppUser user) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(AppUser.class, user.getId()).call(session::remove))));
    }

    /** CaYu sends the browser to the provider, alice signs in there, back at CaYu: CaYu's cookies and, under "page", the page shown at the end. */
    Map<String, String> signIn() throws Exception {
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
    private static String subjectOfAlice() {
        final String idToken = RestAssured.given().formParam("grant_type", "password").formParam("client_id", CLIENT).formParam("client_secret", CLIENT_SECRET)
                .formParam("username", USER).formParam("password", USER).formParam("scope", "openid")
                .when().post(keycloakIssuer() + "/protocol/openid-connect/token").then().statusCode(OK).extract().path("id_token");
        final String payload = idToken.split("\\.")[1];
        final JsonNode claims = JsonMapper.builder().build().readTree(new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8));
        return claims.path("sub").asString();
    }
}
