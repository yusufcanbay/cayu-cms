package de.cayu.cms.core.auth;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;

/** Only admins see or change how people sign in. */
@QuarkusTest
@TestSecurity(user = "test-editor", roles = "EDITOR")
class OidcSettingsAccessTest {

    private static final String OIDC = "/api/admin/settings/oidc";

    @Test
    void editorsCannotSeeOrChangeIt() {
        given().when().get(OIDC).then().statusCode(403);
        given().contentType(ContentType.JSON)
                .body(Map.of("issuer", "https://login.example.org", "clientId", "cayu", "secret", "x", "name", "Login"))
                .when().put(OIDC).then().statusCode(403);
        given().when().delete(OIDC).then().statusCode(403);
    }
}
