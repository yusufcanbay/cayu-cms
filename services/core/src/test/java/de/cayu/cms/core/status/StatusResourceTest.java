package de.cayu.cms.core.status;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
class StatusResourceTest {

    @Test
    void statusReturnsUp() {
        given()
                .when().get("/api/status")
                .then()
                .statusCode(200)
                .body("state", is("UP"));
    }
}
