package de.cayu.cms.core.form;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * Forms with steps, notes and conditions: the definition is checked, and a field hidden by its condition is neither
 * required nor mailed — whatever the browser sends.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormStepsTest {

    private static final String ORIGIN = "http://localhost:8080";
    private static final String RECIPIENT = "schritte@example.org";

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
    void olderShapeBecomesOneStep() {
        given().contentType(ContentType.JSON).body(this.body(Map.of("fields", List.of(this.text("name", "Name", true)))))
                .when().post("/api/admin/forms").then().statusCode(201)
                .body("definition.steps", hasSize(1))
                .body("definition.steps[0].id", is("s1"))
                .body("definition.steps[0].fields[0].id", is("name"))
                .body("definition.fields", nullValue());
    }

    @Test
    void consentIsAlwaysRequiredAndItsLabelMayStayEmpty() {
        given().contentType(ContentType.JSON).body(this.body(this.oneStep(List.of(this.text("a", "A", false),
                        Map.of("id", "consent", "type", "consent", "required", false)))))
                .when().post("/api/admin/forms").then().statusCode(201)
                .body("definition.steps[0].fields[1].required", is(true))
                .body("definition.steps[0].fields[1].label", nullValue());
    }

    @Test
    void stepsNotesAndConditionsAreChecked() {
        given().contentType(ContentType.JSON).body(this.body(this.appointment())).when().post("/api/admin/forms")
                .then().statusCode(201)
                .body("definition.steps.title.de", contains("Ihr Anliegen", "Rückruf"))
                .body("definition.steps[0].fields[1].type", is("note"))
                .body("definition.steps[0].fields[2].condition.type", is("equals"));

        final Map<String, Map<String, Object>> invalid = new HashMap<>();
        invalid.put("condition", this.oneStep(List.of(
                this.condition(this.text("a", "A", false), "b", "filled"), this.text("b", "B", false))));
        invalid.put("condition ", this.oneStep(List.of(this.text("a", "A", false),
                this.conditionValue(this.text("b", "B", false), "a", "equals", "x"))));
        invalid.put("condition  ", this.oneStep(List.of(this.text("a", "A", false),
                this.condition(this.text("b", "B", false), "a", "javascript"))));
        invalid.put("fieldId", Map.of("steps", List.of(
                Map.of("id", "s1", "fields", List.of(this.text("a", "A", false))),
                Map.of("id", "s2", "fields", List.of(this.text("a", "A again", false))))));
        invalid.put("fields", this.oneStep(List.of(Map.of("id", "info", "type", "note", "label", Map.of("de", "Nur Text")))));
        invalid.put("steps", Map.of("steps", List.of(Map.of("id", "s1", "fields", List.of(this.text("a", "A", false)))),
                "fields", List.of(this.text("b", "B", false))));
        invalid.forEach((field, definition) -> given().contentType(ContentType.JSON).body(this.body(definition))
                .when().post("/api/admin/forms").then().statusCode(400)
                .body("code", is("form.invalid")).body("details.field", is(field.strip())));
    }

    @Test
    void conditionalFieldsOnlyCountWhenShown() {
        final String formId = given().contentType(ContentType.JSON).body(this.body(this.appointment()))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");

        // a question: no appointment date needed — a date sent anyway (no JavaScript) is not mailed
        this.post(formId, Map.of("topic", "frage", "date", "2026-11-03", "message", "Wie lange dauert das?"))
                .then().statusCode(303).header("Location", endsWith("/sent/"));
        final Mail question = this.mailbox.getMailsSentTo(RECIPIENT).get(0);
        assertThat(question.getText()).contains("Anliegen:\nFrage").doesNotContain("Wunschtermin").doesNotContain("2026-11-03");

        // an appointment: the date is shown, so it is required
        this.post(formId, Map.of("topic", "termin")).then().statusCode(303).header("Location", endsWith("/failed/"));
        this.post(formId, Map.of("topic", "termin", "date", "2026-11-03")).then().statusCode(303).header("Location", endsWith("/sent/"));

        // call back (second step): the phone number becomes required
        this.post(formId, Map.of("topic", "frage", "callback", "on")).then().statusCode(303).header("Location", endsWith("/failed/"));
        this.post(formId, Map.of("topic", "frage", "callback", "on", "phone", "+49 30 1234567"))
                .then().statusCode(303).header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT).get(2).getText()).contains("Telefon:\n+49 30 1234567");
    }

    @Test
    void fieldsShowForSeveralAnswersOrWhileAnotherFieldIsEmpty() {
        final String formId = given().contentType(ContentType.JSON).body(this.body(this.prescription()))
                .when().post("/api/admin/forms").then().statusCode(201)
                .body("definition.steps[0].fields[1].condition.values", contains("termin", "rezept"))
                .extract().path("id");

        // a question: no date asked — one sent anyway is not mailed
        this.post(formId, Map.of("topic", "frage", "phone", "+49 30 1234567", "date", "2026-11-03"))
                .then().statusCode(303).header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT).get(0).getText()).doesNotContain("2026-11-03");

        // one of the listed answers: the date is shown, so it is required
        this.post(formId, Map.of("topic", "rezept", "phone", "+49 30 1234567")).then().header("Location", endsWith("/failed/"));
        this.post(formId, Map.of("topic", "rezept", "phone", "+49 30 1234567", "date", "2026-11-03"))
                .then().header("Location", endsWith("/sent/"));

        // no phone number: then the e-mail address is needed
        this.post(formId, Map.of("topic", "frage")).then().header("Location", endsWith("/failed/"));
        this.post(formId, Map.of("topic", "frage", "email", "patientin@example.org")).then().header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT)).hasSize(3);
        assertThat(this.mailbox.getMailsSentTo(RECIPIENT).get(2).getText()).contains("patientin@example.org");
    }

    @Test
    void everyInvalidPartIsRefusedAndNamed() {
        final Map<String, Object> topic = this.select("topic", "termin", "frage");
        final List<Map.Entry<String, Map<String, Object>>> invalid = List.of(
                // conditions on several answers: only answers the choice has, only on a choice
                Map.entry("condition", this.oneStep(List.of(topic, this.conditionValues(this.text("b", "B", false), "topic")))),
                Map.entry("condition", this.oneStep(List.of(topic,
                        this.conditionValues(this.text("b", "B", false), "topic", "termin", "rezept")))),
                Map.entry("condition", this.oneStep(List.of(this.text("a", "A", false),
                        this.conditionValues(this.text("b", "B", false), "a", "termin")))),
                Map.entry("condition", this.oneStep(List.of(this.with(this.text("a", "A", false), "condition", "a == 1")))),
                // the shape
                Map.entry("definition", this.with(this.oneStep(List.of(this.text("a", "A", false))), "script", "alert(1)")),
                Map.entry("step", Map.of("steps", List.of("kein Schritt"))),
                Map.entry("stepId", Map.of("steps", List.of(Map.of("id", "Schritt 1", "fields", List.of(this.text("a", "A", false)))))),
                Map.entry("fields", this.oneStep(List.of())),
                Map.entry("fields", this.oneStep(this.textFields(31))),
                Map.entry("consentPageId", this.with(this.oneStep(List.of(this.text("a", "A", false))), "consentPageId", "keine-id")),
                // fields
                Map.entry("field", this.oneStep(List.of(Map.of("id", "a", "type", "text", "onclick", "alert(1)")))),
                Map.entry("fieldLabel", this.oneStep(List.of(this.with(this.text("a", "A", false), "label", Map.of())))),
                // the consent: only with its own id, never hidden, never what a condition looks at
                Map.entry("fieldId", this.oneStep(List.of(this.text("a", "A", false), Map.of("id", "zustimmung", "type", "consent")))),
                Map.entry("fieldId", this.oneStep(List.of(this.text("consent", "A", false)))),
                Map.entry("condition", this.oneStep(List.of(this.text("a", "A", false),
                        this.condition(Map.of("id", "consent", "type", "consent"), "a", "filled")))),
                Map.entry("condition", this.oneStep(List.of(Map.of("id", "consent", "type", "consent"),
                        this.condition(this.text("a", "A", false), "consent", "filled")))),
                Map.entry("link", this.oneStep(List.of(this.with(this.text("a", "A", false), "linkPageId", "x")))),
                Map.entry("link", this.oneStep(List.of(Map.of("id", "agb", "type", "checkbox", "label", Map.of("de", "AGB"),
                        "linkPageId", "keine-id")))),
                Map.entry("maxLength", this.oneStep(List.of(this.with(this.text("a", "A", false), "maxLength", 0)))),
                Map.entry("autocomplete", this.oneStep(List.of(this.with(this.text("a", "A", false), "autocomplete", "password")))),
                Map.entry("options", this.oneStep(List.of(this.with(topic, "options", List.of())))),
                Map.entry("optionValue", this.oneStep(List.of(this.select("topic", "Termin")))),
                Map.entry("optionValue", this.oneStep(List.of(this.select("topic", "termin", "termin")))),
                Map.entry("optionLabel", this.oneStep(List.of(this.with(topic, "options",
                        List.of(Map.of("value", "termin", "label", Map.of())))))),
                // texts: per switched-on view, plain text without control characters
                Map.entry("title", Map.of("steps", List.of(Map.of("id", "s1", "title", "Titel", "fields", List.of(this.text("a", "A", false)))))),
                Map.entry("label", this.oneStep(List.of(this.with(this.text("a", "A", false), "label", Map.of("xx", "A"))))),
                Map.entry("label", this.oneStep(List.of(this.with(this.text("a", "A", false), "label", Map.of("de", "A\u0007B"))))));
        invalid.forEach(entry -> given().contentType(ContentType.JSON).body(this.body(entry.getValue()))
                .when().post("/api/admin/forms").then().statusCode(400)
                .body("code", is("form.invalid")).body("details.field", is(entry.getKey())));
    }

    @Test
    void stepsAndConditionsReachTheWebsiteWithTheirScript() throws IOException {
        final String formId = given().contentType(ContentType.JSON).body(this.body(this.appointment()))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        final String plainId = given().contentType(ContentType.JSON)
                .body(this.body(Map.of("fields", List.of(this.text("name", "Name", true)))))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        this.publishedPage("termin-schritte", List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))));
        this.publishedPage("kontakt-einfach", List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", plainId))));

        final String html = this.read("termin-schritte/index.html");
        assertThat(html).contains("<script src=\"/assets/forms.js?v=")
                .contains("data-form data-next=\"Weiter\" data-back=\"Zurück\" data-progress=\"Schritt %step% von %count%\"")
                .contains("role=\"group\" aria-labelledby=").contains(">Ihr Anliegen</h3>").contains(">Rückruf</h3>")
                .contains("<div class=\"cayu-form__note\">Termine bitte mindestens einen Tag vorher.</div>")
                .contains("data-show-if=\"topic\" data-show-type=\"equals\" data-show-values=\"termin\"")
                // required only while shown — the script sets it, the server checks it
                .containsPattern("name=\"date\" type=\"date\" data-required>");
        assertThat(this.read("assets/forms.js")).contains("data-show-if");
        // a form without steps and conditions needs no script
        assertThat(this.read("kontakt-einfach/index.html")).doesNotContain("<script").contains(" required>");
    }

    @Test
    void noteIsFormattedTextAndACheckboxLinksAPage() throws IOException {
        this.publishedPage("teilnahmebedingungen", List.of());
        final String termsId = given().when().get("/api/admin/pages").then().extract().jsonPath()
                .getString("find { it.translations.de?.slug == 'teilnahmebedingungen' }.id");
        final Map<String, Object> terms = new HashMap<>(Map.of("id", "terms", "type", "checkbox", "required", true,
                "label", Map.of("de", "Ich akzeptiere die"), "linkPageId", termsId, "linkLabel", Map.of("de", "Teilnahmebedingungen")));
        final String formId = given().contentType(ContentType.JSON).body(this.body(this.oneStep(List.of(
                        Map.of("id", "info", "type", "note", "label",
                                Map.of("de", "<p>Bitte <strong>vorher</strong> lesen.</p><script>alert(1)</script><ul><li>Punkt</li></ul>")),
                        terms))))
                .when().post("/api/admin/forms").then().statusCode(201)
                // sanitized when saved: the script is gone, the formatting stays
                .body("definition.steps[0].fields[0].label.de", is("<p>Bitte <strong>vorher</strong> lesen.</p><ul><li>Punkt</li></ul>"))
                .extract().path("id");
        this.publishedPage("anmeldung-bedingungen", List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))));

        assertThat(this.read("anmeldung-bedingungen/index.html"))
                .contains("<div class=\"cayu-form__note\"><p>Bitte <strong>vorher</strong> lesen.</p><ul><li>Punkt</li></ul></div>")
                .contains("Ich akzeptiere die <a href=\"/teilnahmebedingungen/\">Teilnahmebedingungen</a>")
                .doesNotContain("alert(1)");

        // a link only on a checkbox
        final Map<String, Object> text = new HashMap<>(this.text("a", "A", false));
        text.put("linkPageId", termsId);
        given().contentType(ContentType.JSON).body(this.body(this.oneStep(List.of(text)))).when().post("/api/admin/forms")
                .then().statusCode(400).body("details.field", is("link"));
    }

    @Test
    void fieldsHaveAFormattedHintThatDescribesTheInput() throws IOException {
        final Map<String, Object> message = new HashMap<>(this.text("message", "Nachricht", false));
        message.put("type", "textarea");
        message.put("hint", Map.of("de", "<p>Bitte <strong>keine</strong> Gesundheitsdaten.</p><img src=x onerror=alert(1)>"));
        final Map<String, Object> callback = new HashMap<>(Map.of("id", "callback", "type", "checkbox",
                "label", Map.of("de", "Rückruf erwünscht"), "hint", Map.of("de", "<p>Werktags 8–12 Uhr</p>")));
        final String formId = given().contentType(ContentType.JSON).body(this.body(this.oneStep(List.of(message, callback))))
                .when().post("/api/admin/forms").then().statusCode(201)
                .body("definition.steps[0].fields[0].hint.de", is("<p>Bitte <strong>keine</strong> Gesundheitsdaten.</p>"))
                .extract().path("id");
        this.publishedPage("anmeldung-hilfetext", List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))));

        final String page = this.read("anmeldung-hilfetext/index.html");
        assertThat(page)
                .containsPattern("<div class=\"cayu-form__hint\" id=\"([^\"]+)-message-hint\"><p>Bitte <strong>keine</strong> Gesundheitsdaten.</p></div>")
                .containsPattern("<textarea id=\"[^\"]+-message\" name=\"message\" rows=\"6\" aria-describedby=\"[^\"]+-message-hint\"")
                .containsPattern("type=\"checkbox\" value=\"on\" aria-describedby=\"[^\"]+-callback-hint\"")
                .doesNotContain("onerror");

        // too long
        message.put("hint", Map.of("de", "<p>" + "x".repeat(1100) + "</p>"));
        given().contentType(ContentType.JSON).body(this.body(this.oneStep(List.of(message)))).when().post("/api/admin/forms")
                .then().statusCode(400).body("details.field", is("hint"));
    }

    private void publishedPage(final String slug, final List<?> blocks) {
        final Map<String, Object> translation = new HashMap<>(Map.of("slug", slug, "title", "Formular"));
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + file));
    }

    /** Step 1: topic, a note, the date only for appointments; step 2: call back, phone only if wanted, message. */
    private Map<String, Object> appointment() {
        final Map<String, Object> topic = new HashMap<>(this.text("topic", "Anliegen", true));
        topic.put("type", "select");
        topic.remove("maxLength");
        topic.put("options", List.of(Map.of("value", "termin", "label", Map.of("de", "Termin")),
                Map.of("value", "frage", "label", Map.of("de", "Frage"))));
        final Map<String, Object> date = new HashMap<>(Map.of("id", "date", "type", "date", "label", Map.of("de", "Wunschtermin"),
                "required", true));
        final Map<String, Object> callback = Map.of("id", "callback", "type", "checkbox", "label", Map.of("de", "Rückruf erwünscht"));
        final Map<String, Object> phone = new HashMap<>(Map.of("id", "phone", "type", "phone", "label", Map.of("de", "Telefon"),
                "required", true));
        return Map.of("steps", List.of(
                Map.of("id", "anliegen", "title", Map.of("de", "Ihr Anliegen"), "fields", List.of(topic,
                        Map.of("id", "hinweis", "type", "note", "label", Map.of("de", "Termine bitte mindestens einen Tag vorher.")),
                        this.conditionValue(date, "topic", "equals", "termin"))),
                Map.of("id", "rueckruf", "title", Map.of("de", "Rückruf"), "fields", List.of(callback,
                        this.condition(phone, "callback", "filled"), this.text("message", "Nachricht", false)))));
    }

    /** The date only for an appointment or a prescription; the e-mail address only if no phone number is given. */
    private Map<String, Object> prescription() {
        final Map<String, Object> date = Map.of("id", "date", "type", "date", "label", Map.of("de", "Wunschtermin"), "required", true);
        final Map<String, Object> phone = Map.of("id", "phone", "type", "phone", "label", Map.of("de", "Telefon"));
        final Map<String, Object> email = Map.of("id", "email", "type", "email", "label", Map.of("de", "E-Mail"), "required", true);
        return this.oneStep(List.of(this.with(this.select("topic", "termin", "rezept", "frage"), "required", true),
                this.conditionValues(date, "topic", "termin", "rezept"), phone, this.condition(email, "phone", "empty")));
    }

    private Map<String, Object> select(final String id, final String... values) {
        final List<Map<String, Object>> options = new ArrayList<>();
        for (final String value : values) {
            options.add(Map.of("value", value, "label", Map.of("de", value)));
        }
        return new HashMap<>(Map.of("id", id, "type", "select", "label", Map.of("de", id), "options", options));
    }

    private List<Map<String, Object>> textFields(final int count) {
        final List<Map<String, Object>> fields = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            fields.add(this.text("f" + number, "Feld " + number, false));
        }
        return fields;
    }

    /** A copy with one more (or another) entry. */
    private Map<String, Object> with(final Map<String, Object> map, final String key, final Object value) {
        final Map<String, Object> result = new HashMap<>(map);
        result.put(key, value);
        return result;
    }

    private Map<String, Object> conditionValues(final Map<String, Object> field, final String trigger, final String... values) {
        return this.with(field, "condition", Map.of("field", trigger, "type", "in", "values", List.of(values)));
    }

    private Map<String, Object> oneStep(final List<Map<String, Object>> fields) {
        return Map.of("steps", List.of(Map.of("id", "s1", "fields", fields)));
    }

    private Map<String, Object> text(final String id, final String label, final boolean required) {
        return new HashMap<>(Map.of("id", id, "type", "text", "label", Map.of("de", label), "required", required, "maxLength", 200));
    }

    private Map<String, Object> condition(final Map<String, Object> field, final String trigger, final String type) {
        final Map<String, Object> result = new HashMap<>(field);
        result.put("condition", Map.of("field", trigger, "type", type));
        return result;
    }

    private Map<String, Object> conditionValue(final Map<String, Object> field, final String trigger, final String type, final String value) {
        final Map<String, Object> result = new HashMap<>(field);
        result.put("condition", Map.of("field", trigger, "type", type, "value", value));
        return result;
    }

    private Map<String, Object> body(final Map<String, Object> definition) {
        return Map.of("name", "Terminanfrage", "recipientEmail", RECIPIENT, "definition", definition);
    }

    private io.restassured.response.Response post(final String formId, final Map<String, String> answers) {
        final Map<String, String> fields = new HashMap<>(answers);
        fields.put("view", "de");
        fields.put("website", "");
        final RequestSpecification request = given().redirects().follow(false).header("Origin", ORIGIN);
        fields.forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }
}
