package de.cayu.cms.core.form;

import tools.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.form.control.RateLimiter;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;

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

    /** An answer far longer than core reads of it (64 KB). */
    private static final int LONG_ANSWER_BYTES = 1024 * 1024;

    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int answer = 200;
    private volatile String required;
    /** Bytes the receiver answers with besides the status; 0: none. */
    private volatile int answerBytes;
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
                    "type", String.valueOf(exchange.getRequestHeaders().getFirst("Content-Type")),
                    "authorization", String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")),
                    "apiKey", String.valueOf(exchange.getRequestHeaders().getFirst("X-API-Key"))), body));
            // like many endpoints: nothing without the right sign-in
            final boolean signedIn = this.required == null
                    || this.required.equals(exchange.getRequestHeaders().getFirst("Authorization"));
            if (this.answerBytes > 0) {
                exchange.sendResponseHeaders(signedIn ? this.answer : 401, this.answerBytes);
                exchange.getResponseBody().write(new byte[this.answerBytes]);
            } else {
                exchange.sendResponseHeaders(signedIn ? this.answer : 401, -1);
            }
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
        final JsonNode json = JsonMapper.builder().build().readTree(sent.body());
        assertThat(json.path("version").asInt()).isEqualTo(1);
        assertThat(json.path("id").asString()).isEqualTo(sent.headers().get("delivery"));
        assertThat(json.path("form").path("name").asString()).isEqualTo("Kontakt");
        assertThat(json.path("language").asString()).isEqualTo("de");
        assertThat(json.path("sentAt").asString()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
        assertThat(json.path("fields").get(0).path("label").asString()).isEqualTo("Ihr Name");
        assertThat(json.path("fields").get(0).path("value").asString()).isEqualTo("Anna Beispiel");
        assertThat(json.path("fields").get(1).path("text").asString()).isEqualTo("Termin");
        // the consent is always given (else nothing is sent): not one of the answers
        assertThat(json.path("fields").findValuesAsString("id")).containsExactly("name", "subject", "email");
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
        assertThat(mails.getFirst().getText()).startsWith("Hinweis: Der Endpunkt http://127.0.0.1:").doesNotContain("/hook")
                .contains("hat die Anfrage nicht angenommen").contains("Ihr Name:\nAnna Beispiel");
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

    @Test
    void testSendingSpeaksTheLanguageOfTheWebsite() {
        final String formId = this.createForm();
        this.setWebhook(formId);
        TestSettings.put("site", "{\"name\": \"Practice\", \"defaultLanguage\": \"en\", \"languages\": [\"en\"], \"easyLanguages\": []}");
        try {
            given().when().post(this.delivery(formId) + "/test").then().statusCode(200);
            assertThat(this.received.getFirst().body()).contains("\"value\":\"Example\"").doesNotContain("Beispiel");
        } finally {
            TestSettings.siteWithLanguages();
        }
    }

    @Test
    void targetGetsAWebhookLaterIsTestedAndGetsANewKey() throws Exception {
        final String formId = this.createFormWithEveryType();
        final String targets = "/api/admin/forms/" + formId + "/targets";
        final String targetId = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Nord", "recipientEmail", "nord@example.org"))
                .when().post(targets).then().statusCode(201).body("secret", nullValue()).extract().path("id");
        final String target = targets + "/" + targetId;
        // only mail so far: nothing to test, no key to renew
        given().when().post(target + "/test").then().statusCode(400).body("code", is("form.webhookMissing"));
        given().when().post(target + "/secret").then().statusCode(400).body("code", is("form.webhookMissing"));
        // an address the installation does not send to is refused when it is saved
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Nord", "recipientEmail", "nord@example.org",
                "webhookUrl", "ftp://127.0.0.1/hook")).when().put(target).then().statusCode(400);

        final String url = "http://127.0.0.1:" + this.receiver.getAddress().getPort() + "/hook";
        final String secret = given().contentType(ContentType.JSON)
                .body(Map.of("name", "Praxis Nord (Praxisflow)", "recipientEmail", "nord@example.org", "webhookUrl", url))
                .when().put(target).then().statusCode(200).body("name", is("Praxis Nord (Praxisflow)")).body("webhookUrl", is(url))
                .body("secret", matchesPattern("[0-9a-f]{64}")).extract().path("secret");

        // the test sends an example answer for every field, each as that kind of field is answered
        given().when().post(target + "/test").then().statusCode(200).body("status", is(200));
        final JsonNode example = JsonMapper.builder().build().readTree(this.received.getFirst().body()).path("fields");
        assertThat(example.findValuesAsString("value")).contains("+49 30 1234567", "42", "on");
        assertThat(example.findValuesAsString("id")).doesNotContain("consent");
        assertThat(example.findValuesAsString("value")).anyMatch(value -> value.matches("\\d{4}-\\d{2}-\\d{2}"));
        assertThat(this.received.getFirst().headers().get("signature")).startsWith("sha256=");

        this.answer = 500;
        given().when().post(target + "/test").then().statusCode(400).body("code", is("form.webhookStatus")).body("details.status", is("500"));

        final String renewed = given().when().post(target + "/secret").then().statusCode(200).extract().path("secret");
        assertThat(renewed).isNotEqualTo(secret).hasSize(64);
    }

    @Test
    void webhookWhereNobodyListensIsReportedAsUnreachable() throws IOException {
        final String formId = this.createForm();
        // a port that was free a moment ago: nothing answers there
        final int port;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", "http://127.0.0.1:" + port + "/hook"))
                .when().put(this.delivery(formId)).then().statusCode(200);
        given().when().post(this.delivery(formId) + "/test").then().statusCode(400).body("code", is("form.webhookUnreachable"));
    }

    private String createFormWithEveryType() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name"), "required", true),
                Map.of("id", "phone", "type", "phone", "label", Map.of("de", "Telefon")),
                Map.of("id", "people", "type", "number", "label", Map.of("de", "Personen")),
                Map.of("id", "day", "type", "date", "label", Map.of("de", "Tag")),
                Map.of("id", "newsletter", "type", "checkbox", "label", Map.of("de", "Newsletter")),
                Map.of("id", "consent", "type", "consent")));
        return given().contentType(ContentType.JSON)
                .body(Map.of("name", "Anmeldung", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private String setWebhook(final String formId) {
        final String url = "http://127.0.0.1:" + this.receiver.getAddress().getPort() + "/hook";
        return given().contentType(ContentType.JSON).body(Map.of("webhookUrl", url)).when().put(this.delivery(formId))
                .then().statusCode(200).body("webhookUrl", is(url)).body("secret", matchesPattern("[0-9a-f]{64}"))
                .extract().path("secret");
    }

    /** The delivery is saved on its own beside the form: no change of the form, neither for who saved it nor to hide what somebody else saved. */
    @Test
    void whereTheAnswersGoIsNoChangeOfTheForm() {
        final String formId = this.createForm();
        final String form = "/api/admin/forms/" + formId;
        final Map<String, Object> opened = given().when().get(form).then().statusCode(200).extract().jsonPath().getMap("");
        this.setWebhook(formId);
        given().when().post(this.delivery(formId) + "/secret").then().statusCode(200);
        given().contentType(ContentType.JSON).body(Map.of()).when().put(this.delivery(formId)).then().statusCode(200);

        final Map<String, Object> changed = new HashMap<>(opened);
        changed.put("name", "Neuer Name");
        given().contentType(ContentType.JSON).body(changed).when().put(form).then().statusCode(200);
        this.setWebhook(formId);
        given().contentType(ContentType.JSON).body(opened).when().put(form).then().statusCode(409).body("code", is("versionConflict"));
    }

    @Test
    void onlyALanguageOfTheWebsiteGoesIntoTheSignedJson() throws Exception {
        final String formId = this.createForm();
        this.setWebhook(formId);
        this.post(formId, "<b>erfunden</b>").then().statusCode(303);
        assertThat(this.received).hasSize(1);
        assertThat(JsonMapper.builder().build().readTree(this.received.getFirst().body()).path("language").asString()).isEqualTo("de");
    }

    @Test
    void aLongAnswerOfTheReceiverIsCutOffAndStillCounts() {
        final String formId = this.createForm();
        this.setWebhook(formId);
        this.answerBytes = LONG_ANSWER_BYTES;
        this.post(formId).then().statusCode(303).header("Location", endsWith("/form/" + formId + "/sent/"));
        assertThat(this.received).hasSize(1);
        assertThat(this.mailbox.getTotalMessagesSent()).as("delivered: no mail instead").isZero();
    }

    private String delivery(final String formId) {
        return "/api/admin/forms/" + formId + "/delivery";
    }

    private io.restassured.response.Response post(final String formId) {
        return this.post(formId, "de");
    }

    private io.restassured.response.Response post(final String formId, final String view) {
        final RequestSpecification request = given().redirects().follow(false).header("Origin", "http://localhost:8080");
        Map.of("view", view, "name", "Anna Beispiel", "email", "anna@example.org", "subject", "termin", "consent", "on", "website", "")
                .forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }

    private String createForm() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name"), "required", true),
                Map.of("id", "subject", "type", "select", "label", Map.of("de", "Anliegen"), "options", List.of(
                        Map.of("value", "termin", "label", Map.of("de", "Termin")))),
                Map.of("id", "email", "type", "email", "label", Map.of("de", "E-Mail"), "required", true),
                Map.of("id", "consent", "type", "consent")));
        return given().contentType(ContentType.JSON)
                .body(Map.of("name", "Kontakt", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private static String hmac(final String secret, final String content) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void endpointThatWantsASignInGetsTokenKeyOrUserAndPasswordButTheAdminNeverSeesThemAgain() {
        final String formId = this.createForm();
        final String url = "http://127.0.0.1:" + this.receiver.getAddress().getPort() + "/hook";
        this.required = "Bearer geheim-123";

        // without a sign-in the endpoint refuses — the test says what to look at
        this.setWebhook(formId);
        given().when().post(this.delivery(formId) + "/test").then().statusCode(400)
                .body("code", is("form.webhookAuth")).body("details.status", is("401"));

        final String saved = given().contentType(ContentType.JSON)
                .body(Map.of("webhookUrl", url, "auth", Map.of("kind", "token", "secret", "geheim-123")))
                .when().put(this.delivery(formId)).then().statusCode(200)
                .body("auth.kind", is("token")).body("auth.secretSet", is(true)).body("auth.secret", nullValue())
                .extract().asString();
        assertThat(saved).doesNotContain("geheim-123");
        this.post(formId).then().statusCode(303);
        assertThat(this.received.getLast().headers().get("authorization")).isEqualTo("Bearer geheim-123");
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();

        // saved again without typing it: it stays — but never for another server
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", url, "auth", Map.of("kind", "token")))
                .when().put(this.delivery(formId)).then().statusCode(200);
        given().when().post(this.delivery(formId) + "/test").then().statusCode(200);
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", url.replace("127.0.0.1", "localhost"), "auth", Map.of("kind", "token")))
                .when().put(this.delivery(formId)).then().statusCode(400).body("code", is("form.authSecretMissing"));

        // an API key in a header of the endpoint's choice
        this.required = null;
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", url, "auth", Map.of("kind", "header", "headerName", "X-API-Key")))
                .when().put(this.delivery(formId)).then().statusCode(400).body("code", is("form.authSecretMissing"));
        given().contentType(ContentType.JSON)
                .body(Map.of("webhookUrl", url, "auth", Map.of("kind", "header", "headerName", "X-API-Key", "secret", "schluessel-1")))
                .when().put(this.delivery(formId)).then().statusCode(200).body("auth.headerName", is("X-API-Key"));
        given().when().post(this.delivery(formId) + "/test").then().statusCode(200);
        assertThat(this.received.getLast().headers().get("apiKey")).isEqualTo("schluessel-1");

        // user and password
        given().contentType(ContentType.JSON)
                .body(Map.of("webhookUrl", url, "auth", Map.of("kind", "basic", "username", "cayu", "secret", "passwort")))
                .when().put(this.delivery(formId)).then().statusCode(200).body("auth.username", is("cayu"));
        given().when().post(this.delivery(formId) + "/test").then().statusCode(200);
        final String basic = java.util.Base64.getEncoder().encodeToString("cayu:passwort".getBytes(StandardCharsets.UTF_8));
        assertThat(this.received.getLast().headers().get("authorization")).isEqualTo("Basic " + basic);

        // nothing that could become a header of its own, nothing CaYu sets itself
        given().contentType(ContentType.JSON)
                .body(Map.of("webhookUrl", url, "auth", Map.of("kind", "header", "headerName", "Host", "secret", "x")))
                .when().put(this.delivery(formId)).then().statusCode(400).body("code", is("form.authHeaderInvalid"));
        given().contentType(ContentType.JSON)
                .body(Map.of("webhookUrl", url, "auth", Map.of("kind", "token", "secret", "a\r\nX-Evil: 1")))
                .when().put(this.delivery(formId)).then().statusCode(400).body("code", is("form.authInvalid"));

        // a further target of the form signs in the same way
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "Praxisflow", "recipientEmail", "nord@example.org", "webhookUrl", url,
                        "auth", Map.of("kind", "token", "secret", "ziel-token")))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201).body("auth.kind", is("token"))
                .body("auth.secret", nullValue());
        final String targetId = given().when().get("/api/admin/forms/" + formId + "/targets").then().extract().path("[0].id");
        given().when().post("/api/admin/forms/" + formId + "/targets/" + targetId + "/test").then().statusCode(200);
        assertThat(this.received.getLast().headers().get("authorization")).isEqualTo("Bearer ziel-token");
    }
}
