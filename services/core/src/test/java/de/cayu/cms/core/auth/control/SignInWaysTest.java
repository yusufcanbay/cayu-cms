package de.cayu.cms.core.auth.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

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

import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.setting.control.SiteSettingRepository;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/**
 * The way password + code (SignInWays): only an admin switches, only after confirming again, not while someone has no passkey (their names come
 * back); while on, password + code is refused everywhere, switched off it works again — the stored login was kept.
 */
@QuarkusTest
class SignInWaysTest {

    private static final String ADMIN_TOKEN = "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final String SWITCH = "/api/admin/sign-in/ways";
    /** Password + code off, the login on: what "only with a passkey" was before. */
    private static final Map<String, Boolean> PASSWORD_OFF = Map.of("password", false, "oidc", true);
    /** Nothing switched off. */
    private static final Map<String, Boolean> BOTH_ON = Map.of("password", true, "oidc", true);
    /** The person's own devices and own connection with the login of the provider. */
    private static final String PASSKEYS = "/api/admin/account/passkeys/";
    private static final String OIDC_CONNECTION = "/api/admin/account/oidc";
    private static final String PASSWORD_LOGIN = "/api/auth/password-login";
    private static final String PASSWORD = "ein sehr langes Passwort";
    private static final String ADMIN_NAME = "Pia Nurpasskey";
    private static final String EDITOR_NAME = "Ed Nurpasswort";
    /** COSE number of the key type ES256 — any number does here, nobody signs with this passkey. */
    private static final long ES256 = -7;
    private static final Instant START = Instant.parse("2026-12-15T10:00:00Z");

    @Inject
    PasswordLoginService service;

    @Inject
    SignInLimiter limiter;

    @Inject
    UserService userService;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    OidcLoginRepository oidcLoginRepository;

    @Inject
    SiteSettingRepository siteSettingRepository;

    private Instant now = START;

    @BeforeEach
    void freshLimits() {
        this.limiter.reset();
    }

