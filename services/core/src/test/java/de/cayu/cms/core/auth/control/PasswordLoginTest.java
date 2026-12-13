package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.filter.cookie.CookieFilter;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.auth.entity.PasswordLogin;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/**
 * Password + app code end to end: setting up with an invitation, signing in (each code once), recovery codes, confirming a protected action,
 * a new invitation replacing the login, and the limit on guessing. The clock of the service is moved on, so each step has its own code.
 */
@QuarkusTest
class PasswordLoginTest {

    private static final String ADMIN_TOKEN = "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final String PASSWORD = "ein sehr langes Passwort";
    private static final String OTHER_PASSWORD = "ein anderes langes Passwort";
    private static final String ACCOUNT_PASSWORD = "/api/admin/account/password-login";
    /** COSE number of the key type ES256 — any number does here, nobody signs with this passkey. */
    private static final long ES256 = -7;
    private static final Instant START = Instant.parse("2026-11-21T10:00:00Z");

    @Inject
    PasswordLoginService service;

    @Inject
    SignInLimiter limiter;

    private Instant now = START;

    @BeforeEach
    void freshLimits() {
        this.limiter.reset();
    }

    @AfterEach
    void realClock() {
        this.service.useClock(Clock.systemUTC());
        this.limiter.reset();
    }

    private static RequestSpecification asAdmin() {
        return given().header("Authorization", ADMIN_TOKEN);
    }

    /** The clock 30 seconds on: a new app code. */
    private String nextCode(final String secret) {
        this.now = this.now.plusSeconds(Totp.STEP_SECONDS);
        this.service.useClock(Clock.fixed(this.now, ZoneOffset.UTC));
        return String.format("%06d", Totp.code(Totp.decode(secret), Totp.step(this.now)));
    }

    private static Map<String, String> invite(final String name) {
        final String token = asAdmin().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        final String id = asAdmin().when().get("/api/admin/users").then().extract().path("find { it.name == '" + name + "' }.id");
        return Map.of("token", token, "id", id);
    }

    private static String secretFor(final String token) {
        return given().when().get("/api/auth/invite/" + token + "/totp").then().statusCode(200)
                .body("uri", containsString("otpauth://totp/")).body("qrSvg", containsString("<svg"))
                .extract().path("secret");
    }

    private static Map<String, String> setup(final String loginName, final String password, final String secret, final String code) {
        return Map.of("loginName", loginName, "password", password, "secret", secret, "code", code);
    }

    private static Map<String, String> signIn(final String loginName, final String password, final String code) {
        return Map.of("loginName", loginName, "password", password, "code", code);
    }

