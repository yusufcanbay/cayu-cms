package de.cayu.cms.core.mail;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;

/** The mail server is the admins' — editors neither see nor change it. */
@QuarkusTest
@TestSecurity(user = "test-editor", roles = "EDITOR")
class MailSettingsAccessTest {

    @Test
    void editorsCannotSeeOrChangeTheMailServer() {
        given().when().get("/api/admin/settings/mail").then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("settings", Map.of(), "to", "a@example.org"))
                .when().post("/api/admin/settings/mail/test").then().statusCode(403);
    }
}
