package de.cayu.cms.core.extension;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

/**
 * Other programs next to CaYu (docker/extensions/): their entries in the admin and the check who is signed in — both only while the frame for
 * other programs is on. The test profile names one good entry and one that leads elsewhere (application.properties): that one is left out.
 */
@QuarkusTest
class ExtensionTest {

    private static final String EXTENSIONS = "/api/admin/extensions";
    private static final String CHECK = "/api/auth/check";
    private static final String SWITCH = "/api/admin/settings/frame";

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void onlyWhileTheFrameIsOn() {
        given().when().get(EXTENSIONS).then().statusCode(200).body("$", empty());
        given().when().get(CHECK).then().statusCode(404);
        try {
            given().contentType(ContentType.JSON).body(Map.of("enabled", true)).when().put(SWITCH).then().statusCode(200);
            given().when().get(EXTENSIONS).then().statusCode(200).body("name", contains("Laden")).body("href", contains("/laden/admin/"));
            given().when().get(CHECK).then().statusCode(200).header("X-Cayu-User", is("test-admin")).header("X-Cayu-Roles", is("ADMIN"))
                    .header("X-Cayu-Name", is(""));
        } finally {
            given().contentType(ContentType.JSON).body(Map.of("enabled", false)).when().put(SWITCH).then().statusCode(200);
        }
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsSeeNoEntries() {
        given().when().get(EXTENSIONS).then().statusCode(403);
    }

    @Test
    void withoutSignInTheCheckSaysNo() {
        given().when().get(CHECK).then().statusCode(401);
    }
}
