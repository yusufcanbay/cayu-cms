package de.cayu.cms.core.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** People in the admin: renamed, given another role, invited again for another device. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class UserAdminTest {

    private static final String USERS = "/api/admin/users";
    /** How long an invitation is valid (cayu.invite.validity-days, its default). */
    private static final Duration INVITE_DAYS = Duration.ofDays(7);
    private static final Duration ONE_MINUTE = Duration.ofMinutes(1);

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
    void openInvitationShowsUntilWhenAndIsWithdrawnWithoutThePerson() throws Throwable {
        // ticket #3: who was invited and has not come yet, until when — and the link taken back
        final String name = "Eingeladen " + UUID.randomUUID().toString().substring(0, 8);
        final ValidatableResponse created = given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().post(USERS).then().statusCode(201);
        final String id = created.extract().path("user.id");
        final String token = created.extract().path("inviteToken");
        final Instant until = Instant.parse(created.extract().path("user.inviteUntil"));
        assertThat(until).isBetween(Instant.now().plus(INVITE_DAYS).minus(ONE_MINUTE), Instant.now().plus(INVITE_DAYS));
        given().when().get(USERS).then().body(this.of(name, "inviteUntil"), notNullValue());

        // at its end the link is worthless — one second before it is still open
        this.expireAt(id, Instant.now().plus(ONE_MINUTE));
        given().when().get(USERS).then().body(this.of(name, "inviteUntil"), notNullValue());
        this.expireAt(id, Instant.now().minusSeconds(1));
        given().when().get(USERS).then().body(this.of(name, "inviteUntil"), nullValue());
        this.expireAt(id, Instant.now().plus(ONE_MINUTE));

        given().when().delete(USERS + "/" + id + "/invite").then().statusCode(200).body("inviteUntil", nullValue())
                .body("name", is(name));
        given().when().get("/api/auth/invite/" + token).then().statusCode(404);
        given().when().get(USERS).then().body(this.of(name, "inviteUntil"), nullValue());
        // nothing open: withdrawing again changes nothing
        given().when().delete(USERS + "/" + id + "/invite").then().statusCode(200);
        given().when().delete(USERS + "/" + UUID.randomUUID() + "/invite").then().statusCode(404);

        given().when().delete(USERS + "/" + id).then().statusCode(204);
    }

    /** The field of the person of this name in the list. */
    private String of(final String name, final String field) {
        return "find { it.name == '" + name + "' }." + field;
    }

    /** The person's invitations end at {@code at}. */
    private void expireAt(final String userId, final Instant at) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "UPDATE invite SET expires_at = ?1 WHERE user_id = CAST(?2 AS uuid)").setParameter(1, at).setParameter(2, userId).executeUpdate())));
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