    @Test
    void setUpSignInConfirmAndRecover() {
        final Map<String, String> person = invite("Kenan Linux");
        final String token = person.get("token");
        final String secret = secretFor(token);
        final CookieFilter browser = new CookieFilter();

        // the app must have the secret, the password must be long enough
        given().contentType(ContentType.JSON).body(setup("Kenan", PASSWORD, secret, "000000"))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(400).body("code", is("auth.codeWrong"));
        given().contentType(ContentType.JSON).body(setup("Kenan", "zu kurz", secret, this.nextCode(secret)))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(400);
        given().contentType(ContentType.JSON).body(setup("Kenan", PASSWORD, secret, this.nextCode(secret)))
                .when().post("/api/auth/register-password?token=erfunden-erfunden-erfunden").then().statusCode(400).body("code", is("auth.inviteInvalid"));

        final String setupCode = this.nextCode(secret);
        final List<String> recoveryCodes = given().filter(browser).contentType(ContentType.JSON).body(setup("Kenan", PASSWORD, secret, setupCode))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(200).extract().path("recoveryCodes");
        assertThat(recoveryCodes).hasSize(RecoveryCodes.COUNT);
        given().filter(browser).when().get("/api/auth/me").then().statusCode(200).body("name", is("Kenan Linux")).body("role", is("EDITOR"));
        // the invitation is used up
        given().when().get("/api/auth/invite/" + token + "/totp").then().statusCode(404);

        given().filter(browser).when().post("/api/auth/logout").then().statusCode(204);
        // the code of the setup does not count twice, a wrong password or name gets the same answer
        given().filter(browser).contentType(ContentType.JSON).body(signIn("kenan", PASSWORD, setupCode))
                .when().post("/api/auth/password-login").then().statusCode(400).body("code", is("auth.signInFailed"));
        final String code = this.nextCode(secret);
        given().contentType(ContentType.JSON).body(signIn("kenan", "falsches Passwort!", code))
                .when().post("/api/auth/password-login").then().statusCode(400).body("code", is("auth.signInFailed"));
        given().contentType(ContentType.JSON).body(signIn("niemand", PASSWORD, code))
                .when().post("/api/auth/password-login").then().statusCode(400).body("code", is("auth.signInFailed"));
        // the name in any case
        given().filter(browser).contentType(ContentType.JSON).body(signIn("KENAN", PASSWORD, code))
                .when().post("/api/auth/password-login").then().statusCode(204);
        given().filter(browser).when().get("/api/auth/me").then().statusCode(200).body("name", is("Kenan Linux"));

        // a recovery code instead of the app: once
        final CookieFilter other = new CookieFilter();
        final String typed = recoveryCodes.getFirst().toUpperCase().replace("-", " ");
        given().filter(other).contentType(ContentType.JSON).body(signIn("kenan", PASSWORD, typed))
                .when().post("/api/auth/password-login").then().statusCode(204);
        given().contentType(ContentType.JSON).body(signIn("kenan", PASSWORD, recoveryCodes.getFirst()))
                .when().post("/api/auth/password-login").then().statusCode(400);

        // protected actions: confirmed with the app code
        given().filter(browser).when().post("/api/admin/account/recovery-codes").then().statusCode(403).body("code", is("auth.confirmRequired"));
        given().filter(browser).contentType(ContentType.JSON).body(Map.of("code", "123456"))
                .when().post("/api/auth/confirm-code").then().statusCode(400).body("code", is("auth.confirmFailed"));
        given().filter(browser).contentType(ContentType.JSON).body(Map.of("code", this.nextCode(secret)))
                .when().post("/api/auth/confirm-code").then().statusCode(204);
        given().filter(browser).when().get("/api/auth/confirm").then().body("confirmed", is(true));

        given().filter(browser).when().get("/api/admin/account/sign-in-ways").then().statusCode(200)
                .body("passkeys", is(0)).body("password", is(true)).body("loginName", is("kenan")).body("recoveryCodes", is(9));
        final List<String> fresh = given().filter(browser).when().post("/api/admin/account/recovery-codes").then().statusCode(200)
                .extract().path("recoveryCodes");
        assertThat(fresh).hasSize(RecoveryCodes.COUNT).doesNotContainAnyElementsOf(recoveryCodes);
        given().contentType(ContentType.JSON).body(signIn("kenan", PASSWORD, recoveryCodes.get(1)))
                .when().post("/api/auth/password-login").then().statusCode(400);

        // the list of people shows the way in
        asAdmin().when().get("/api/admin/users").then().body("find { it.name == 'Kenan Linux' }.password", is(true))
                .body("find { it.name == 'Kenan Linux' }.passkeys", is(0));

        // the name belongs to one person only
        final Map<String, String> second = invite("Zweite Person");
        final String secondSecret = secretFor(second.get("token"));
        given().contentType(ContentType.JSON).body(setup("kenan", PASSWORD, secondSecret, this.nextCode(secondSecret)))
                .when().post("/api/auth/register-password?token=" + second.get("token")).then().statusCode(409).body("code", is("auth.loginNameTaken"));

        // lost phone: a new invitation sets up a new password and app, all sessions end
        final String again = asAdmin().when().post("/api/admin/users/" + person.get("id") + "/invite").then().statusCode(200).extract().path("inviteToken");
        final String newSecret = secretFor(again);
        given().contentType(ContentType.JSON).body(setup("kenan", "ein anderes langes Passwort", newSecret, this.nextCode(newSecret)))
                .when().post("/api/auth/register-password?token=" + again).then().statusCode(200);
        given().filter(browser).when().get("/api/auth/me").then().statusCode(401);
        given().contentType(ContentType.JSON).body(signIn("kenan", PASSWORD, this.nextCode(newSecret)))
                .when().post("/api/auth/password-login").then().statusCode(400);
        given().contentType(ContentType.JSON).body(signIn("kenan", "ein anderes langes Passwort", this.nextCode(newSecret)))
                .when().post("/api/auth/password-login").then().statusCode(204);

        asAdmin().when().delete("/api/admin/users/" + person.get("id")).then().statusCode(204);
        asAdmin().when().delete("/api/admin/users/" + second.get("id")).then().statusCode(204);
    }

