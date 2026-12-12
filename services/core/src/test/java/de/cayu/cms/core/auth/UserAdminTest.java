package de.cayu.cms.core.auth;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** People in the admin: renamed, given another role, invited again for another device. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class UserAdminTest {

    private static final String USERS = "/api/admin/users";

    @Test
    void personIsRenamedGetsAnotherRoleAndANewInvitation() {
        final String name = "Redaktion " + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().post(USERS).then().statusCode(201).extract().path("user.id");

        given().contentType(ContentType.JSON).body(Map.of("name", "  " + name + " (Praxis)  ", "role", "ADMIN"))
                .when().put(USERS + "/" + id).then().statusCode(200)
                .body("name", is(name + " (Praxis)")).body("role", is("ADMIN"));

        // another device: a new link to set up one more passkey
        final String first = given().when().post(USERS + "/" + id + "/invite").then().statusCode(200).extract().path("inviteToken");
        final String second = given().when().post(USERS + "/" + id + "/invite").then().statusCode(200).extract().path("inviteToken");
        assertThat(first).isNotBlank().isNotEqualTo(second);
        // the earlier link, never used, no longer opens the account — only the newest does
        given().when().get("/api/auth/invite/" + first).then().statusCode(404);
        given().when().get("/api/auth/invite/" + second).then().statusCode(200);

        // back to the editorial team: an admin who cannot sign in yet locks nobody out
        given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().put(USERS + "/" + id).then().statusCode(200).body("role", is("EDITOR")).body("owner", is(false));
        // the admin token is not the owner: it hands nothing over
        given().when().post(USERS + "/" + id + "/owner").then().statusCode(409).body("code", is("users.ownerOnly"));

        given().when().post(USERS + "/" + UUID.randomUUID() + "/invite").then().statusCode(404);
        given().when().delete(USERS + "/" + id).then().statusCode(204);
    }

    @Test
    void areasCategoriesAndReviewingAreForTheEditorialTeamOnlyAndForWhatExists() {
        final String admin = this.person("ADMIN");
        final String editor = this.person("EDITOR");
        final String unknown = UUID.randomUUID().toString();
        try {
            // an admin may do everything anyway: no areas, categories or reviewing of their own
            this.put(admin, "/areas", Map.of("pages", List.of())).statusCode(400).body("code", is("users.areasOnlyEditor"));
            this.put(admin, "/event-categories", Map.of("categories", List.of())).statusCode(400).body("code", is("users.categoriesOnlyEditor"));
            this.put(admin, "/reviewer", Map.of("reviewer", true)).statusCode(400).body("code", is("users.reviewerOnlyEditor"));
            // a page or a category that is not there
            this.put(editor, "/areas", Map.of("pages", List.of(unknown))).statusCode(400).body("code", is("users.areaUnknown"));
            this.put(editor, "/event-categories", Map.of("categories", List.of(unknown))).statusCode(400).body("code", is("users.categoryUnknown"));
        } finally {
            given().when().delete(USERS + "/" + admin).then().statusCode(204);
            given().when().delete(USERS + "/" + editor).then().statusCode(204);
        }
    }

    private String person(final String role) {
        final String name = role + " " + UUID.randomUUID().toString().substring(0, 8);
        return given().contentType(ContentType.JSON).body(Map.of("name", name, "role", role)).when().post(USERS).then().statusCode(201)
                .extract().path("user.id");
    }

    private ValidatableResponse put(final String id, final String part, final Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().put(USERS + "/" + id + part).then();
    }
}
