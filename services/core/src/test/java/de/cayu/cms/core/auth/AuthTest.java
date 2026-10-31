package de.cayu.cms.core.auth;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.is;

import de.cayu.cms.core.auth.control.SetupCode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.webauthn.WebAuthnEndpointHelper;
import io.quarkus.test.security.webauthn.WebAuthnHardware;
import io.restassured.filter.cookie.CookieFilter;
import io.restassured.http.ContentType;
import io.vertx.core.json.JsonObject;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.URI;
import java.util.Map;

/**
 * The whole passkey flow with a simulated authenticator: setup of the first admin, invitation, sign-in, sign-out.
 * Ordered: setup is only possible while nobody exists.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthTest {

    private static final String ORIGIN = "http://localhost:8091";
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
        given().when().get("/api/auth/status").then().statusCode(200).body("setupRequired", is(true));
    }

    @Test
    @Order(2)
    void extensionRegistrationEndpointIsSwitchedOff() {
        given().contentType(ContentType.JSON).body("{}").when().post("/q/webauthn/register").then().statusCode(404);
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
        given().filter(ADMIN_SESSION).when().post("/api/auth/logout").then().statusCode(204);
        given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().statusCode(401);

        final String challenge = WebAuthnEndpointHelper.obtainLoginChallenge(null, ADMIN_SESSION);
        final JsonObject login = ADMIN_DEVICE.makeLoginJson(challenge);
        WebAuthnEndpointHelper.invokeLogin(login, ADMIN_SESSION);

        given().filter(ADMIN_SESSION).when().get("/api/auth/me").then().statusCode(200).body("name", is("Dr. Muster"));
        given().filter(ADMIN_SESSION).when().get("/api/admin/users")
                .then().statusCode(200).body("find { it.me }.passkeys", is(1));
    }

    @Test
    @Order(6)
    void invitedEditorMayEditPagesButNotSettings() {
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
        given().filter(editor).when().get("/api/admin/pages").then().statusCode(403);
        given().filter(editor).when().get("/api/auth/me").then().statusCode(404);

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
        given().filter(ADMIN_SESSION).contentType(ContentType.JSON).body(Map.of("name", "Dr. Muster", "role", "EDITOR"))
                .when().put("/api/admin/users/" + me).then().statusCode(409).body("code", is("users.lastAdmin"));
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