    @Test
    void passwordAndCodeAreChangedAndRemovedInTheAccount() throws Throwable {
        // ticket #4: added or changed later in "Meine Anmeldung", removed again — each confirmed again
        final Map<String, String> person = invite("Konto Person");
        final String token = person.get("token");
        final String firstSecret = secretFor(token);
        final CookieFilter browser = new CookieFilter();
        given().filter(browser).contentType(ContentType.JSON).body(setup("konto", PASSWORD, firstSecret, this.nextCode(firstSecret)))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(200);
        final CookieFilter other = new CookieFilter();
        given().filter(other).contentType(ContentType.JSON).body(signIn("konto", PASSWORD, this.nextCode(firstSecret)))
                .when().post("/api/auth/password-login").then().statusCode(204);

        // a new secret for the app — nothing changes until a code of it comes back, confirmed
        final String secret = given().filter(browser).when().get("/api/admin/account/totp").then().statusCode(200)
                .body("qrSvg", containsString("<svg")).extract().path("secret");
        final Map<String, String> changed = setup("konto-neu", OTHER_PASSWORD, secret, this.nextCode(secret));
        given().filter(browser).contentType(ContentType.JSON).body(changed)
                .when().post(ACCOUNT_PASSWORD).then().statusCode(403).body("code", is("auth.confirmRequired"));
        this.confirm(browser, firstSecret);
        given().filter(browser).contentType(ContentType.JSON).body(setup("konto-neu", OTHER_PASSWORD, secret, "000000"))
                .when().post(ACCOUNT_PASSWORD).then().statusCode(400).body("code", is("auth.codeWrong"));
        final List<String> codes = given().filter(browser).contentType(ContentType.JSON).body(setup("konto-neu", OTHER_PASSWORD, secret, this.nextCode(secret)))
                .when().post(ACCOUNT_PASSWORD).then().statusCode(200).extract().path("recoveryCodes");
        assertThat(codes).hasSize(RecoveryCodes.COUNT);
        // this browser stays, the other session ends; the old name and password no longer work
        given().filter(browser).when().get("/api/auth/me").then().statusCode(200);
        given().filter(other).when().get("/api/auth/me").then().statusCode(401);
        given().contentType(ContentType.JSON).body(signIn("konto", PASSWORD, this.nextCode(secret)))
                .when().post("/api/auth/password-login").then().statusCode(400);
        given().contentType(ContentType.JSON).body(signIn("konto-neu", OTHER_PASSWORD, this.nextCode(secret)))
                .when().post("/api/auth/password-login").then().statusCode(204);

        // the only way in stays — until there is a passkey
        this.confirm(browser, secret);
        given().filter(browser).when().delete(ACCOUNT_PASSWORD).then().statusCode(409).body("code", is("auth.passwordLast"));
        this.addPasskey(UUID.fromString(person.get("id")));
        given().filter(browser).when().delete(ACCOUNT_PASSWORD).then().statusCode(204);
        given().filter(browser).when().get("/api/admin/account/sign-in-ways").then().body("password", is(false)).body("passkeys", is(1));
        given().filter(browser).when().get("/api/auth/me").then().statusCode(200);
        given().contentType(ContentType.JSON).body(signIn("konto-neu", OTHER_PASSWORD, this.nextCode(secret)))
                .when().post("/api/auth/password-login").then().statusCode(400);
        given().filter(browser).when().delete(ACCOUNT_PASSWORD).then().statusCode(404);

        asAdmin().when().delete("/api/admin/users/" + person.get("id")).then().statusCode(204);
    }