    @AfterEach
    void switchedOff() {
        asAdmin().contentType(ContentType.JSON).body(BOTH_ON).when().put(SWITCH).then().statusCode(200);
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

    /** A person with password + code, signed in in {@code browser}; the id and the secret of the app. */
    private Map<String, String> withPassword(final String name, final String role, final String loginName, final CookieFilter browser) {
        final String token = asAdmin().contentType(ContentType.JSON).body(Map.of("name", name, "role", role))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        final String id = asAdmin().when().get("/api/admin/users").then().extract().path("find { it.name == '" + name + "' }.id");
        final String secret = given().when().get("/api/auth/invite/" + token + "/totp").then().statusCode(200).extract().path("secret");
        given().filter(browser).contentType(ContentType.JSON)
                .body(Map.of("loginName", loginName, "password", PASSWORD, "secret", secret, "code", this.nextCode(secret)))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(200);
        return Map.of("id", id, "secret", secret);
    }

    private Map<String, String> signIn(final String loginName, final String secret) {
        return Map.of("loginName", loginName, "password", PASSWORD, "code", this.nextCode(secret));
    }

    private static void passwordAllowed(final CookieFilter browser, final boolean allowed, final int status) {
        given().filter(browser).contentType(ContentType.JSON).body(Map.of("password", allowed, "oidc", true)).when().put(SWITCH).then().statusCode(status);
    }

    @Test
    void passwordRefusedWhileOffAndAgainWhenOn() throws Throwable {
        final CookieFilter admin = new CookieFilter();
        final CookieFilter editor = new CookieFilter();
        final Map<String, String> pia = this.withPassword(ADMIN_NAME, "ADMIN", "pia-admin", admin);
        final Map<String, String> ed = this.withPassword(EDITOR_NAME, "EDITOR", "ed-editor", editor);
        given().when().get("/api/auth/status").then().body("passwordSignIn", is(true));
        given().filter(admin).when().get(SWITCH).then().statusCode(200).body("password", is(true)).body("oidc", is(true));

        // editors may not switch; an admin only after confirming again
        passwordAllowed(editor, false, 403);
        given().filter(admin).contentType(ContentType.JSON).body(PASSWORD_OFF).when().put(SWITCH)
                .then().statusCode(403).body("code", is("auth.confirmRequired"));
        given().filter(admin).contentType(ContentType.JSON).body(Map.of("code", this.nextCode(pia.get("secret"))))
                .when().post("/api/auth/confirm-code").then().statusCode(204);

        // nobody may be locked out: refused while someone has no passkey, with their names
        given().filter(admin).contentType(ContentType.JSON).body(PASSWORD_OFF).when().put(SWITCH).then().statusCode(409)
                .body("code", is("auth.signInWaysBlocked"))
                .body("details.names", containsString(ADMIN_NAME)).body("details.names", containsString(EDITOR_NAME));
        this.addPasskey(UUID.fromString(pia.get("id")));
        given().filter(admin).contentType(ContentType.JSON).body(PASSWORD_OFF).when().put(SWITCH).then().statusCode(409)
                .body("details.names", is(EDITOR_NAME));
        this.addPasskey(UUID.fromString(ed.get("id")));
        passwordAllowed(admin, false, 200);
        given().filter(admin).when().get(SWITCH).then().body("password", is(false)).body("oidc", is(true));
        given().when().get("/api/auth/status").then().body("passwordSignIn", is(false));

        // on: every way with password + code is refused — the same answer for a name that does not exist
        given().contentType(ContentType.JSON).body(this.signIn("ed-editor", ed.get("secret"))).when().post(PASSWORD_LOGIN)
                .then().statusCode(403).body("code", is("auth.passwordOff"));
        given().contentType(ContentType.JSON).body(this.signIn("niemand", ed.get("secret"))).when().post(PASSWORD_LOGIN)
                .then().statusCode(403).body("code", is("auth.passwordOff"));
        given().filter(editor).contentType(ContentType.JSON).body(Map.of("code", this.nextCode(ed.get("secret"))))
                .when().post("/api/auth/confirm-code").then().statusCode(403).body("code", is("auth.passwordOff"));
        given().filter(editor).when().get("/api/admin/account/totp").then().statusCode(403).body("code", is("auth.passwordOff"));
        final String token = asAdmin().contentType(ContentType.JSON).body(Map.of("name", "Neu Eingeladen", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        given().when().get("/api/auth/invite/" + token + "/totp").then().statusCode(403).body("code", is("auth.passwordOff"));
        given().contentType(ContentType.JSON).body(Map.of("loginName", "neu", "password", PASSWORD, "secret", ed.get("secret"), "code", "123456"))
                .when().post("/api/auth/register-password?token=" + token).then().statusCode(403).body("code", is("auth.passwordOff"));
        // the switch belongs to this installation: not in an export
        assertThat(this.exportedSettings().has(SignInWays.KEY)).isFalse();

        // off: the kept login works again
        passwordAllowed(admin, true, 200);
        given().when().get("/api/auth/status").then().body("passwordSignIn", is(true));
        given().contentType(ContentType.JSON).body(this.signIn("ed-editor", ed.get("secret"))).when().post(PASSWORD_LOGIN).then().statusCode(204);

        final String invited = asAdmin().when().get("/api/admin/users").then().extract().path("find { it.name == 'Neu Eingeladen' }.id");
        // Pia may be the only admin who can sign in here — without her ways in she can go
        this.removeSignInWays(UUID.fromString(pia.get("id")));
        for (final String id : new String[] {pia.get("id"), ed.get("id"), invited}) {
            asAdmin().when().delete("/api/admin/users/" + id).then().statusCode(204);
        }
    }

    /** While password + code is off it is no way in: the last passkey stays, although the password login is still stored. */
    @Test
    void lastPasskeyStaysWhilePasswordIsOff() throws Throwable {
        final CookieFilter browser = new CookieFilter();
        final Map<String, String> person = this.withPassword("Kim Nurgerät", "EDITOR", "kim-geraet", browser);
        final UUID id = UUID.fromString(person.get("id"));
        try {
            this.addPasskey(id);
            this.confirm(browser, person.get("secret"));
            asAdmin().contentType(ContentType.JSON).body(PASSWORD_OFF).when().put(SWITCH).then().statusCode(200);
            given().filter(browser).when().delete(PASSKEYS + passkeyOf(id)).then().statusCode(409).body("code", is("passkeys.last"));

            asAdmin().contentType(ContentType.JSON).body(BOTH_ON).when().put(SWITCH).then().statusCode(200);
            given().filter(browser).when().delete(PASSKEYS + passkeyOf(id)).then().statusCode(204);
        } finally {
            asAdmin().when().delete("/api/admin/users/" + id).then().statusCode(204);
        }
    }

    /** The same for the login of the provider: with password + code off it may be the only way in, so it is not separated. */
    @Test
    void lastLoginStaysConnectedWhilePasswordIsOff() throws Throwable {
        final CookieFilter browser = new CookieFilter();
        final Map<String, String> person = this.withPassword("Lou Nurlogin", "EDITOR", "lou-login", browser);
        final UUID id = UUID.fromString(person.get("id"));
        try {
            this.connectLogin(id);
            this.confirm(browser, person.get("secret"));
            asAdmin().contentType(ContentType.JSON).body(PASSWORD_OFF).when().put(SWITCH).then().statusCode(200);
            given().filter(browser).when().delete(OIDC_CONNECTION).then().statusCode(409).body("code", is("oidc.lastWay"));

            asAdmin().contentType(ContentType.JSON).body(BOTH_ON).when().put(SWITCH).then().statusCode(200);
            given().filter(browser).when().delete(OIDC_CONNECTION).then().statusCode(204);
        } finally {
            asAdmin().when().delete("/api/admin/users/" + id).then().statusCode(204);
        }
    }

    /** An admin whose only way is switched off does not count as one who can sign in — else the last real admin could be removed. */
    @Test
    void adminsCountOnlyWithAWayThatIsOn() throws Throwable {
        final Map<String, String> password = this.withPassword("Ada Nurpasswort", "ADMIN", "ada-passwort", new CookieFilter());
        final Map<String, String> login = this.withPassword("Ole Nurlogin", "ADMIN", "ole-login", new CookieFilter());
        final UUID withPassword = UUID.fromString(password.get("id"));
        final UUID withLogin = UUID.fromString(login.get("id"));
        this.removeSignInWays(withLogin);
        this.connectLogin(withLogin);
        try {
            final long both = this.adminsWhoCanSignIn();
            this.storeWays(false, true);
            assertThat(this.adminsWhoCanSignIn()).isEqualTo(both - 1);
            this.storeWays(true, false);
            assertThat(this.adminsWhoCanSignIn()).isEqualTo(both - 1);
        } finally {
            this.storeWays(true, true);
            this.removeSignInWays(withPassword);
            this.disconnectLogin(withLogin);
            for (final UUID id : new UUID[] {withPassword, withLogin}) {
                asAdmin().when().delete("/api/admin/users/" + id).then().statusCode(204);
            }
        }
    }

    private long adminsWhoCanSignIn() throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> this.userService.adminsWhoCanSignIn());
    }

    private void confirm(final CookieFilter browser, final String secret) {
        given().filter(browser).contentType(ContentType.JSON).body(Map.of("code", this.nextCode(secret)))
                .when().post("/api/auth/confirm-code").then().statusCode(204);
    }

    /** The switches written directly: the service would refuse to lock these people out. */
    private void storeWays(final boolean password, final boolean oidc) throws Throwable {
        final ObjectNode value = JsonMapper.builder().build().createObjectNode().put("password", password).put("oidc", oidc);
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> this.siteSettingRepository.upsert(SignInWays.KEY, value)));
    }

    private void connectLogin(final UUID userId) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> this.appUserRepository.findById(userId)
                .flatMap(user -> this.oidcLoginRepository.persist(OidcLogin.of(user, "https://login.example.org", "test-" + userId)))));
    }

    private void disconnectLogin(final UUID userId) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> this.oidcLoginRepository.deleteRow(userId)));
    }

    private static String passkeyOf(final UUID userId) {
        return "test-passkey-" + userId;
    }

    /** The settings in content.json of an export. */
    private JsonNode exportedSettings() throws IOException {
        final byte[] zip = asAdmin().when().get("/api/admin/export").then().statusCode(200).extract().asByteArray();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if ("content.json".equals(entry.getName())) {
                    return JsonMapper.builder().build().readTree(in.readAllBytes()).path("settings");
                }
            }
        }
        throw new IllegalStateException("no content.json in the export");
    }

    /** The passkeys and password + code of the person gone (recovery codes go with the login). */
    private void removeSignInWays(final UUID userId) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("DELETE FROM webauthn_credential WHERE user_id = ?1").setParameter(1, userId).executeUpdate()
                        .chain(() -> session.createNativeQuery("DELETE FROM password_login WHERE user_id = ?1").setParameter(1, userId).executeUpdate()))));
    }

    /** A passkey row for the person — only that one exists counts here, not its key. */
    private void addPasskey(final UUID userId) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "INSERT INTO webauthn_credential (credential_id, user_id, public_key, public_key_algorithm, counter, date_created)"
                        + " VALUES (?1, ?2, ?3, ?4, 0, now())")
                .setParameter(1, passkeyOf(userId)).setParameter(2, userId).setParameter(3, new byte[] {1})
                .setParameter(4, ES256).executeUpdate())));
    }
}
