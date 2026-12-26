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
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;

@QuarkusTest
class AuditAdminResourceTest {

    private static final String AUDIT = "/api/admin/audit";
    private static final String COUNT = AUDIT + "/count";

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void logShowsNewestFirstWithNamesPageByPage() {
        final String id = this.createAndDelete("log-seite", "Log-Seite");

        final JsonPath log = given().when().get(AUDIT).then().statusCode(200).extract().jsonPath();
        assertThat(log.getString("[0].action")).isEqualTo("DELETED");
        assertThat(log.getString("[0].entityType")).isEqualTo("Page");
        assertThat(log.getString("[0].label")).isEqualTo("Log-Seite");
        assertThat(log.getString("[1].action")).isEqualTo("CREATED");
        assertThat(log.getString("[1].entityId")).isEqualTo(id);

        // pages of one entry: the second page is the second entry
        final List<String> second = given().queryParam("size", 1).queryParam("page", 1).when().get(AUDIT)
                .then().statusCode(200).extract().jsonPath().getList("id");
        assertThat(second).containsExactly(log.getString("[1].id"));
        // oldest first
        final String oldest = given().queryParam("dir", "asc").queryParam("size", 1).when().get(AUDIT)
                .then().statusCode(200).extract().jsonPath().getString("[0].id");
        assertThat(oldest).isNotEqualTo(log.getString("[0].id"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void searchAndFiltersFindTheEntriesAndCountThem() {
        this.createAndDelete("suche-seite", "Suchbare Seite");

        // the name, in any case and in part
        final JsonPath found = given().queryParam("q", "SUCHBARE").when().get(AUDIT).then().statusCode(200).extract().jsonPath();
        assertThat(found.getList("label")).containsOnly("Suchbare Seite").hasSize(2);
        given().queryParam("q", "SUCHBARE").when().get(COUNT).then().statusCode(200).body(is("2"));

        // kind and action: only the deletion of a page
        final JsonPath deleted = given().queryParam("q", "suchbare").queryParam("type", "Page").queryParam("action", "DELETED")
                .when().get(AUDIT).then().statusCode(200).extract().jsonPath();
        assertThat(deleted.getList("action")).containsExactly("DELETED");
        given().queryParam("q", "suchbare").queryParam("type", "Media").when().get(COUNT).then().statusCode(200).body(is("0"));

        // by person: entries of the admin token (no person) come last, the request just works
        given().queryParam("sort", "person").queryParam("dir", "asc").when().get(AUDIT).then().statusCode(200);
        given().queryParam("type", "Seite").when().get(AUDIT).then().statusCode(400).body("code", is("audit.unknownType"));
        given().queryParam("size", 5000).when().get(AUDIT).then().statusCode(200)
                .body("size()", lessThanOrEqualTo(AuditAdminResource.MAX_SIZE));
    }

    /** "%", "_" and the sign that marks them are typed as themselves: they find what holds them, not everything. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void searchTakesEverySignAsItIs() {
        this.createAndDelete("suche-zeichen", "Rabatt 50% auf A_B!");
        this.createAndDelete("suche-ohne", "Rabatt 50 auf AxB");
        for (final String typed : List.of("50%", "a_b", "b!", "50% auf a_b!")) {
            final JsonPath found = given().queryParam("q", typed).when().get(AUDIT).then().statusCode(200).extract().jsonPath();
            assertThat(found.getList("label")).as(typed).containsOnly("Rabatt 50% auf A_B!").hasSize(2);
        }
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsDoNotSeeTheLog() {
        given().when().get(AUDIT).then().statusCode(403);
        given().when().get(COUNT).then().statusCode(403);
    }

    private String createAndDelete(final String slug, final String title) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", title))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
        return id;
    }
}
