package de.cayu.cms.core;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import de.cayu.cms.core.auth.control.RecoveryService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The emergency link on the server ({@code scripts/docker.sh recovery "Name"}): a new admin, or a new link for one who
 * lost the passkey — printed for the person at the server, never logged.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CayuMainTest {

    @Inject
    RecoveryService recoveryService;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private PrintStream originalOut;
    private PrintStream originalErr;
    private String name;

    @BeforeEach
    void capture() {
        this.originalOut = System.out;
        this.originalErr = System.err;
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
        this.name = "Notfall " + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void restore() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
        final List<String> ids = given().when().get("/api/admin/users").then().extract().path("findAll { it.name == '" + this.name + "' }.id");
        ids.forEach(id -> given().when().delete("/api/admin/users/" + id).then().statusCode(204));
    }

    @Test
    void recoveryPrintsAnInvitationLinkForANewOrTheSameAdmin() throws Exception {
        assertThat(this.main().run("recovery", "Notfall", this.name.substring("Notfall ".length()))).isZero();
        final String first = this.out.toString(StandardCharsets.UTF_8);
        assertThat(first).contains("Neue Admin-Person „" + this.name + "“ angelegt.")
                .containsPattern("https?://[^\\s]+/admin/invite#\\S+");

        // the same name again (any case): a new link for that person, nobody new
        this.out.reset();
        assertThat(this.main().run("recovery", this.name.toUpperCase())).isZero();
        assertThat(this.out.toString(StandardCharsets.UTF_8)).contains("Notfallzugang für „" + this.name + "“.");
    }

    @Test
    void recoveryWithoutANameFails() throws Exception {
        assertThat(this.main().run("recovery")).isEqualTo(1);
        assertThat(this.err.toString(StandardCharsets.UTF_8)).startsWith("Notfallzugang fehlgeschlagen: name required");
    }

    private CayuMain main() {
        final CayuMain main = new CayuMain();
        main.recoveryService = this.recoveryService;
        main.origins = List.of("https://praxis.example");
        return main;
    }
}
