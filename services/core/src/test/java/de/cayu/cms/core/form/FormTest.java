package de.cayu.cms.core.form;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;

/**
 * Forms: definition, rendering on the website, and every check of a submission (concept §10) — each one tries to get
 * around it on purpose.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormTest {

    private static final String ORIGIN = "http://localhost:8080";
    private static final String RECIPIENT = "praxis@example.org";

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @Test
    void formIsRenderedAccessiblyOnThePage() throws IOException {
        final String formId = this.createForm();
        final String privacy = this.publishedPage("datenschutz-form", "Datenschutz", List.of());
        given().contentType(ContentType.JSON).body(this.formBody(privacy)).when().put("/api/admin/forms/" + formId).then().statusCode(200);
        this.publishedPage("kontakt-form", "Kontakt", List.of(
                Map.of("type", "form", "id", "f1", "data", Map.of("heading", Map.of("de", "Schreiben Sie uns"), "form", formId))));

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/kontakt-form/index.html"));
        assertThat(html).contains("<form class=\"cayu-form\" method=\"post\" action=\"/api/form/" + formId + "\">");
        assertThat(html).contains("<input type=\"hidden\" name=\"view\" value=\"de\">");
        // required: a red star, hidden from screen readers (the field says it is required), and one sentence that explains it
        assertThat(html).containsPattern("<label for=\"f[0-9a-f]{8}-name\">Ihr Name <span class=\"cayu-form__star\" aria-hidden=\"true\">\\*</span></label>");
        assertThat(html).contains("<p class=\"cayu-form__legend\">Felder mit <span class=\"cayu-form__star\">*</span> müssen ausgefüllt werden.</p>");
        assertThat(html).containsPattern("name=\"email\" type=\"email\"[^>]* autocomplete=\"email\" required>");
        assertThat(html).contains("<option value=\"termin\">Termin</option>");
        // the consent: a required checkbox with the usual sentence and the link to the privacy page
        assertThat(html).containsPattern("name=\"consent\" type=\"checkbox\" value=\"on\" required>");
        assertThat(html).contains("<a href=\"/datenschutz-form/\">Datenschutzerklärung</a>");
        assertThat(html).contains("name=\"website\" type=\"text\" tabindex=\"-1\" autocomplete=\"off\"");
        // in easy language the word instead of the star: it needs no explaining
        final Map<String, Object> easy = new HashMap<>(Map.of("title", "Schreiben Sie uns leicht"));
        final String easyPage = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations",
                        Map.of("de", Map.of("slug", "kontakt-leicht", "title", "Kontakt"), "de-x-easy", easy),
                        "content", Map.of("blocks", List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + easyPage + "/publish").then().statusCode(200);
        final String easyHtml = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/leichte-sprache/kontakt-leicht/index.html"));
        assertThat(easyHtml).contains("<span class=\"cayu-form__required\">(Pflichtfeld)</span>").doesNotContain("cayu-form__star");
        // result pages exist and are not indexed
        final String sent = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/form/" + formId + "/sent/index.html"));
        assertThat(sent).contains("Wir melden uns bald.").contains("<meta name=\"robots\" content=\"noindex\">");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/en/form/" + formId + "/failed/index.html")).exists();
    }

    @Test
    void validSubmissionIsMailedToTheRecipient() {
        final String formId = this.createForm();

        this.post(formId, this.valid()).then().statusCode(303).header("Location", endsWith("/form/" + formId + "/sent/"));

        final List<Mail> mails = this.mailbox.getMailsSentTo(RECIPIENT);
        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).getSubject()).isEqualTo("Neue Nachricht über das Formular „Kontakt“");
        assertThat(mails.get(0).getReplyTo()).isEqualTo("anna@example.org");
        assertThat(mails.get(0).getText()).contains("Ihr Name:\nAnna Beispiel").contains("Anliegen:\nTermin").contains("Rückruf:\nja")
                .as("further lines of an answer indented, so they cannot pass for a field")
                .contains("Nachricht:\nIch hätte gern einen Termin.\n  Am liebsten vormittags.")
                .as("the consent is no answer").doesNotContain("\n\n:\n");
    }

    @Test
    void webhookIntoTheOwnNetworkIsRefusedUnlessTheInstallationAllowsIt() {
        final String formId = this.createForm();
        final String delivery = "/api/admin/forms/" + formId + "/delivery";
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", "http://127.0.0.1:8080/hook")).when().put(delivery)
                .then().statusCode(400).body("code", is("form.webhookHttps"));
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", "https://169.254.169.254/latest/")).when().put(delivery)
                .then().statusCode(400).body("code", is("form.webhookPrivate"));
        given().when().get(delivery).then().statusCode(200).body("allowsPrivate", is(false));
    }

    /** Two admins with the same form open: the second save must not silently take back what the first one changed. */
    @Test
    void aFormChangedMeanwhileIsNotOverwritten() {
        final String form = "/api/admin/forms/" + this.createForm();
        final Map<String, Object> first = given().when().get(form).then().statusCode(200).extract().jsonPath().getMap("");
        final Map<String, Object> second = new HashMap<>(first);

        first.put("name", "Von der ersten Person");
        final Map<String, Object> saved = given().contentType(ContentType.JSON).body(first).when().put(form).then().statusCode(200).extract().jsonPath().getMap("");
        second.put("name", "Von der zweiten Person");
        given().contentType(ContentType.JSON).body(second).when().put(form).then().statusCode(409).body("code", is("versionConflict"));
        given().when().get(form).then().body("name", is("Von der ersten Person"));

        // who saved goes on with the version of the answer
        saved.put("name", "Noch einmal die erste");
        given().contentType(ContentType.JSON).body(saved).when().put(form).then().statusCode(200);
        // a tab still open from before this check sends none: what was typed there is kept
        given().contentType(ContentType.JSON).body(this.formBody(null)).when().put(form).then().statusCode(200).body("name", is("Kontakt"));
    }

    @Test
    void englishSubmissionGoesBackToTheEnglishPage() {
        final String formId = this.createForm();
        final Map<String, String> fields = this.valid();
        fields.put("view", "en");
        this.post(formId, fields).then().statusCode(303).header("Location", endsWith("/en/form/" + formId + "/sent/"));
    }

    @Test
    void honeypotLooksLikeSuccessButSendsNothing() {
        final String formId = this.createForm();
        final Map<String, String> fields = this.valid();
        fields.put("website", "https://spam.example");

        this.post(formId, fields).then().statusCode(303).header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void manyLinksLookLikeSuccessButSendNothingAndAreCounted() {
        final String formId = this.createForm();
        final int before = this.blocked(formId);
        // two addresses are a question ("is it www.a.de or www.b.de?"), three are spam
        this.post(formId, this.with("message", "Ist es www.a.de oder https://b.de?")).then().statusCode(303)
                .header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isEqualTo(1);
        this.mailbox.clear();
        this.post(formId, this.with("message", "Billig! https://a.example http://b.example www.c.example")).then().statusCode(303)
                .header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();
        // the admin sees it was held off — only the number, nothing of the sender
        assertThat(this.blocked(formId)).isEqualTo(before + 1);
    }

    private int blocked(final String formId) {
        final Integer count = given().when().get("/api/admin/forms/blocked").then().statusCode(200).extract().path("'" + formId + "'");
        return count == null ? 0 : count;
    }

    @Test
    void everyManipulationIsRefused() {
        final String formId = this.createForm();
        final Map<String, Map<String, String>> attempts = new HashMap<>();
        attempts.put("unknown field", this.with("isAdmin", "true"));
        attempts.put("missing consent", this.without("consent"));
        attempts.put("missing required", this.without("name"));
        attempts.put("bad email", this.with("email", "keine-mail"));
        attempts.put("header injection", this.with("email", "anna@example.org\nBcc: alle@example.org"));
        attempts.put("line break in text", this.with("name", "Anna\nBeispiel"));
        attempts.put("too long", this.with("name", "x".repeat(101)));
        attempts.put("foreign option", this.with("subject", "werbung"));
        attempts.put("bad checkbox", this.with("callback", "yes"));
        attempts.put("control character", this.with("message", "Hallo\u0007"));
        for (final Map.Entry<String, Map<String, String>> attempt : attempts.entrySet()) {
            this.post(formId, attempt.getValue())
                    .then().statusCode(303).header("Location", endsWith("/failed/"));
        }
        assertThat(this.mailbox.getTotalMessagesSent()).as("no mail for any attempt").isZero();
    }

    @Test
    void numbersAndDatesAreCheckedAndUnknownFormsSendNothing() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "people", "type", "number", "label", Map.of("de", "Personen"), "required", true),
                Map.of("id", "day", "type", "date", "label", Map.of("de", "Tag"), "required", true)));
        final String formId = given().contentType(ContentType.JSON)
                .body(Map.of("name", "Anmeldung", "recipientEmail", RECIPIENT, "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        final Map<String, String> valid = Map.of("view", "de", "people", "2", "day", "2026-11-14", "website", "");

        for (final Map.Entry<String, String> wrong : List.of(Map.entry("people", "zwei"), Map.entry("people", "1e9"),
                Map.entry("day", "14.11.2026"), Map.entry("day", "2026-02-30"))) {
            final Map<String, String> answers = new HashMap<>(valid);
            answers.put(wrong.getKey(), wrong.getValue());
            this.post(formId, answers).then().statusCode(303).header("Location", endsWith("/failed/"));
        }
        // the same field twice: one answer per field
        given().redirects().follow(false).header("Origin", ORIGIN).formParams(valid).formParam("people", "3")
                .when().post("/api/form/" + formId).then().statusCode(303).header("Location", endsWith("/failed/"));
        // a form that is gone (deleted, never there)
        this.post(UUID.randomUUID().toString(), valid).then().statusCode(303).header("Location", endsWith("/failed/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();

        // a decimal number with a comma is fine; a target that is no id means the form's own recipient
        this.rateLimiter.reset();
        final Map<String, String> answers = new HashMap<>(valid);
        answers.put("people", "2,5");
        answers.put("target", "kein-ziel");
        this.post(formId, answers).then().statusCode(303).header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT)).hasSize(1);
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT).getFirst().getText()).contains("Personen:\n2,5").contains("Tag:\n");
    }

    @Test
    void postsFromOtherWebsitesAreRefused() {
        final String formId = this.createForm();
        given().redirects().follow(false).header("Origin", "https://evil.example").formParams(this.valid())
                .when().post("/api/form/" + formId)
                .then().statusCode(303).header("Location", endsWith("/failed/"));
        given().redirects().follow(false).formParams(this.valid())
                .when().post("/api/form/" + formId)
                .then().statusCode(303).header("Location", endsWith("/failed/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void rateLimitStopsFloods() {
        final String formId = this.createForm();
        for (int attempt = 0; attempt < 5; attempt++) {
            this.post(formId, this.valid()).then().header("Location", endsWith("/sent/"));
        }
        this.post(formId, this.valid()).then().header("Location", endsWith("/failed/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isEqualTo(5);
    }

    @Test
    void invalidDefinitionsAreRefused() {
        // every name the form block sends itself (honeypot, view, target) — a field of that id would clash with it
        for (final String id : FormDefinition.RESERVED) {
            final Map<String, Object> reserved = new HashMap<>(Map.of("name", "X", "recipientEmail", RECIPIENT,
                    "definition", Map.of("fields", List.of(Map.of("id", id, "type", "text", "label", Map.of("de", "Feld"))))));
            given().contentType(ContentType.JSON).body(reserved).when().post("/api/admin/forms")
                    .then().statusCode(400).body("code", is("form.invalid")).body("details.field", is("fieldId"));
        }
        // a field of this name would hide form.elements from the script of the website: conditions and steps would stop working
        given().contentType(ContentType.JSON).body(Map.of("name", "X", "recipientEmail", RECIPIENT,
                        "definition", Map.of("fields", List.of(Map.of("id", "elements", "type", "text", "label", Map.of("de", "Feld"))))))
                .when().post("/api/admin/forms").then().statusCode(400).body("details.field", is("fieldId"));
        given().contentType(ContentType.JSON).body(Map.of("name", "Betreff\nBcc: x", "recipientEmail", RECIPIENT,
                        "definition", Map.of("fields", List.of(Map.of("id", "a", "type", "text", "label", Map.of("de", "A"))))))
                .when().post("/api/admin/forms").then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("name", "X", "recipientEmail", RECIPIENT,
                        "definition", Map.of("fields", List.of(Map.of("id", "a", "type", "script", "label", Map.of("de", "A"))))))
                .when().post("/api/admin/forms").then().statusCode(400).body("details.field", is("fieldType"));
    }

    @Test
    void aFormWithoutRecipientIsSavedButKeepsItsPageOffTheWebsite() {
        // the answers may go to an endpoint only, or the address comes later: saving does not wait for it
        final Map<String, Object> body = new HashMap<>(this.formBody(null));
        body.put("recipientEmail", "");
        final String formId = given().contentType(ContentType.JSON).body(body).when().post("/api/admin/forms")
                .then().statusCode(201).body("recipientEmail", is((Object) null)).extract().path("id");
        // but a page with it would send the answers nowhere: it stays off the website, the form named
        final Map<String, Object> translation = new HashMap<>(Map.of("slug", "ohne-ziel", "title", "Ohne Ziel"));
        final String pageId = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", translation),
                        "content", Map.of("blocks", List.of(Map.of("id", "f1", "type", "form", "data", Map.of("form", formId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + pageId + "/publish")
                .then().statusCode(400).body("code", is("page.formWithoutTarget")).body("details.form", is("Kontakt"));
        // sent all the same (e.g. from a page online before): nowhere to mail to — the visitor hears it did not work, nothing is mailed
        this.post(formId, this.valid()).then().statusCode(303).header("Location", endsWith("/form/" + formId + "/failed/"));
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();
        // a webhook is somewhere to send them, too: now the page may go online
        given().contentType(ContentType.JSON).body(Map.of("webhookUrl", "https://93.184.215.14/hook")).when().put("/api/admin/forms/" + formId + "/delivery")
                .then().statusCode(200);
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsMayListButNotChangeForms() {
        given().when().get("/api/admin/forms").then().statusCode(200);
        given().contentType(ContentType.JSON).body(this.formBody(null)).when().post("/api/admin/forms").then().statusCode(403);
    }

    private io.restassured.response.Response post(final String formId, final Map<String, String> fields) {
        final RequestSpecification request = given().redirects().follow(false).header("Origin", ORIGIN);
        fields.forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }

    private Map<String, String> valid() {
        final Map<String, String> fields = new HashMap<>();
        fields.put("view", "de");
        fields.put("name", "Anna Beispiel");
        fields.put("email", "anna@example.org");
        fields.put("subject", "termin");
        fields.put("message", "Ich hätte gern einen Termin.\nAm liebsten vormittags.");
        fields.put("callback", "on");
        fields.put("consent", "on");
        fields.put("website", "");
        return fields;
    }

    private Map<String, String> with(final String name, final String value) {
        final Map<String, String> fields = this.valid();
        fields.put(name, value);
        return fields;
    }

    private Map<String, String> without(final String name) {
        final Map<String, String> fields = this.valid();
        fields.remove(name);
        return fields;
    }

    private String createForm() {
        return given().contentType(ContentType.JSON).body(this.formBody(null))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private Map<String, Object> formBody(final String privacyPageId) {
        final Map<String, Object> definition = new HashMap<>();
        definition.put("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name", "en", "Your name"), "required", true,
                        "maxLength", 100, "autocomplete", "name"),
                Map.of("id", "email", "type", "email", "label", Map.of("de", "E-Mail"), "required", true, "autocomplete", "email"),
                Map.of("id", "subject", "type", "select", "label", Map.of("de", "Anliegen"), "options", List.of(
                        Map.of("value", "termin", "label", Map.of("de", "Termin")),
                        Map.of("value", "frage", "label", Map.of("de", "Frage")))),
                Map.of("id", "message", "type", "textarea", "label", Map.of("de", "Nachricht")),
                Map.of("id", "callback", "type", "checkbox", "label", Map.of("de", "Rückruf")),
                Map.of("id", "consent", "type", "consent")));
        definition.put("successMessage", Map.of("de", "Danke für Ihre Nachricht! Wir melden uns bald."));
        if (privacyPageId != null) {
            definition.put("consentPageId", privacyPageId);
        }
        return Map.of("name", "Kontakt", "recipientEmail", RECIPIENT, "definition", definition);
    }

    private String publishedPage(final String slug, final String title, final List<?> blocks) {
        final Map<String, Object> translation = new HashMap<>(Map.of("slug", slug, "title", title));
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        return id;
    }
}
