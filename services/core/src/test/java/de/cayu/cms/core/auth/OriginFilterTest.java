package de.cayu.cms.core.auth;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/** Changes in the admin and at signing in only from the admin itself; reading and scripts without browser headers are not affected. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class OriginFilterTest {

    /** The origin of the admin in tests (quarkus.webauthn.origins). */
    private static final String OWN = "http://localhost:8091";
    private static final String NEIGHBOUR = "https://andere.example.org";
    private static final String MENUS = "/api/admin/menus/MAIN";

    @Test
    void changesFromAnotherOriginAreRefused() {
        given().header("Origin", NEIGHBOUR).contentType(ContentType.JSON).body(Map.of())
                .when().post("/api/auth/logout").then().statusCode(403).body("code", is("auth.foreignOrigin"));
        given().header("Sec-Fetch-Site", "same-site").when().post("/api/auth/logout").then().statusCode(403);
        given().header("Sec-Fetch-Site", "cross-site").header("Origin", OWN).when().post("/api/auth/logout").then().statusCode(403);
    }

    @Test
    void theAdminItselfReadingAndScriptsPass() {
        given().header("Origin", OWN).header("Sec-Fetch-Site", "same-origin").when().post("/api/auth/logout").then().statusCode(204);
        given().header("Sec-Fetch-Site", "none").when().post("/api/auth/logout").then().statusCode(204);
        // no browser headers: a script with the admin token
        given().when().post("/api/auth/logout").then().statusCode(204);
        // reading changes nothing
        given().header("Origin", NEIGHBOUR).header("Sec-Fetch-Site", "cross-site").when().get(MENUS).then().statusCode(200);
    }
}
