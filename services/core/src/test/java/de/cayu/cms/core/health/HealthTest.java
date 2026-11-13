package de.cayu.cms.core.health;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

/** What Docker reads at /q/health/ready and the admin sees under Settings — the same checks, all CaYu's own names. */
@QuarkusTest
class HealthTest {

    private static final String ADMIN_HEALTH = "/api/admin/health";

    @Test
    void readyNamesTheDatabaseAndBothFolders() {
        given().when().get("/q/health/ready").then().statusCode(200)
                .body("status", is("UP"))
                .body("checks.name", hasItems("database", "website", "media", "build"))
                .body("checks.find { it.name == 'media' }.data.freeBytes", greaterThan(0L));
        given().when().get("/q/health/live").then().statusCode(200).body("status", is("UP"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theAdminSeesEveryPartInItsOrderWithTheFreeSpace() {
        given().when().get(ADMIN_HEALTH).then().statusCode(200)
                .body("up", is(true))
                .body("parts.name", contains("database", "website", "media", "build", "disk"))
                // built at the start already
                .body("parts.find { it.name == 'build' }.builtAt", notNullValue())
                .body("parts.up", everyItem(is(true)))
                .body("parts.find { it.name == 'website' }.freeBytes", notNullValue());
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsDoNotSeeTheServer() {
        given().when().get(ADMIN_HEALTH).then().statusCode(403);
    }
}
