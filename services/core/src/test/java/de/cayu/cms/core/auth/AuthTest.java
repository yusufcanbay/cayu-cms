package de.cayu.cms.core.auth;

import java.net.URI;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.apache.http.cookie.Cookie;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.webauthn.WebAuthnEndpointHelper;
import io.quarkus.test.security.webauthn.WebAuthnHardware;
import io.restassured.filter.cookie.CookieFilter;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.vertx.core.json.JsonObject;

import de.cayu.cms.core.auth.control.SetupCode;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

/**
 * The whole passkey flow with a simulated authenticator: setup of the first admin, invitation, sign-in, sign-out.
 * Ordered: setup is only possible while nobody exists.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthTest {

    private static final String ORIGIN = "http://localhost:8091";
    /** Name of the session cookie of the WebAuthn extension (its default). */
    private static final String SESSION_COOKIE = "quarkus-credential";
    private static final WebAuthnHardware ADMIN_DEVICE = newDevice();
    private static final CookieFilter ADMIN_SESSION = new CookieFilter();

    @Inject
    SetupCode setupCode;

    private static WebAuthnHardware newDevice() {
        try {
            return new WebAuthnHardware(URI.create(ORIGIN).toURL());
        } catch (final Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    @Order(1)
    void withoutSignInEverythingIsClosed() {
        given().when().get("/api/admin/pages").then().statusCode(401);
        given().when().get("/api/admin/users").then().statusCode(401);
        given().when().get("/api/auth/me").then().statusCode(401);
        // the public website endpoints of the admin stay reachable
        given().when().get("/api/auth/status").then().statusCode(200).body("setupRequired", is(true))
                // the name the admin shows and how long an invitation holds — set per installation (a demo: neutral, 30 days)
                .body("productName", is("CaYu CMS")).body("inviteDays", is(7));
    }

    @Test
    @Order(2)
    void extensionRegistrationEndpointIsSwitchedOff() {
        given().contentType(ContentType.JSON).body("{}").when().post("/q/webauthn/register").then().statusCode(404);
        // signing in only at /api/auth/login (the session carries the session generation)
        given().contentType(ContentType.JSON).body("{}").when().post("/q/webauthn/login").then().statusCode(404);
    }

    @Test
    @Order(3)
    void editorWithPasskeyDoesNotCloseTheSetup() {
        final String token = given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .contentType(ContentType.JSON).body(Map.of("name", "Frühe Redaktion", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(token, newDevice(), new CookieFilter(), "Frühe Redaktion");

        assertThat(this.setupCode.current()).isNotNull();
        given().when().get("/api/auth/status").then().body("setupRequired", is(true));
    }

    @Test
    @Order(3)
    void wrongSetupCodeIsRefused() {
        given().contentType(ContentType.JSON).body(Map.of("code", "AAAABBBBCCCCDDDD", "name", "Eindringling"))
                .when().post("/api/auth/setup")
                .then().statusCode(400).body("code", is("auth.setupInvalid"));
    }

    @Test
    @Order(4)
    void firstAdminSetsUpPasskeyAndIsSignedIn() {
        assertThat(this.setupCode.current()).isNotNull();
        final String token = given().contentType(ContentType.JSON)
                .body(Map.of("code", this.setupCode.current(), "name", "Dr. Muster"))
                .when().post("/api/auth/setup")
                .then().statusCode(200).extract().path("inviteToken");

        this.registerPasskey(token, ADMIN_DEVICE, ADMIN_SESSION, "Dr. Muster");

        given().filter(ADMIN_SESSION).when().get("/api/auth/me")
                .then().statusCode(200).body("name", is("Dr. Muster")).body("role", is("ADMIN"));
        given().filter(ADMIN_SESSION).when().get("/api/admin/pages").then().statusCode(200);
        // setup is over: the code is gone and the invitation cannot be used twice
        assertThat(this.setupCode.current()).isNull();
        given().when().get("/api/auth/status").then().body("setupRequired", is(false));
        given().when().get("/api/auth/invite/" + token).then().statusCode(404);
    }

    @Test
    @Order(5)
    void signOutAndSignInAgainWithThePasskey() {
        final List<Cookie> copied = ADMIN_SESSION.getCookieStore().getCookies();
        given().filter(ADMIN_SESSION).when().post("/api/auth/logout").then().statusCode(204);
        given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().statusCode(401);
        // a copy of the cookie, kept from before signing out, no longer counts either
        final RequestSpecification withCopy = given();
        copied.forEach(cookie -> withCopy.cookie(cookie.getName(), cookie.getValue()));
        withCopy.when().get("/api/auth/me").then().statusCode(401);
        // another cookie of the WebAuthn extension (its challenge, encrypted like the session) sent as the session is nobody
        final CookieFilter challenge = new CookieFilter();
        WebAuthnEndpointHelper.obtainLoginChallenge(null, challenge);
        final RequestSpecification withChallenge = given();
        challenge.getCookieStore().getCookies().forEach(cookie -> withChallenge.cookie(SESSION_COOKIE, cookie.getValue()));
        withChallenge.when().get("/api/auth/confirm").then().statusCode(401);

        login(ADMIN_DEVICE, ADMIN_SESSION);
        given().contentType(ContentType.JSON).body("kein json").when().post("/api/auth/login")
                .then().statusCode(400).body("code", is("auth.signInFailed"));

        given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().statusCode(200).body("name", is("Dr. Muster"));
        given().filter(ADMIN_SESSION).when().get("/api/admin/users")
                .then().statusCode(200).body("find { it.me }.passkeys", is(1));
    }

    @Test
    @Order(6)
    void invitedEditorMayEditPagesButNotSettings() {
        // inviting is protected: first the passkey once more
        given().filter(ADMIN_SESSION).contentType(ContentType.JSON).body(Map.of("name", "Frau Redaktion", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(403).body("code", is("auth.confirmRequired"));
        given().filter(ADMIN_SESSION).when().get("/api/auth/confirm").then().statusCode(200).body("confirmed", is(false));
        confirm(ADMIN_DEVICE, ADMIN_SESSION);
        given().filter(ADMIN_SESSION).when().get("/api/auth/confirm").then().statusCode(200).body("confirmed", is(true));

        final String token = given().filter(ADMIN_SESSION).contentType(ContentType.JSON)
                .body(Map.of("name", "Frau Redaktion", "role", "EDITOR"))
                .when().post("/api/admin/users")
                .then().statusCode(201).extract().path("inviteToken");
        given().when().get("/api/auth/invite/" + token).then().statusCode(200).body("name", is("Frau Redaktion"));

        final CookieFilter editor = new CookieFilter();
        this.registerPasskey(token, newDevice(), editor, "Frau Redaktion");

        given().filter(editor).when().get("/api/auth/me").then().statusCode(200).body("role", is("EDITOR"));
        given().filter(editor).when().get("/api/admin/pages").then().statusCode(200);
        given().filter(editor).when().get("/api/admin/settings/site").then().statusCode(200);
        given().filter(editor).contentType(ContentType.JSON).body(Map.of("name", "X", "defaultLanguage", "de"))
                .when().put("/api/admin/settings/site").then().statusCode(403);
        given().filter(editor).when().get("/api/admin/users").then().statusCode(403);
        given().filter(editor).contentType(ContentType.JSON).body("[]").when().put("/api/admin/menus/MAIN").then().statusCode(403);

        // removed person: the session is worthless at once
        final String editorId = given().filter(ADMIN_SESSION).when().get("/api/admin/users")
                .then().extract().path("find { it.name == 'Frau Redaktion' }.id");
        given().filter(ADMIN_SESSION).when().delete("/api/admin/users/" + editorId).then().statusCode(204);
        given().filter(editor).when().get("/api/admin/pages").then().statusCode(401);
        given().filter(editor).when().get("/api/auth/me").then().statusCode(401);

        // and the old session cookie does not get in the way: the next person signs up in the same browser
        // (before, the log entry named the removed person and the database refused it)
        final String nextToken = given().filter(ADMIN_SESSION).contentType(ContentType.JSON)
                .body(Map.of("name", "Herr Nachfolger", "role", "EDITOR"))
                .when().post("/api/admin/users")
                .then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(nextToken, newDevice(), editor, "Herr Nachfolger");
        given().filter(editor).when().get("/api/auth/me").then().statusCode(200).body("name", is("Herr Nachfolger"));
    }

    @Test
    @Order(7)
    void registrationNeedsAValidInvitation() {
        final CookieFilter stranger = new CookieFilter();
        final String challenge = WebAuthnEndpointHelper.obtainRegistrationChallenge("someone", stranger);
        final JsonObject registration = newDevice().makeRegistrationJson(challenge);
        given().filter(stranger).contentType(ContentType.JSON).body(registration.encode())
                .when().post("/api/auth/register?token=erfunden-erfunden-erfunden")
                .then().statusCode(400).body("code", is("auth.inviteInvalid"));
        given().filter(stranger).contentType(ContentType.JSON).body(registration.encode())
                .when().post("/api/auth/register")
                .then().statusCode(400);
    }

    @Test
    @Order(8)
    void lastAdminCannotBeRemovedOrDemoted() {
        // an admin with only an open invitation does not count — it cannot sign in
        final String pendingAdmin = given().filter(ADMIN_SESSION).contentType(ContentType.JSON)
                .body(Map.of("name", "Admin ohne Passkey", "role", "ADMIN"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("user.id");
        final String me = given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().extract().path("id");
        given().filter(ADMIN_SESSION).when().delete("/api/admin/users/" + me).then().statusCode(409).body("code", is("users.self"));
        // the one who set CaYu up is the owner: stays admin
        given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().body("owner", is(true));
        given().filter(ADMIN_SESSION).contentType(ContentType.JSON).body(Map.of("name", "Dr. Muster", "role", "EDITOR"))
                .when().put("/api/admin/users/" + me).then().statusCode(409).body("code", is("users.owner"));
        // the owner is not chosen, it is handed over
        given().filter(ADMIN_SESSION).contentType(ContentType.JSON).body(Map.of("name", "Dr. Muster", "role", "OWNER"))
                .when().put("/api/admin/users/" + me).then().statusCode(400).body("code", is("users.role"));
        given().filter(ADMIN_SESSION).contentType(ContentType.JSON).body(Map.of("name", "Herr Owner", "role", "OWNER"))
                .when().post("/api/admin/users").then().statusCode(400).body("code", is("users.role"));
        // an admin without passkey can always be removed — that locks nobody out
        given().filter(ADMIN_SESSION).when().delete("/api/admin/users/" + pendingAdmin).then().statusCode(204);
    }

    @Test
    @Order(9)
    void auditLogNamesThePerson() {
        final String me = given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().extract().path("id");
        final Map<String, Object> translation = new java.util.HashMap<>(Map.of("slug", "wer-war-das", "title", "Wer war das?"));
        final String pageId = given().filter(ADMIN_SESSION).contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().filter(ADMIN_SESSION).when().get("/api/admin/pages/" + pageId + "/revisions")
                .then().statusCode(200).body("userId", hasItem(me)).body("userName", hasItem(notNullValue()));
    }

    @Test
    @Order(10)
    void adminTokenForScripts() {
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .when().get("/api/admin/users").then().statusCode(200);
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyX")
                .when().get("/api/admin/users").then().statusCode(401);
    }

    @Test
    @Order(10)
    void newFormRecipientNeedsConfirmation() {
        final Map<String, Object> form = new java.util.HashMap<>(Map.of("name", "Kontakt", "recipientEmail", "praxis@example.org",
                "definition", Map.of("fields", java.util.List.of(Map.of("id", "a", "type", "text", "label", Map.of("de", "A"))))));
        final CookieFilter session = this.signIn(ADMIN_DEVICE);
        given().filter(session).contentType(ContentType.JSON).body(form)
                .when().post("/api/admin/forms").then().statusCode(403).body("code", is("auth.confirmRequired"));
        final String formId = given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .contentType(ContentType.JSON).body(form)
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");

        // changing the questions is everyday work: no passkey
        form.put("name", "Kontakt neu");
        given().filter(session).contentType(ContentType.JSON).body(form)
                .when().put("/api/admin/forms/" + formId).then().statusCode(200);
        // the answers going somewhere else is not
        form.put("recipientEmail", "fremd@example.org");
        given().filter(session).contentType(ContentType.JSON).body(form)
                .when().put("/api/admin/forms/" + formId).then().statusCode(403).body("code", is("auth.confirmRequired"));
        confirm(ADMIN_DEVICE, session);
        given().filter(session).contentType(ContentType.JSON).body(form)
                .when().put("/api/admin/forms/" + formId).then().statusCode(200);
    }

    @Test
    @Order(11)
    void confirmationCountsOnlyWithTheOwnPasskey() {
        final CookieFilter editor = new CookieFilter();
        final WebAuthnHardware editorDevice = newDevice();
        final String token = given().filter(ADMIN_SESSION).contentType(ContentType.JSON)
                .body(Map.of("name", "Frau Fremd", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(token, editorDevice, editor, "Frau Fremd");

        // the editor's passkey does not confirm for the admin's session
        final CookieFilter fresh = this.signIn(ADMIN_DEVICE);
        final String challenge = WebAuthnEndpointHelper.obtainLoginChallenge(null, fresh);
        final JsonObject foreign = editorDevice.makeLoginJson(challenge);
        given().filter(fresh).contentType(ContentType.JSON).body(foreign.encode())
                .when().post("/api/auth/confirm").then().statusCode(400).body("code", is("auth.confirmOtherPerson"));
        given().filter(fresh).when().get("/api/auth/confirm").then().body("confirmed", is(false));
        given().filter(fresh).contentType(ContentType.JSON).body("kein json")
                .when().post("/api/auth/confirm").then().statusCode(400).body("code", is("auth.confirmFailed"));
        given().filter(fresh).contentType(ContentType.JSON).body("{}")
                .when().post("/api/auth/confirm").then().statusCode(400).body("code", is("auth.confirmFailed"));

        // signing out ends the confirmation
        confirm(ADMIN_DEVICE, fresh);
        given().filter(fresh).when().post("/api/auth/logout").then().statusCode(204);
        given().filter(fresh).when().get("/api/auth/confirm").then().statusCode(401);
        // the admin token is never asked; it is nobody with devices
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .when().get("/api/auth/confirm").then().statusCode(200).body("confirmed", is(true));
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .contentType(ContentType.JSON).body("{}").when().post("/api/auth/confirm").then().statusCode(404);
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .when().get("/api/admin/account/passkeys").then().statusCode(404);
    }

    @Test
    @Order(12)
    void addAnotherDeviceAndRemoveIt() {
        final CookieFilter session = this.signIn(ADMIN_DEVICE);
        final String me = given().filter(session).when().get("/api/auth/me").then().extract().path("id");
        final WebAuthnHardware phone = newDevice();

        // a stolen session cannot bring its own device
        final String refusedChallenge = WebAuthnEndpointHelper.obtainRegistrationChallenge(me, session);
        given().filter(session).contentType(ContentType.JSON).body(phone.makeRegistrationJson(refusedChallenge).encode())
                .when().post("/api/admin/account/passkeys").then().statusCode(403).body("code", is("auth.confirmRequired"));

        confirm(ADMIN_DEVICE, session);
        given().filter(session).contentType(ContentType.JSON).body("kein json")
                .when().post("/api/admin/account/passkeys").then().statusCode(400).body("code", is("auth.invalidPasskey"));
        given().filter(session).contentType(ContentType.JSON).body("{}")
                .when().post("/api/admin/account/passkeys").then().statusCode(400).body("code", is("auth.invalidPasskey"));
        final String challenge = WebAuthnEndpointHelper.obtainRegistrationChallenge(me, session);
        final String phoneId = given().filter(session).contentType(ContentType.JSON).body(phone.makeRegistrationJson(challenge).encode())
                .when().post("/api/admin/account/passkeys")
                .then().statusCode(201).body("kind", is("other")).body("createdAt", notNullValue()).extract().path("id");
        given().filter(session).when().get("/api/admin/account/passkeys").then().statusCode(200).body("size()", is(2));

        // the new device signs in
        final CookieFilter onPhone = this.signIn(phone);
        given().filter(onPhone).when().get("/api/auth/me").then().statusCode(200).body("id", is(me));

        // lost: removed, it cannot sign in any more
        given().filter(session).when().delete("/api/admin/account/passkeys/" + phoneId).then().statusCode(204);
        given().filter(session).when().get("/api/admin/account/passkeys").then().body("size()", is(1));
        final CookieFilter thief = new CookieFilter();
        final String thiefChallenge = WebAuthnEndpointHelper.obtainLoginChallenge(null, thief);
        given().filter(thief).contentType(ContentType.JSON).body(phone.makeLoginJson(thiefChallenge).encode())
                .when().post("/api/auth/login").then().statusCode(400).body("code", is("auth.signInFailed"));
        // and the session that was open on it has ended; this one goes on
        given().filter(onPhone).when().get("/api/auth/me").then().statusCode(401);
        given().filter(session).when().get("/api/auth/me").then().statusCode(200);
        given().filter(session).when().delete("/api/admin/account/passkeys/" + phoneId).then().statusCode(404);

        // the own last passkey stays
        final String last = given().filter(session).when().get("/api/admin/account/passkeys").then().extract().path("[0].id");
        given().filter(session).when().delete("/api/admin/account/passkeys/" + last).then().statusCode(409).body("code", is("passkeys.last"));
        given().filter(session).when().delete("/api/admin/users/" + me + "/passkeys/" + last).then().statusCode(409).body("code", is("passkeys.last"));
    }

    @Test
    @Order(13)
    void adminLocksOutTheLostDeviceOfAnotherPerson() {
        final CookieFilter session = this.signIn(ADMIN_DEVICE);
        confirm(ADMIN_DEVICE, session);
        final WebAuthnHardware editorDevice = newDevice();
        final String token = given().filter(session).contentType(ContentType.JSON)
                .body(Map.of("name", "Herr Verloren", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(token, editorDevice, new CookieFilter(), "Herr Verloren");
        final String editorId = given().filter(session).when().get("/api/admin/users")
                .then().extract().path("find { it.name == 'Herr Verloren' }.id");

        final String passkey = given().filter(session).when().get("/api/admin/users/" + editorId + "/passkeys")
                .then().statusCode(200).body("size()", is(1)).extract().path("[0].id");
        given().filter(session).when().get("/api/admin/users/" + java.util.UUID.randomUUID() + "/passkeys").then().statusCode(404);
        // an editor's only passkey may go: the admin invites again
        given().filter(session).when().delete("/api/admin/users/" + editorId + "/passkeys/" + passkey).then().statusCode(204);
        given().filter(session).when().get("/api/admin/users").then().body("find { it.name == 'Herr Verloren' }.passkeys", is(0));
        given().filter(session).when().get("/api/admin/audit").then().statusCode(200);

        // an admin's only passkey only while another admin can sign in
        final WebAuthnHardware secondAdminDevice = newDevice();
        final String adminToken = given().filter(session).contentType(ContentType.JSON)
                .body(Map.of("name", "Frau Zweit", "role", "ADMIN"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(adminToken, secondAdminDevice, new CookieFilter(), "Frau Zweit");
        final String secondId = given().filter(session).when().get("/api/admin/users")
                .then().extract().path("find { it.name == 'Frau Zweit' }.id");
        final String secondPasskey = given().filter(session).when().get("/api/admin/users/" + secondId + "/passkeys")
                .then().extract().path("[0].id");
        given().filter(session).when().delete("/api/admin/users/" + secondId + "/passkeys/" + secondPasskey).then().statusCode(204);

        // the second admin signs in with another device; the first admin's only passkey then is the last way in
        final String newToken = given().filter(session).when().post("/api/admin/users/" + secondId + "/invite")
                .then().statusCode(200).extract().path("inviteToken");
        final CookieFilter second = new CookieFilter();
        this.registerPasskey(newToken, secondAdminDevice, second, "Frau Zweit");
        final String me = given().filter(session).when().get("/api/auth/me").then().extract().path("id");
        final String myPasskey = given().filter(second).when().get("/api/admin/users/" + me + "/passkeys")
                .then().extract().path("[0].id");
        confirm(secondAdminDevice, second);
        given().filter(second).when().delete("/api/admin/users/" + secondId).then().statusCode(409).body("code", is("users.self"));
        // Frau Zweit removes her own passkey via the person list: refused, it is her last one
        final String hers = given().filter(second).when().get("/api/admin/account/passkeys").then().extract().path("[0].id");
        given().filter(second).when().delete("/api/admin/users/" + secondId + "/passkeys/" + hers).then().statusCode(409);
        // the first admin is the owner: another admin does not change his account — devices, new links, role, removal
        given().filter(second).when().delete("/api/admin/users/" + me + "/passkeys/" + myPasskey).then().statusCode(409).body("code", is("users.owner"));
        given().filter(second).when().post("/api/admin/users/" + me + "/invite").then().statusCode(409).body("code", is("users.owner"));
        given().filter(second).contentType(ContentType.JSON).body(Map.of("name", "Dr. Muster", "role", "EDITOR"))
                .when().put("/api/admin/users/" + me).then().statusCode(409).body("code", is("users.owner"));
        given().filter(second).when().delete("/api/admin/users/" + me).then().statusCode(409).body("code", is("users.owner"));
        // only the owner hands over — to an admin who can sign in
        given().filter(second).when().post("/api/admin/users/" + secondId + "/owner").then().statusCode(409).body("code", is("users.ownerOnly"));
        given().filter(session).when().post("/api/admin/users/" + editorId + "/owner").then().statusCode(409).body("code", is("users.ownerNeedsAdmin"));
        given().filter(session).when().post("/api/admin/users/" + me + "/owner").then().statusCode(409).body("code", is("users.ownerOnly"));
        final String invitedAdmin = given().filter(session).contentType(ContentType.JSON).body(Map.of("name", "Herr Eingeladen", "role", "ADMIN"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("user.id");
        given().filter(session).when().post("/api/admin/users/" + invitedAdmin + "/owner").then().statusCode(409).body("code", is("users.ownerNeedsAdmin"));
        given().filter(session).when().delete("/api/admin/users/" + invitedAdmin).then().statusCode(204);
        given().filter(session).when().post("/api/admin/users/" + secondId + "/owner").then().statusCode(204);
        given().filter(second).when().get("/api/auth/me").then().body("owner", is(true));
        given().filter(session).when().get("/api/admin/users").then()
                .body("find { it.name == 'Frau Zweit' }.owner", is(true)).body("find { it.name == 'Dr. Muster' }.owner", is(false));
        // now the first admin's passkey may go (Frau Zweit can still sign in) — after that, hers is the last way in
        given().filter(second).when().delete("/api/admin/users/" + me + "/passkeys/" + myPasskey).then().statusCode(204);
        // his open session ended with it
        given().filter(session).when().get("/api/auth/me").then().statusCode(401);
        given().filter(second).when().get("/api/auth/me").then().statusCode(200);
        // her last passkey stays: she is the owner now (not even the admin token changes her account) and the last admin who can sign in
        given().header("Authorization", "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz")
                .when().delete("/api/admin/users/" + secondId + "/passkeys/" + hers)
                .then().statusCode(409).body("code", is("users.owner"));
    }

    @Test
    @Order(14)
    void sessionsOnOtherDevicesEnd() {
        final String adminToken = "Bearer test-token-0123456789-abcdefghijklmnopqrstuvwxyz";
        final WebAuthnHardware laptop = newDevice();
        final CookieFilter here = new CookieFilter();
        final String token = given().header("Authorization", adminToken).contentType(ContentType.JSON)
                .body(Map.of("name", "Frau Unterwegs", "role", "EDITOR"))
                .when().post("/api/admin/users").then().statusCode(201).extract().path("inviteToken");
        this.registerPasskey(token, laptop, here, "Frau Unterwegs");
        final String me = given().filter(here).when().get("/api/auth/me").then().extract().path("id");

        // signed in elsewhere too (with the same passkey, e.g. synced to the phone): only this browser stays
        final CookieFilter elsewhere = this.signIn(laptop);
        given().filter(elsewhere).when().get("/api/admin/pages").then().statusCode(200);
        given().filter(here).when().post("/api/admin/account/sign-out-others").then().statusCode(204);
        given().filter(here).when().get("/api/admin/pages").then().statusCode(200);
        given().filter(elsewhere).when().get("/api/admin/pages").then().statusCode(401);
        // signing in again works as usual
        final CookieFilter again = this.signIn(laptop);
        given().filter(again).when().get("/api/auth/me").then().statusCode(200).body("id", is(me));

        // an admin removes the person's only device (lost): every session of the person ends
        final String passkey = given().header("Authorization", adminToken).when().get("/api/admin/users/" + me + "/passkeys")
                .then().extract().path("[0].id");
        given().header("Authorization", adminToken).when().delete("/api/admin/users/" + me + "/passkeys/" + passkey)
                .then().statusCode(204);
        given().filter(here).when().get("/api/auth/me").then().statusCode(401);
        given().filter(again).when().get("/api/auth/me").then().statusCode(401);

        // the admin token is nobody with sessions
        given().header("Authorization", adminToken).when().post("/api/admin/account/sign-out-others").then().statusCode(404);
    }

    /** Passkey once more in this session (for protected actions). */
    private static void confirm(final WebAuthnHardware device, final CookieFilter session) {
        final String challenge = WebAuthnEndpointHelper.obtainLoginChallenge(null, session);
        final JsonObject assertion = device.makeLoginJson(challenge);
        given().filter(session).contentType(ContentType.JSON).body(assertion.encode())
                .when().post("/api/auth/confirm").then().statusCode(204);
    }

    private CookieFilter signIn(final WebAuthnHardware device) {
        final CookieFilter session = new CookieFilter();
        login(device, session);
        return session;
    }

    private static void login(final WebAuthnHardware device, final CookieFilter session) {
        final String challenge = WebAuthnEndpointHelper.obtainLoginChallenge(null, session);
        final JsonObject assertion = device.makeLoginJson(challenge);
        given().filter(session).contentType(ContentType.JSON).body(assertion.encode())
                .when().post("/api/auth/login").then().statusCode(204);
    }

    private void registerPasskey(final String token, final WebAuthnHardware device, final CookieFilter session, final String name) {
        final String username = given().when().get("/api/auth/invite/" + token)
                .then().statusCode(200).body("name", is(name)).extract().path("username");
        final String challenge = WebAuthnEndpointHelper.obtainRegistrationChallenge(username, session);
        final JsonObject registration = device.makeRegistrationJson(challenge);
        given().filter(session).contentType(ContentType.JSON).body(registration.encode())
                .when().post("/api/auth/register?token=" + token)
                .then().statusCode(204);
    }
}
