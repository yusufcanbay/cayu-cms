package de.cayu.cms.core.form;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.form.control.RateLimiter;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Answers to a webhook: signed JSON instead of a mail — and a mail with a note when the webhook does not take them.
 * The installation allows its own network here, so a receiver on this machine can listen.
 */
@QuarkusTest
@TestProfile(FormWebhookTest.OwnNetwork.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormWebhookTest {

    public static class OwnNetwork implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("cayu.webhook.allow-private", "true");
        }
    }

    private record Received(Map<String, String> headers, String body) {
    }

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int answer = 200;
    private HttpServer receiver;

    @BeforeEach
    void start() throws IOException {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
        this.receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.receiver.createContext("/hook", exchange -> {
            final String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            this.received.add(new Received(Map.of(
                    "delivery", String.valueOf(exchange.getRequestHeaders().getFirst("X-CaYu-Delivery")),
                    "timestamp", String.valueOf(exchange.getRequestHeaders().getFirst("X-CaYu-Timestamp")),
                    "signature", String.valueOf(exchange.getRequestHeaders().getFirst("X-CaYu-Signature")),
                    "type", String.valueOf(exchange.getRequestHeaders().getFirst("Content-Type"))), body));
            exchange.sendResponseHeaders(this.answer, -1);
            exchange.close();
        });
        this.receiver.start();
    }

    @AfterEach
    void stop() {
        this.receiver.stop(0);
    }

    @Test
    void answersGoToTheWebhookAsSignedJsonInsteadOfAMail() throws Exception {
        final String formId = this.createForm();
        given().when().get(this.delivery(formId)).then().statusCode(200).body("webhookUrl", nullValue()).body("allowsPrivate", is(true));
        final String secret = this.setWebhook(formId);

        this.post(formId).then().statusCode(303).header("Location", endsWith("/form/" + formId + "/sent/"));

        assertThat(this.mailbox.getTotalMessagesSent()).as("no mail when the webhook takes them").isZero();
        assertThat(this.received).hasSize(1);
        final Received sent = this.received.getFirst();
        assertThat(sent.headers().get("type")).startsWith("application/json");
        // the receiver checks: HMAC-SHA256 over "timestamp.body" with the shared key
        assertThat(sent.headers().get("signature")).isEqualTo("sha256=" + hmac(secret, sent.headers().get("timestamp") + "." + sent.body()));
        final JsonNode json = new ObjectMapper().readTree(sent.body());
        assertThat(json.path("version").asInt()).isEqualTo(1);
        assertThat(json.path("id").asText()).isEqualTo(sent.headers().get("delivery"));
        assertThat(json.path("form").path("name").asText()).isEqualTo("Kontakt");
        assertThat(json.path("language").asText()).isEqualTo("de");
        assertThat(json.path("sentAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
        assertThat(json.path("fields").get(0).path("label").asText()).isEqualTo("Ihr Name");
        assertThat(json.path("fields").get(0).path("value").asText()).isEqualTo("Anna Beispiel");
        assertThat(json.path("fields").get(1).path("text").asText()).isEqualTo("Termin");
    }

    @Test
    void webhookThatDoesNotTakeThemGetsThemMailedWithANote() {
        final String formId = this.createForm();
        this.setWebhook(formId);
        this.answer = 500;

        // the visitor sees "thank you" — nothing is lost
        this.post(formId).then().statusCode(303).header("Location", endsWith("/form/" + formId + "/sent/"));

        final List<Mail> mails = this.mailbox.getMailsSentTo("praxis@example.org");
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getText()).startsWith("Hinweis: Der Endpunkt http://127.0.0.1:")
                .contains("hat nicht geantwortet").contains("Ihr Name:\nAnna Beispiel");
    }

    @Test
    void testSendingShowsTheAnswerOfTheWebhookAndAKeyCanBeRenewed() {
        final String formId = this.createForm();
        final String secret = this.setWebhook(formId);
        given().when().post(this.delivery(formId) + "/test").then().statusCode(200).body("status", is(200));
        assertThat(this.received).hasSize(1);
        assertThat(this.received.getFirst().body()).contains("\"value\":\"Beispiel\"");

        this.answer = 503;
        given().when().post(this.delivery(formId) + "/test").then().statusCode(400)
                .body("code", is("form.webhookStatus")).body("details.status", is("503"));

        final String renewed = given().when().post(this.delivery(formId) + "/secret").then().statusCode(200).extract().path("secret");
        assertThat(renewed).isNotEqualTo(secret).hasSize(64);

        // back to mail: the webhook and its key are gone
        given().contentType(ContentType.JSON).body(Map.of()).when().put(this.delivery(formId)).then().statusCode(200)
                .body("webhookUrl", nullValue()).body("secret", nullValue());
    }

    private String setWebhook(final String formId) {
        final String url = "http://127.0.0.1:" + this.receiver.getAddress().getPort() + "/hook";
        return given().contentType(ContentType.JSON).body(Map.of("webhookUrl", url)).when().put(this.delivery(formId))
                .then().statusCode(200).body("webhookUrl", is(url)).body("secret", matchesPattern("[0-9a-f]{64}"))
                .extract().path("secret");
    }

    private String delivery(final String formId) {
        return "/api/admin/forms/" + formId + "/delivery";
    }

    private io.restassured.response.Response post(final String formId) {
        final RequestSpecification request = given().redirects().follow(false).header("Origin", "http://localhost:8080");
        Map.of("view", "de", "name", "Anna Beispiel", "email", "anna@example.org", "subject", "termin", "consent", "on", "website", "")
                .forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }

    private String createForm() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name"), "required", true),
                Map.of("id", "subject", "type", "select", "label", Map.of("de", "Anliegen"), "options", List.of(
                        Map.of("value", "termin", "label", Map.of("de", "Termin")))),
                Map.of("id", "email", "type", "email", "label", Map.of("de", "E-Mail"), "required", true)));
        return given().contentType(ContentType.JSON)
                .body(Map.of("name", "Kontakt", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private static String hmac(final String secret, final String content) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }
}
