package de.cayu.cms.core.form.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The rules for the fields of a form besides the limits: texts, notes, links, the consent and the steps. */
class FormDefinitionRulesTest {

    private static final List<String> VIEWS = List.of("de");
    private static final String PAGE = UUID.randomUUID().toString();

    private final ObjectMapper json = JsonMapper.builder().build();

    @Test
    void aLabelUpToTheLimitOnOneLine() {
        final String longest = "x".repeat(FormDefinition.LABEL_LENGTH);
        assertThat(this.onlyField(this.text(longest)).path(FormJson.LABEL).path("de").asString()).isEqualTo(longest);
        assertThat(this.refusal(this.text(longest + "x"))).isEqualTo(FormJson.LABEL);
        assertThat(this.refusal(this.text("Zwei\\nZeilen"))).isEqualTo(FormJson.LABEL);
        // spaces around do not count, a label only of spaces is none
        assertThat(this.onlyField(this.text("  Name  ")).path(FormJson.LABEL).path("de").asString()).isEqualTo("Name");
        assertThat(this.refusal(this.text("   "))).isEqualTo("fieldLabel");
    }

    @Test
    void textsOnlyInSwitchedOnLanguages() {
        assertThat(this.refusal("""
                {"id": "name", "type": "text", "label": {"en": "Name"}}""")).isEqualTo(FormJson.LABEL);
        assertThat(this.refusal("""
                {"id": "name", "type": "text", "label": "Name"}""")).isEqualTo(FormJson.LABEL);
        assertThat(this.refusal("""
                {"id": "name", "type": "text", "label": {"de": 1}}""")).isEqualTo(FormJson.LABEL);
    }

    @Test
    void theLongestAnswerWhenTheFormSetsNone() {
        assertThat(this.onlyField(this.text("Name")).path(FormJson.MAX_LENGTH).asInt()).isEqualTo(FormDefinition.DEFAULT_TEXT_LENGTH);
        assertThat(this.onlyField("""
                {"id": "message", "type": "textarea", "label": {"de": "Nachricht"}}""").path(FormJson.MAX_LENGTH).asInt())
                .isEqualTo(FormDefinition.DEFAULT_TEXTAREA_LENGTH);
        // only texts have a length: an e-mail address is checked as one
        assertThat(this.onlyField("""
                {"id": "email", "type": "email", "label": {"de": "E-Mail"}}""").has(FormJson.MAX_LENGTH)).isFalse();
    }

    @Test
    void aNoteIsFormattedTextUpToItsLimitWithNothingToFillIn() {
        final ObjectNode note = this.note("<p>Bitte <strong>vorher</strong> anrufen.</p><script>x</script>");
        assertThat(note.path(FormJson.LABEL).path("de").asString()).isEqualTo("<p>Bitte <strong>vorher</strong> anrufen.</p>");
        assertThat(note.has(FormJson.REQUIRED)).isFalse();
        // only tags, nothing written: no label
        assertThat(this.refusal(this.noteField("<p><br></p>"))).isEqualTo("fieldLabel");
        final String longest = "<p>" + "x".repeat(FormDefinition.NOTE_LENGTH - "<p></p>".length()) + "</p>";
        assertThat(this.note(longest).path(FormJson.LABEL).path("de").asString()).isEqualTo(longest);
        assertThat(this.refusal(this.noteField(longest.replace("<p>x", "<p>xx")))).isEqualTo(FormJson.LABEL);
    }

    @Test
    void aFormOfNotesOnlyAsksNothing() {
        assertThat(this.refusalOf("{\"fields\": [" + this.noteField("<p>Nur ein Hinweis</p>") + "]}")).isEqualTo(FormJson.FIELDS);
    }

    @Test
    void aHintIsFormattedText() {
        final ObjectNode field = this.onlyField("""
                {"id": "name", "type": "text", "label": {"de": "Name"}, "hint": {"de": "<p>Vor- und <em>Nachname</em></p>"}}""");
        assertThat(field.path(FormJson.HINT).path("de").asString()).isEqualTo("<p>Vor- und <em>Nachname</em></p>");
    }

    @Test
    void onlyACheckboxLinksAPage() {
        final ObjectNode linked = this.onlyField("""
                {"id": "terms", "type": "checkbox", "label": {"de": "Ich stimme zu"}, "linkPageId": "%s", "linkLabel": {"de": "Bedingungen"}}"""
                .formatted(PAGE));
        assertThat(linked.path(FormJson.LINK_PAGE_ID).asString()).isEqualTo(PAGE);
        assertThat(linked.path(FormJson.LINK_LABEL).path("de").asString()).isEqualTo("Bedingungen");
        assertThat(this.refusal("""
                {"id": "name", "type": "text", "label": {"de": "Name"}, "linkPageId": "%s"}""".formatted(PAGE))).isEqualTo("link");
        assertThat(this.refusal("""
                {"id": "terms", "type": "checkbox", "label": {"de": "Ja"}, "linkLabel": {"de": "Bedingungen"}}""")).isEqualTo("link");
        assertThat(this.refusal("""
                {"id": "terms", "type": "checkbox", "label": {"de": "Ja"}, "linkPageId": "keine-seite"}""")).isEqualTo("link");
    }

