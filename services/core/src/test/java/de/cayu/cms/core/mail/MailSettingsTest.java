package de.cayu.cms.core.mail;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.setting.entity.SiteSetting;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MailSettingsTest {

    private static final String MAIL = "/api/admin/settings/mail";
    /** SMTPS instead of the 587 of {@link #settings}: another server for a stored password. */
    private static final int OTHER_PORT = 465;

    @Inject
    MockMailbox mailbox;

    @BeforeEach
    void clean() {
        TestSettings.siteWithLanguages();
        given().when().delete(MAIL).then().statusCode(200);
        this.mailbox.clear();
    }

    @AfterEach
    void back() {
        given().when().delete(MAIL).then().statusCode(200);
    }

    @Test
    void withoutOwnSettingsTheInstallationsServerIsShown() {
        given().when().get(MAIL).then().statusCode(200)
                .body("source", is("installation"))
                .body("security", is("starttls"))
                .body("testMode", is(true))
                .body("password", nullValue());
    }

    @Test
    void passwordIsSealedNeverReturnedKeptAndRemoved() throws Throwable {
        this.save(this.settings("Geheim-123!")).then().statusCode(200)
                .body("source", is("admin")).body("host", is("smtp.example.org")).body("hasPassword", is(true))
                .body("password", nullValue());
        final JsonNode stored = this.stored();
        assertThat(stored.path("password").asString()).startsWith("v1:").doesNotContain("Geheim");
        assertThat(stored.toString()).doesNotContain("Geheim-123!");

        // without a password: the stored one stays; "" removes it
        this.save(this.settings(null)).then().statusCode(200).body("hasPassword", is(true));
        assertThat(this.stored().path("password").asString()).isEqualTo(stored.path("password").asString());
        this.save(this.settings("")).then().statusCode(200).body("hasPassword", is(false));

        given().when().delete(MAIL).then().statusCode(200).body("source", is("installation"));
    }

    @Test
    void anotherServerNeedsThePasswordTypedAgain() {
        this.save(this.settings("Geheim-123!")).then().statusCode(200).body("hasPassword", is(true));
        // the same server written differently keeps it
        final Map<String, Object> sameServer = this.settings(null);
        sameServer.put("host", "SMTP.Example.org");
        this.save(sameServer).then().statusCode(200).body("hasPassword", is(true));
        // another port is another server: the stored password never goes there
        final Map<String, Object> otherPort = this.settings(null);
        otherPort.put("port", OTHER_PORT);
        this.save(otherPort).then().statusCode(200).body("hasPassword", is(false));

        this.save(this.settings("Geheim-123!")).then().statusCode(200).body("hasPassword", is(true));
        final Map<String, Object> otherHost = this.settings(null);
        otherHost.put("host", "smtp.example.net");
        this.save(otherHost).then().statusCode(200).body("hasPassword", is(false));
    }

    @Test
    void onlyEncryptedConnectionsAndRealAddressesAreAccepted() {
        final Map<String, Object> plain = this.settings(null);
        plain.put("security", "none");
        this.save(plain).then().statusCode(400);
        final Map<String, Object> wrongHost = this.settings(null);
        wrongHost.put("host", "smtp.example.org; rm -rf /");
        this.save(wrongHost).then().statusCode(400);
        final Map<String, Object> wrongFrom = this.settings(null);
        wrongFrom.put("from", "website");
        this.save(wrongFrom).then().statusCode(400);
    }

    @Test
    void testMailGoesOutWithTheTypedSettings() {
        given().contentType(ContentType.JSON).body(Map.of("settings", this.settings("x"), "to", "praxis@example.org"))
                .when().post(MAIL + "/test").then().statusCode(200).body("sent", is(true)).body("testMode", is(true));
        final List<Mail> mails = this.mailbox.getMailsSentTo("praxis@example.org");
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getSubject()).startsWith("Test-Mail von ");
        // nothing saved by testing
        given().when().get(MAIL).then().body("source", is("installation"));
    }

    @Test
    void testMailWithoutANewPasswordUsesTheStoredOne() {
        this.save(this.settings("Geheim-123!")).then().statusCode(200).body("hasPassword", is(true));
        given().contentType(ContentType.JSON).body(Map.of("settings", this.settings(null), "to", "praxis@example.org"))
                .when().post(MAIL + "/test").then().statusCode(200).body("sent", is(true));
        assertThat(this.mailbox.getMailsSentTo("praxis@example.org")).hasSize(1);
        given().when().delete(MAIL).then().statusCode(200);
    }

    @Test
    void exportLeavesTheMailServerOut() throws IOException {
        this.save(this.settings("Geheim-123!")).then().statusCode(200);
        final byte[] zip = given().when().get("/api/admin/export").then().statusCode(200).extract().asByteArray();
        final String content = this.entry(zip, "content.json");
        assertThat(JsonMapper.builder().build().readTree(content).path("settings").has("mail")).isFalse();
        assertThat(content).doesNotContain("smtp.example.org");
    }

    private Map<String, Object> settings(final String password) {
        final Map<String, Object> settings = new HashMap<>(Map.of("host", "smtp.example.org", "port", 587, "security", "starttls",
                "username", "praxis@example.org", "from", "website@example.org"));
        settings.put("password", password);
        return settings;
    }

    private io.restassured.response.Response save(final Map<String, Object> settings) {
        return given().contentType(ContentType.JSON).body(settings).when().put(MAIL);
    }

    private JsonNode stored() throws Throwable {
        final SiteSetting setting = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(
                () -> Panache.getSession().flatMap(session -> session.find(SiteSetting.class, "mail"))));
        return setting.getValue();
    }

    private String entry(final byte[] zip, final String name) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.getName().endsWith(name)) {
                    return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        throw new IllegalStateException(name + " not in the export");
    }
}
