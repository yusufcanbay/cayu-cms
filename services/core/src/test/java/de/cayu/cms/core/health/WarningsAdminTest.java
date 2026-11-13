package de.cayu.cms.core.health;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/** Where the mails of a warning go — set by admins, empty = the mail address of the main address. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class WarningsAdminTest {

    private static final String WARNINGS = "/api/admin/settings/warnings";

    @AfterEach
    void back() {
        this.save("");
    }

    @Test
    void anAddressIsSetAndRemovedAgain() {
        this.save("technik@praxis-muster.de").statusCode(200).body("to", is("technik@praxis-muster.de"));
        given().when().get(WARNINGS).then().statusCode(200).body("to", is("technik@praxis-muster.de"));
        this.save("").statusCode(200).body("to", is(""));
        given().when().get(WARNINGS).then().statusCode(200).body("to", is(""));
    }

    @Test
    void onlyAMailAddressIsTaken() {
        this.save("keine adresse").statusCode(400);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsCannotSeeOrChangeIt() {
        given().when().get(WARNINGS).then().statusCode(403);
        this.save("technik@praxis-muster.de").statusCode(403);
    }

    private ValidatableResponse save(final String to) {
        return given().contentType(ContentType.JSON).body("{\"to\": \"" + to + "\"}").when().put(WARNINGS).then();
    }
}
