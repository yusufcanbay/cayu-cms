package de.cayu.cms.core.mail;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.mail.control.MailSettingsService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** The mail server comes from the installation, with its password — and somebody saves the card in the admin for the first time. */
@QuarkusTest
@TestProfile(MailInstalledPasswordTest.InstalledServer.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MailInstalledPasswordTest {

    private static final String MAIL = "/api/admin/settings/mail";
    private static final String HOST = "smtp.example.org";
    /** The usual ports of STARTTLS and of TLS from the start. */
    private static final int PORT = 587;
    private static final int OTHER_PORT = 465;
    private static final String PASSWORD = "Installiert-123!";

    @Inject
    MailSettingsService mailSettingsService;

    public static class InstalledServer implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.mailer.host", HOST, "quarkus.mailer.port", String.valueOf(PORT),
                    "quarkus.mailer.username", "praxis@example.org", "quarkus.mailer.password", PASSWORD);
        }
    }

    @BeforeEach
    void installed() {
        TestSettings.siteWithLanguages();
        given().when().delete(MAIL).then().statusCode(200).body("source", is("installation")).body("hasPassword", is(true));
    }

    @AfterEach
    void back() {
        given().when().delete(MAIL).then().statusCode(200);
    }

    @Test
    void savedWithoutTypingItThePasswordOfTheInstallationIsKept() throws Throwable {
        this.saved(HOST, PORT, null).body("source", is("admin")).body("hasPassword", is(true));
        assertThat(this.passwordForSending()).contains(PASSWORD);
        // and it stays when saved once more
        this.saved(HOST, PORT, null).body("hasPassword", is(true));
        assertThat(this.passwordForSending()).contains(PASSWORD);
    }

    @Test
    void anotherServerNeverGetsThePasswordOfTheInstallation() throws Throwable {
        this.saved("smtp.example.net", PORT, null).body("hasPassword", is(false));
        assertThat(this.passwordForSending()).isEmpty();
        given().when().delete(MAIL).then().statusCode(200);
        this.saved(HOST, OTHER_PORT, null).body("hasPassword", is(false));
        assertThat(this.passwordForSending()).isEmpty();
    }

    @Test
    void aPasswordRemovedOnPurposeStaysRemoved() throws Throwable {
        this.saved(HOST, PORT, "").body("hasPassword", is(false));
        this.saved(HOST, PORT, null).body("hasPassword", is(false));
        assertThat(this.passwordForSending()).isEmpty();
    }

    private ValidatableResponse saved(final String host, final int port, final String password) {
        final Map<String, Object> settings = new HashMap<>(Map.of("host", host, "port", port, "security", "starttls",
                "username", "praxis@example.org", "from", "website@example.org"));
        settings.put("password", password);
        return given().contentType(ContentType.JSON).body(settings).when().put(MAIL).then().statusCode(200);
    }

    /** The password the next mail of a form would be sent with. */
    private Optional<String> passwordForSending() throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> this.mailSettingsService.stored()).map(MailSettingsService.Server::password);
    }
}
