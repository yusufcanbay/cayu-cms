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
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.auth.control.AdminChangeMail;
import de.cayu.cms.core.auth.control.RecoveryService;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.health.boundary.WarningsDto;
import de.cayu.cms.core.health.control.WarningSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;

/**
 * The emergency link on the server ({@code scripts/docker.sh recovery "Name"}): a new admin, or a new link for one who
 * lost the passkey — printed for the person at the server, never logged.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CayuMainTest {

    /** Another validity than the default 7: the printed text follows the setting. */
    private static final int INVITE_DAYS = 30;
    /** What a failed command returns to the shell (CayuMain). */
    private static final int EXIT_FAILED = 1;
    private static final String WARN_TO = "warnung@praxis-muster.de";

    @Inject
    RecoveryService recoveryService;

    @Inject
    UserService userService;

    @Inject
    AdminChangeMail adminChangeMail;

    @Inject
    WarningSettings warningSettings;

    @Inject
    MockMailbox mailbox;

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
        // the owner cannot be removed: if no owner was there before, the test's admin stays (it cannot sign in; a setup takes over from it)
        final List<String> ids = given().when().get("/api/admin/users").then()
                .extract().path("findAll { it.name == '" + this.name + "' && !it.owner }.id");
        ids.forEach(id -> given().when().delete("/api/admin/users/" + id).then().statusCode(204));
    }

    @Test
    void recoveryPrintsAnInvitationLinkForANewOrTheSameAdmin() throws Exception {
        assertThat(this.main().run("recovery", "Notfall", this.name.substring("Notfall ".length()))).isZero();
        final String first = this.out.toString(StandardCharsets.UTF_8);
        assertThat(first).contains("Neue Admin-Person „" + this.name + "“ angelegt.")
                .containsPattern("https?://[^\\s]+/admin/invite#\\S+").contains("(" + INVITE_DAYS + " Tage gültig");

        // the same name again (any case): a new link for that person, nobody new
        this.out.reset();
        assertThat(this.main().run("recovery", this.name.toUpperCase())).isZero();
        assertThat(this.out.toString(StandardCharsets.UTF_8)).contains("Notfallzugang für „" + this.name + "“.");
    }

    @Test
    void ownerFromTheServerAndBack() throws Throwable {
        final String before = given().when().get("/api/admin/users").then().extract().path("find { it.owner }.name");
        assertThat(this.main().run("recovery", this.name)).isZero();

        final String warnTo = VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.get()).to();
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(WARN_TO, null)));
        this.mailbox.clear();
        try {
            assertThat(this.main().run("owner", this.name)).isZero();
            // the warning address hears of it: a command on the server, nobody signed in
            final List<Mail> sent = List.copyOf(this.mailbox.getMailsSentTo(WARN_TO));
            assertThat(sent).hasSize(1);
            assertThat(sent.getFirst().getText()).contains(this.name + " ist jetzt Inhaber").contains("ohne Anmeldung");
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(warnTo, null)));
        }
        assertThat(this.out.toString(StandardCharsets.UTF_8)).contains("„" + this.name + "“ ist jetzt Inhaber der Website.");
        given().when().get("/api/admin/users").then().body("findAll { it.owner }.name", contains(this.name));

        // an unknown name changes nothing
        assertThat(this.main().run("owner", "Niemand " + UUID.randomUUID())).isEqualTo(EXIT_FAILED);
        assertThat(this.err.toString(StandardCharsets.UTF_8)).startsWith("Inhaber nicht geändert: no admin with this name");
        if (before != null) {
            assertThat(this.main().run("owner", before)).isZero();
        }
    }

    @Test
    void ownerWithoutANameFails() throws Exception {
        assertThat(this.main().run("owner")).isEqualTo(EXIT_FAILED);
        assertThat(this.err.toString(StandardCharsets.UTF_8)).startsWith("Inhaber nicht geändert: no admin with this name");
    }

    @Test
    void recoveryWithoutANameFails() throws Exception {
        assertThat(this.main().run("recovery")).isEqualTo(EXIT_FAILED);
        assertThat(this.err.toString(StandardCharsets.UTF_8)).startsWith("Notfallzugang fehlgeschlagen: name required");
    }

    private CayuMain main() {
        final CayuMain main = new CayuMain();
        main.recoveryService = this.recoveryService;
        main.userService = this.userService;
        main.adminChangeMail = this.adminChangeMail;
        main.origins = List.of("https://praxis.example");
        main.inviteDays = INVITE_DAYS;
        return main;
    }
}