    @Test
    void theConsentIsAlwaysRequiredAndOnlyItHasItsId() {
        assertThat(this.onlyFieldOf("{\"fields\": [" + this.text("Name") + ", {\"id\": \"consent\", \"type\": \"consent\"}]}", 1)
                .path(FormJson.REQUIRED).asBoolean()).isTrue();
        assertThat(this.refusal("""
                {"id": "consent", "type": "checkbox", "label": {"de": "Ja"}}""")).isEqualTo("fieldId");
        assertThat(this.refusal("""
                {"id": "agree", "type": "consent"}""")).isEqualTo("fieldId");
    }

    @Test
    void requiredOnlyWhenTheFormSaysSo() {
        assertThat(this.onlyField(this.text("Name")).path(FormJson.REQUIRED).asBoolean()).isFalse();
        assertThat(this.onlyField("""
                {"id": "name", "type": "text", "label": {"de": "Name"}, "required": true}""").path(FormJson.REQUIRED).asBoolean()).isTrue();
    }

    @Test
    void autocompleteOnlyWithAKnownName() {
        assertThat(this.onlyField("""
                {"id": "name", "type": "text", "label": {"de": "Name"}, "autocomplete": "name"}""").path(FormJson.AUTOCOMPLETE).asString()).isEqualTo("name");
        assertThat(this.refusal("""
                {"id": "name", "type": "text", "label": {"de": "Name"}, "autocomplete": "anything"}""")).isEqualTo(FormJson.AUTOCOMPLETE);
    }

    @Test
    void stepsAreNumberedWhenTheyHaveNoId() throws Exception {
        final JsonNode checked = FormDefinition.validate(this.json.readTree("""
                {"steps": [{"title": {"de": "Wer?"}, "fields": [%s]}, {"fields": [{"id": "email", "type": "email", "label": {"de": "E-Mail"}}]}]}"""
                .formatted(this.text("Name"))), VIEWS);
        assertThat(checked.path(FormJson.STEPS).findValuesAsString(FormJson.ID)).containsSequence("s1", "name", "s2", "email");
        assertThat(checked.path(FormJson.STEPS).get(0).path(FormJson.TITLE).path("de").asString()).isEqualTo("Wer?");
    }

    @Test
    void theTextsOfTheWholeFormAndTheConsentPage() throws Exception {
        final JsonNode checked = FormDefinition.validate(this.json.readTree("""
                {"fields": [%s], "consentPageId": "%s", "submitLabel": {"de": "Absenden"}, "successMessage": {"de": "Danke!"}}"""
                .formatted(this.text("Name"), PAGE)), VIEWS);
        assertThat(checked.path(FormJson.CONSENT_PAGE_ID).asString()).isEqualTo(PAGE);
        assertThat(checked.path(FormJson.SUBMIT_LABEL).path("de").asString()).isEqualTo("Absenden");
        assertThat(checked.path(FormJson.SUCCESS_MESSAGE).path("de").asString()).isEqualTo("Danke!");
        assertThat(this.refusalOf("{\"fields\": [" + this.text("Name") + "], \"consentPageId\": \"keine-seite\"}")).isEqualTo(FormJson.CONSENT_PAGE_ID);
    }

    @Test
    void theConsentAddedAtTheEndOfAnOlderForm() throws Exception {
        final JsonNode older = this.json.readTree("""
                {"steps": [{"fields": [{"id": "name"}]}, {"fields": [{"id": "message"}]}]}""");
        assertThat(FormDefinition.hasConsent(older)).isFalse();
        FormDefinition.withConsentAtEnd(older);
        assertThat(FormDefinition.hasConsent(older)).isTrue();
        assertThat(FormDefinition.stepsOf(older).getLast().path(FormJson.FIELDS).get(1).path(FormJson.ID).asString()).isEqualTo(FormJson.CONSENT_ID);
        // once is enough
        assertThat(FormDefinition.withConsentAtEnd(older)).isSameAs(older);
        assertThat(FormDefinition.fields(older)).hasSize(3);
        // the oldest shape has one step
        final JsonNode oldest = this.json.readTree("{\"fields\": [{\"id\": \"name\"}]}");
        assertThat(FormDefinition.stepsOf(oldest)).hasSize(1);
        assertThat(FormDefinition.stepsOf(this.json.readTree("{}"))).isEmpty();
        assertThat(FormDefinition.withConsentAtEnd(this.json.readTree("{}"))).isEqualTo(this.json.readTree("{}"));
    }

    private String text(final String label) {
        return "{\"id\": \"name\", \"type\": \"text\", \"label\": {\"de\": \"" + label + "\"}}";
    }

    private String noteField(final String html) {
        return "{\"id\": \"info\", \"type\": \"note\", \"label\": {\"de\": \"" + html + "\"}}";
    }

    /** A note, with a text field after it: a form of notes only asks nothing. */
    private ObjectNode note(final String html) {
        return this.onlyFieldOf("{\"fields\": [" + this.noteField(html) + ", " + this.text("Name") + "]}", 0);
    }

    private ObjectNode onlyField(final String field) {
        return this.onlyFieldOf("{\"fields\": [" + field + "]}", 0);
    }

    private ObjectNode onlyFieldOf(final String definition, final int index) {
        try {
            return FormDefinition.fields(FormDefinition.validate(this.json.readTree(definition), VIEWS)).get(index);
        } catch (final Exception exception) {
            throw new IllegalArgumentException(exception);
        }
    }

    private String refusal(final String field) {
        return this.refusalOf("{\"fields\": [" + field + "]}");
    }

    private String refusalOf(final String definition) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> FormDefinition.validate(this.json.readTree(definition), VIEWS));
        return ((ErrorDto) refused.getResponse().getEntity()).details().get(ErrorDto.FIELD);
    }
}
