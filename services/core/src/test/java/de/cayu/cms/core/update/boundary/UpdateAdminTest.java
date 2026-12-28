package de.cayu.cms.core.update.boundary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/** Settings → Version: what the server wrote, and "update now" only for the version it offers — only for admins. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class UpdateAdminTest {

    private static final String UPDATE = "/api/admin/update";
    /** cayu.state.dir in the test profile (application.properties). */
    private static final Path STATE = Path.of("build/test-state");
    private static final Path FOLDER = STATE.resolve("update");
    private static final Path WANTED = STATE.resolve("update-wanted");

    @AfterEach
    void back() throws IOException {
        Files.deleteIfExists(WANTED);
        for (final String name : new String[] {"running", "available", "checked"}) {
            Files.deleteIfExists(FOLDER.resolve(name));
        }
    }

    @Test
    void withoutAWordOfTheServerNothingIsKnownOrOffered() {
        given().when().get(UPDATE).then().statusCode(200).body("known", is(false)).body("available", nullValue());
        this.ask("v0.2.0").statusCode(409).body("code", is("update.notOffered"));
    }

    @Test
    void theOfferedVersionIsAskedFor() throws IOException {
        Files.createDirectories(FOLDER);
        Files.writeString(FOLDER.resolve("running"), "v0.1.1");
        Files.writeString(FOLDER.resolve("available"), "v0.2.0");
        Files.writeString(FOLDER.resolve("checked"), "2026-12-28T03:15:07Z");
        given().when().get(UPDATE).then().statusCode(200).body("running", is("v0.1.1")).body("available", is("v0.2.0")).body("newFeatures", is(true))
                .body("checkedAt", is("2026-12-28T03:15:07Z"));
        this.ask("v0.3.0").statusCode(409);
        this.ask("v0.2.0").statusCode(200).body("requested", is("v0.2.0"));
        assertThat(WANTED).hasContent("v0.2.0");
    }

    /** The version is offered, only the server could not write the request down (disk full, wrong rights): another answer than "not offered". */
    @Test
    void aRequestThatCannotBeWrittenSaysSo() throws IOException {
        Files.createDirectories(FOLDER);
        Files.writeString(FOLDER.resolve("running"), "v0.1.1");
        Files.writeString(FOLDER.resolve("available"), "v0.2.0");
        // a folder in the place of the file: writing fails
        Files.createDirectory(WANTED);
        this.ask("v0.2.0").statusCode(503).body("code", is("update.notWritten"));
        given().when().get(UPDATE).then().statusCode(200).body("available", is("v0.2.0")).body("requested", nullValue());
    }

    @Test
    void aVersionMustBeGiven() {
        this.ask("").statusCode(400);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsCannotSeeOrStartIt() {
        given().when().get(UPDATE).then().statusCode(403);
        this.ask("v0.2.0").statusCode(403);
    }

    private ValidatableResponse ask(final String version) {
        return given().contentType(ContentType.JSON).body("{\"version\": \"" + version + "\"}").when().post(UPDATE).then();
    }
}
