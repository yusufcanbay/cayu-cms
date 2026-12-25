package de.cayu.cms.core.auth;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;

import org.eclipse.microprofile.config.ConfigProvider;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.RestAssured;

import de.cayu.cms.core.auth.boundary.UserDto;
import de.cayu.cms.core.auth.control.ConfirmedForTests;
import de.cayu.cms.core.auth.control.InviteService;
import de.cayu.cms.core.auth.control.PasskeyConfirmation;
import de.cayu.cms.core.auth.control.SignInWays;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.update.control.UpdateLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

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
    /** The second user of the Dev Services Keycloak (password = name, like alice). */
    private static final String BOB = "bob";
    /** CaYu's session cookie (quarkus.webauthn.cookie-name default) and the one of quarkus-oidc, which must not stay. */
    private static final String CAYU_SESSION = "quarkus-credential";
    private static final String OIDC_SESSION = "q_session";
    private static final int FOUND = 302;
    private static final int OK = 200;
    private static final int FORBIDDEN = 403;
    private static final int CONFLICT = 409;
    /** Characters of a random id in the names of test people. */
    private static final int NAME_SUFFIX = 6;
    private static final String CONNECT = "/api/auth/oidc/connect?token=";
    private static final String CONNECT_COOKIE = "cayu-oidc-connect";
    private static final String ACCOUNT = "/api/admin/account/oidc";
    /** Password + code on, the login off. */
    private static final SignInWays.Ways LOGIN_OFF = new SignInWays.Ways(true, false);
    private static final String FAILED = "/admin/?signIn=failed";
    /** The test server (quarkus.http.test-port, the origin of the tests). */
    private static final String BASE = "http://localhost:8091";

    @Inject
    InviteService inviteService;

    @Inject
    PasskeyConfirmation confirmation;

    @Inject
    UserService userService;

    @Inject
    SignInWays signInWays;

    @Inject
    SiteConfig siteConfig;

    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    public static class WithKeycloak implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // the default tenant on only here: without it Dev Services start no Keycloak
            return Map.of("quarkus.keycloak.devservices.enabled", "true", "quarkus.oidc.tenant-enabled", "true",
                    "cayu.oidc.issuer", "${keycloak.url}" + REALM, "cayu.oidc.client-id", CLIENT, "cayu.oidc.secret", CLIENT_SECRET);
        }
    }

    @Test
    void switchedOffTheLoginIsGoneEverywhereAndBackWhenOn() throws Throwable {
        final AppUser lena = this.connected(this.subjectOfAlice());
        try {
            // Lena's only way in is the login: switching it off would lock her out
            assertThat(this.saveWays(LOGIN_OFF)).isEqualTo("auth.signInWaysBlocked");
        } finally {
            this.remove(lena);
        }
        assertThat(this.saveWays(LOGIN_OFF)).isNull();
        try {
            // off: no button, and starting a sign-in does not lead to the provider
            RestAssured.given().when().get("/api/auth/status").then().statusCode(OK).body("oidc", is(""));
            final HttpResponse<String> start = this.get(BASE + "/api/auth/oidc/login", new HashMap<>());
            assertThat(start.headers().firstValue("Location").orElse("")).doesNotContain(REALM);
        } finally {
            assertThat(this.saveWays(SignInWays.Ways.ALL)).isNull();
        }
        RestAssured.given().when().get("/api/auth/status").then().statusCode(OK).body("oidc", is("localhost"));
    }

    /** Saves the ways to sign in; the code of the refusal, or null when saved. */
    private String saveWays(final SignInWays.Ways ways) throws Throwable {
        try {
            VertxContextSupport.subscribeAndAwait(() -> this.signInWays.save(ways));
            return null;
        } catch (final ClientErrorException refused) {
            return ((ErrorDto) refused.getResponse().getEntity()).code();
        }
    }

    @Test
    void connectedPersonGetsCayusSessionOthersAreRefused() throws Throwable {
        // not connected yet: the answer of every failed sign-in, no session at all
        final Map<String, String> refused = this.signInAtProvider();
        assertThat(refused.get("page")).contains(FAILED);
        assertThat(refused).doesNotContainKey(CAYU_SESSION);

        final AppUser person = this.connected(this.subjectOfAlice());
        try {
            final Map<String, String> signedIn = this.signInAtProvider();
            assertThat(signedIn.get("page")).contains("url=/admin/\"");
            assertThat(signedIn.get(CAYU_SESSION)).isNotEmpty();
            assertThat(signedIn.get(OIDC_SESSION)).isNullOrEmpty();
            RestAssured.given().cookie(CAYU_SESSION, signedIn.get(CAYU_SESSION)).when().get("/api/auth/me")
                    .then().statusCode(OK).body("name", is(person.getName()));
        } finally {
            this.remove(person);
        }
    }

    @Test
    void invitedPersonConnectsOnceAndTheOwnerNeverByInvitation() throws Throwable {
        final AppUser invited = this.person(Role.EDITOR);
        final AppUser other = this.person(Role.EDITOR);
        try {
            final String token = this.invite(invited);
            // the invitation page offers the login (named by the host of the provider, no name is set)
            RestAssured.given().when().get("/api/auth/invite/" + token).then().statusCode(OK).body("oidc", is("localhost"));
            final Map<String, String> cayu = new HashMap<>();
            final HttpResponse<String> connect = this.get(BASE + CONNECT + token, cayu);
            assertThat(connect.body()).contains("url=/api/auth/oidc/login\"");
            assertThat(cayu.get(CONNECT_COOKIE)).isNotEmpty();

            final Map<String, String> signedIn = this.signInAtProvider(cayu);
            assertThat(signedIn.get("page")).contains("url=/admin/\"");
            RestAssured.given().cookie(CAYU_SESSION, signedIn.get(CAYU_SESSION)).when().get("/api/auth/me")
                    .then().statusCode(OK).body("name", is(invited.getName()));
            // the list of people shows the connection: signs in with the login, not "invitation expired" (bug of 16.12.)
            assertThat(this.oidcInList(invited)).isTrue();
            assertThat(this.oidcInList(other)).isFalse();
            // the invitation is used: a second time it opens nothing
            assertThat(this.get(BASE + CONNECT + token, new HashMap<>()).body()).contains(FAILED);

            // the same login cannot also be someone else's
            final Map<String, String> otherStart = new HashMap<>();
            this.get(BASE + CONNECT + this.invite(other), otherStart);
            assertThat(this.signInAtProvider(otherStart).get("page")).contains(FAILED);

            // the only way in of the invited person: separating is refused
            final String confirmed = ConfirmedForTests.token(this.confirmation, invited.getId());
            RestAssured.given().cookie(CAYU_SESSION, signedIn.get(CAYU_SESSION)).cookie(PasskeyConfirmation.COOKIE, confirmed)
                    .when().delete(ACCOUNT).then().statusCode(CONFLICT).body("code", is("oidc.lastWay"));
            RestAssured.given().cookie(CAYU_SESSION, signedIn.get(CAYU_SESSION)).when().get(ACCOUNT)
                    .then().statusCode(OK).body("available", is(true)).body("connected", is(true));

            final AppUser owner = this.person(Role.ADMIN, true);
            try {
                final String ownersToken = this.invite(owner);
                RestAssured.given().when().get("/api/auth/invite/" + ownersToken).then().statusCode(OK).body("oidc", is(""));
                assertThat(this.get(BASE + CONNECT + ownersToken, new HashMap<>()).body()).contains(FAILED);
            } finally {
                this.remove(owner);
            }
        } finally {
            this.remove(invited);
            this.remove(other);
        }
    }

    /** The way back of a failed update would remove the connection again — the person would not know. Signing in stays possible. */
    @Test
    void whileAnUpdateRunsNobodyIsConnectedAndTheInvitationStaysUsable() throws Throwable {
        final AppUser invited = this.person(Role.EDITOR);
        final Path lock = this.siteConfig.dir().toAbsolutePath().resolve(UpdateLock.FILE);
        try {
            final String token = this.invite(invited);
            Files.createDirectories(lock.getParent());
            Files.writeString(lock, String.valueOf(Instant.now().getEpochSecond()));
            final Map<String, String> during = new HashMap<>();
            this.get(BASE + CONNECT + token, during);
            assertThat(this.signInAtProvider(during).get("page")).contains(FAILED);
            assertThat(this.oidcInList(invited)).isFalse();

            Files.delete(lock);
            final Map<String, String> after = new HashMap<>();
            this.get(BASE + CONNECT + token, after);
            assertThat(this.signInAtProvider(after).get("page")).contains("url=/admin/\"");
            assertThat(this.oidcInList(invited)).isTrue();
            // connected: signing in works during an update
            Files.writeString(lock, String.valueOf(Instant.now().getEpochSecond()));
            assertThat(this.signInAtProvider().get("page")).contains("url=/admin/\"");
        } finally {
            Files.deleteIfExists(lock);
            this.remove(invited);
        }
    }

    @Test
    void signedInPersonConnectsFromTheirAccountAfterConfirming() throws Throwable {
        final AppUser person = this.connected(this.subjectOfAlice());
        try {
            final Map<String, String> first = this.signInAtProvider();
            final String session = first.get(CAYU_SESSION);
            // without a fresh confirmation nothing starts
            RestAssured.given().cookie(CAYU_SESSION, session).when().post(ACCOUNT).then().statusCode(FORBIDDEN);

            final String confirmed = ConfirmedForTests.token(this.confirmation, person.getId());
            final Map<String, String> cayu = new HashMap<>(RestAssured.given().cookie(CAYU_SESSION, session).cookie(PasskeyConfirmation.COOKIE, confirmed)
                    .when().post(ACCOUNT).then().statusCode(OK).body("go", is("/api/auth/oidc/login")).extract().cookies());
            assertThat(cayu.get(CONNECT_COOKIE)).isNotEmpty();
            final Map<String, String> again = this.signInAtProvider(cayu);
            assertThat(again.get("page")).contains("url=/admin/\"");
            RestAssured.given().cookie(CAYU_SESSION, again.get(CAYU_SESSION)).when().get("/api/auth/me")
                    .then().statusCode(OK).body("name", is(person.getName()));
        } finally {
            this.remove(person);
        }
    }

    @Test
    void signingInAgainAtTheProviderConfirmsLikeAPasskey() throws Throwable {
        final AppUser person = this.connected(this.subjectOfAlice());
        try {
            final String session = this.signInAtProvider().get(CAYU_SESSION);
            // a confirmed action is refused first …
            RestAssured.given().cookie(CAYU_SESSION, session).when().delete(ACCOUNT).then().statusCode(FORBIDDEN);

            final Map<String, String> cayu = new HashMap<>(RestAssured.given().cookie(CAYU_SESSION, session).when().post(ACCOUNT + "/confirm")
                    .then().statusCode(OK).body("go", is("/api/auth/oidc/confirm")).extract().cookies());
            final Map<String, String> back = this.signInAtProvider(cayu, "/api/auth/oidc/confirm");
            assertThat(back.get("page")).contains("url=/admin/?confirmed=oidc\"");
            assertThat(back.get(PasskeyConfirmation.COOKIE)).isNotEmpty();
            assertThat(back.get(OIDC_SESSION)).isNullOrEmpty();

            // … and passes the confirmation now (refused only because it is the person's only way in)
            RestAssured.given().cookie(CAYU_SESSION, session).cookie(PasskeyConfirmation.COOKIE, back.get(PasskeyConfirmation.COOKIE))
                    .when().delete(ACCOUNT).then().statusCode(CONFLICT).body("code", is("oidc.lastWay"));
        } finally {
            this.remove(person);
        }
    }

    @Test
    void confirmingWithoutWaitingOrAsSomeoneElseIsRefused() throws Throwable {
        final AppUser person = this.connected(this.subjectOfAlice());
        final AppUser other = this.connected(this.subjectOf(BOB));
        try {
            // nobody waiting: the provider's sign-in alone confirms nothing
            final Map<String, String> unasked = this.signInAtProvider(new HashMap<>(), "/api/auth/oidc/confirm");
            assertThat(unasked.get("page")).contains("url=/admin/?confirmed=failed\"");
            assertThat(unasked.get(PasskeyConfirmation.COOKIE)).isNullOrEmpty();

            // bob asks to confirm, alice signs in at the provider: not hers to confirm
            final String bobsSession = this.signInAtProvider(new HashMap<>(), "/api/auth/oidc/login", BOB).get(CAYU_SESSION);
            final Map<String, String> cayu = new HashMap<>(RestAssured.given().cookie(CAYU_SESSION, bobsSession).when().post(ACCOUNT + "/confirm")
                    .then().statusCode(OK).extract().cookies());
            final Map<String, String> wrong = this.signInAtProvider(cayu, "/api/auth/oidc/confirm");
            assertThat(wrong.get("page")).contains("url=/admin/?confirmed=failed\"");
            assertThat(wrong.get(PasskeyConfirmation.COOKIE)).isNullOrEmpty();
        } finally {
            this.remove(person);
            this.remove(other);
        }
    }

    private AppUser person(final Role mainRole) throws Throwable {
        return this.person(mainRole, false);
    }

    private AppUser person(final Role mainRole, final boolean owner) throws Throwable {
        final AppUser user = new AppUser();
        user.setName("OIDC " + UUID.randomUUID().toString().substring(0, NAME_SUFFIX));
        user.setMainRole(mainRole);
        if (owner) {
            user.becomeOwner();
        }
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.persist(user))));
        return user;
    }

    private String invite(final AppUser user) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(AppUser.class, user.getId())).flatMap(found -> this.inviteService.create(found))));
    }

    /** Whether the admin list of people marks the person as connected with the login. */
    private boolean oidcInList(final AppUser user) throws Throwable {
        final List<UserDto> all = VertxContextSupport.subscribeAndAwait(() -> this.userService.findAll(user.getId()));
        return all.stream().filter(found -> found.id().equals(user.getId())).findFirst().orElseThrow().oidc();
    }

    private void remove(final AppUser user) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(AppUser.class, user.getId()).call(session::remove))));
    }

    /**
     * What a browser does: CaYu sends it to the provider, alice signs in there, the provider sends it back. Returns CaYu's cookies at the end and,
     * under "page", the page shown.
     */
    private Map<String, String> signInAtProvider() throws Exception {
        return this.signInAtProvider(new HashMap<>());
    }

    /** The same, with the cookies CaYu set before (e.g. by starting to connect). */
    private Map<String, String> signInAtProvider(final Map<String, String> cayu) throws Exception {
        return this.signInAtProvider(cayu, "/api/auth/oidc/login");
    }

    /** The same, starting at another path of CaYu (confirming). */
    private Map<String, String> signInAtProvider(final Map<String, String> cayu, final String path) throws Exception {
        return this.signInAtProvider(cayu, path, USER);
    }

    /** The same, as another user of the provider. */
    private Map<String, String> signInAtProvider(final Map<String, String> cayu, final String path, final String user) throws Exception {
        final HttpResponse<String> start = this.get(BASE + path, cayu);
        assertThat(start.statusCode()).isEqualTo(FOUND);

        final Map<String, String> provider = new HashMap<>();
        final HttpResponse<String> form = this.get(start.headers().firstValue("Location").orElseThrow(), provider);
        final String action = Jsoup.parse(form.body()).selectFirst("form#kc-form-login").attr("action");
        final String typed = "username=" + user + "&password=" + user;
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

    private String subjectOfAlice() {
        return this.subjectOf(USER);
    }

    /** The fixed id of a user at the provider, from an ID token of their own. */
    private String subjectOf(final String user) {
        final String url = ConfigProvider.getConfig().getValue("keycloak.url", String.class) + REALM + "/protocol/openid-connect/token";
        final String idToken = RestAssured.given().formParam("grant_type", "password").formParam("client_id", CLIENT)
                .formParam("client_secret", CLIENT_SECRET).formParam("username", user).formParam("password", user).formParam("scope", "openid")
                .when().post(url).then().statusCode(OK).extract().path("id_token");
        final String payload = idToken.split("\\.")[1];
        final JsonNode claims = JsonMapper.builder().build().readTree(new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8));
        return claims.path("sub").asString();
    }

    private AppUser connected(final String subject) throws Throwable {
        final String issuer = ConfigProvider.getConfig().getValue("keycloak.url", String.class) + REALM;
        final AppUser user = this.person(Role.EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(AppUser.class, user.getId()).flatMap(found -> session.persist(OidcLogin.of(found, issuer, subject))))));
        return user;
    }
}