    /** Confirmed with the current app code — protected actions need it. */
    private void confirm(final CookieFilter browser, final String secret) {
        given().filter(browser).contentType(ContentType.JSON).body(Map.of("code", this.nextCode(secret)))
                .when().post("/api/auth/confirm-code").then().statusCode(204);
    }

    /** A passkey row for the person — only that one exists counts here, not its key. */
    private void addPasskey(final UUID userId) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "INSERT INTO webauthn_credential (credential_id, user_id, public_key, public_key_algorithm, counter, date_created)"
                        + " VALUES (?1, ?2, ?3, ?4, 0, now())")
                .setParameter(1, "test-passkey-" + userId).setParameter(2, userId).setParameter(3, new byte[] {1})
                .setParameter(4, ES256).executeUpdate())));
    }

    @Test
    void appSecretIsKeptSealedAndPlainOnesFromBeforeAreSealedAtSignIn() throws Throwable {
        final Map<String, String> person = invite("Kenan Versiegelt");
        final String secret = secretFor(person.get("token"));
        given().contentType(ContentType.JSON).body(setup("versiegelt", PASSWORD, secret, this.nextCode(secret)))
                .when().post("/api/auth/register-password?token=" + person.get("token")).then().statusCode(200);
        final UUID id = UUID.fromString(person.get("id"));
        assertThat(this.storedSecret(id)).startsWith("v1:").doesNotContain(secret);

        // a row from before V5: the secret plain — signing in still works and seals it
        this.storeSecret(id, secret);
        given().contentType(ContentType.JSON).body(signIn("versiegelt", PASSWORD, this.nextCode(secret)))
                .when().post("/api/auth/password-login").then().statusCode(204);
        assertThat(this.storedSecret(id)).startsWith("v1:").doesNotContain(secret);
        given().contentType(ContentType.JSON).body(signIn("versiegelt", PASSWORD, this.nextCode(secret)))
                .when().post("/api/auth/password-login").then().statusCode(204);

        asAdmin().when().delete("/api/admin/users/" + id).then().statusCode(204);
    }

    private String storedSecret(final UUID id) throws Throwable {
        final PasswordLogin login = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(
                () -> Panache.getSession().flatMap(session -> session.find(PasswordLogin.class, id))));
        return login.getTotpSecret();
    }

    private void storeSecret(final UUID id, final String secret) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(
                () -> Panache.getSession().flatMap(session -> session.find(PasswordLogin.class, id)).invoke(login -> login.setTotpSecret(secret))));
    }

    @Test
    void guessingIsSlowedDown() {
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME_AND_SENDER; attempt++) {
            given().contentType(ContentType.JSON).body(signIn("geraten", PASSWORD, "123456"))
                    .when().post("/api/auth/password-login").then().statusCode(400);
        }
        given().contentType(ContentType.JSON).body(signIn("geraten", PASSWORD, "123456"))
                .when().post("/api/auth/password-login").then().statusCode(429).body("code", is("auth.tooManyAttempts"));
    }

    @Test
    void confirmingWithACodeNeedsAPerson() {
        // the admin token is nobody with an app
        asAdmin().contentType(ContentType.JSON).body(Map.of("code", "123456")).when().post("/api/auth/confirm-code").then().statusCode(404);
        asAdmin().when().get("/api/admin/account/sign-in-ways").then().statusCode(404);
        asAdmin().when().post("/api/admin/account/recovery-codes").then().statusCode(404);
        given().when().get("/api/auth/invite/erfunden-erfunden-erfunden/totp").then().statusCode(404);
    }
}
