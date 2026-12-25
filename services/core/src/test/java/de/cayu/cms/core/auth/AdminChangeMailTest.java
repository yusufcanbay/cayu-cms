package de.cayu.cms.core.auth;

import java.util.List;
import java.util.Map;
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
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.health.boundary.WarningsDto;
import de.cayu.cms.core.health.control.WarningSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** The warning address hears of every step into or out of the admins — and of nothing that only concerns the editorial team. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class AdminChangeMailTest {

    private static final String USERS = "/api/admin/users";
    private static final String TO = "warnung@praxis-muster.de";
    /** Length of the random part of a name, so runs do not meet each other. */
    private static final int SUFFIX = 8;

    @Inject
    MockMailbox mailbox;

    @Inject
    WarningSettings warningSettings;

    private String before;

    @BeforeEach
    void setUp() throws Throwable {
        TestSettings.siteWithLanguages();
        this.before = VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.get()).to();
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(TO, null)));
        this.mailbox.clear();
    }

    @AfterEach
    void tearDown() throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(this.before, null)));
    }

    @Test
    void everyStepIntoOrOutOfTheAdminsIsMailed() {
        final String name = "Admin " + UUID.randomUUID().toString().substring(0, SUFFIX);
        final String id = given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "ADMIN"))
                .when().post(USERS).then().statusCode(201).extract().path("user.id");
        this.expectMail(name + " ist jetzt Admin");

        given().when().post(USERS + "/" + id + "/invite").then().statusCode(200);
        this.expectMail("weiteres Gerät");

        given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().put(USERS + "/" + id).then().statusCode(200);
        this.expectMail(name + " ist nicht mehr Admin");

        // the editorial team: renamed, invited again, deleted — nothing for the warning address
        given().contentType(ContentType.JSON).body(Map.of("name", name + " (Redaktion)", "role", "EDITOR"))
                .when().put(USERS + "/" + id).then().statusCode(200);
        given().when().post(USERS + "/" + id + "/invite").then().statusCode(200);
        given().when().delete(USERS + "/" + id).then().statusCode(204);
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();

        final String admin = given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "ADMIN"))
                .when().post(USERS).then().statusCode(201).extract().path("user.id");
        this.mailbox.clear();
        given().when().delete(USERS + "/" + admin).then().statusCode(204);
        this.expectMail("entfernt");
    }

    @Test
    void anInvitedEditorIsNotMailed() {
        final String name = "Redaktion " + UUID.randomUUID().toString().substring(0, SUFFIX);
        final String id = given().contentType(ContentType.JSON).body(Map.of("name", name, "role", "EDITOR"))
                .when().post(USERS).then().statusCode(201).extract().path("user.id");
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();
        given().when().delete(USERS + "/" + id).then().statusCode(204);
    }

    private void expectMail(final String what) {
        final List<Mail> sent = List.copyOf(this.mailbox.getMailsSentTo(TO));
        this.mailbox.clear();
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().getSubject()).contains("Änderung bei den Admins");
        // the test's admin token is no person: changed without signing in
        assertThat(sent.getFirst().getText()).contains(what).contains("ohne Anmeldung").contains("/admin/users");
    }
}
