package de.cayu.cms.core.audit.boundary;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditAdminResourceTest {

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void logShowsNewestFirstWithNamesAndPagesBackwards() {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "log-seite", "title", "Log-Seite"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);

        final JsonPath log = given().when().get("/api/admin/audit").then().statusCode(200).extract().jsonPath();
        assertThat(log.getString("[0].action")).isEqualTo("DELETED");
        assertThat(log.getString("[0].entityType")).isEqualTo("Page");
        assertThat(log.getString("[0].label")).isEqualTo("Log-Seite");
        assertThat(log.getString("[1].action")).isEqualTo("CREATED");
        assertThat(log.getString("[1].entityId")).isEqualTo(id);

        // older entries: everything before the first one shown
        final List<String> older = given().queryParam("before", log.getString("[0].id")).when().get("/api/admin/audit")
                .then().statusCode(200).extract().jsonPath().getList("id");
        assertThat(older).startsWith(log.getString("[1].id")).doesNotContain(log.getString("[0].id"));
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsDoNotSeeTheLog() {
        given().when().get("/api/admin/audit").then().statusCode(403);
    }
}
