package de.cayu.cms.core.form.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Fields shown only for some answers: which conditions a form may have, and which fields the website shows for which answers. */
class FormConditionsTest {

    private static final List<String> VIEWS = List.of("de");
    /** A choice "topic" (appointment or prescription), a text "name", a note, the consent — then the field with the condition under test. */
    private static final String EARLIER = """
            {"id": "topic", "type": "select", "label": {"de": "Anliegen"}, "options": [
                {"value": "appointment", "label": {"de": "Termin"}}, {"value": "prescription", "label": {"de": "Rezept"}}]},
            {"id": "name", "type": "text", "label": {"de": "Name"}},
            {"id": "info", "type": "note", "label": {"de": "<p>Hinweis</p>"}},
            {"id": "consent", "type": "consent"},
            """;

    private final ObjectMapper json = JsonMapper.builder().build();

    @Test
    void conditionsOnAChoice() throws Exception {
        assertThat(this.checkedCondition("""
                {"field": "topic", "type": "equals", "value": "appointment"}""")).isEqualTo(this.json.readTree("""
                {"field": "topic", "type": "equals", "value": "appointment"}"""));
        assertThat(this.checkedCondition("""
                {"field": "topic", "type": "in", "values": ["appointment", "prescription"]}""").path(FormJson.VALUES)).hasSize(2);
        // a value the choice does not have, none at all, or the list empty
        assertThat(this.refusal("""
                {"field": "topic", "type": "equals", "value": "other"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "topic", "type": "in", "values": ["appointment", "other"]}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "topic", "type": "in", "values": []}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "topic", "type": "in"}""")).isEqualTo(FormJson.CONDITION);
    }

    @Test
    void filledOrEmptyOnAnyFieldWithAnAnswer() throws Exception {
        assertThat(this.checkedCondition("""
                {"field": "name", "type": "filled"}""").path(FormJson.TYPE).asString()).isEqualTo(FormJson.CONDITION_FILLED);
        assertThat(this.checkedCondition("""
                {"field": "name", "type": "empty"}""").path(FormJson.TYPE).asString()).isEqualTo(FormJson.CONDITION_EMPTY);
        // a text has no options to compare with
        assertThat(this.refusal("""
                {"field": "name", "type": "equals", "value": "Anna"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "name", "type": "in", "values": ["Anna"]}""")).isEqualTo(FormJson.CONDITION);
    }

    @Test
    void noConditionOnANoteTheConsentALaterOrAnUnknownField() {
        assertThat(this.refusal("""
                {"field": "info", "type": "filled"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "consent", "type": "filled"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "nobody", "type": "filled"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "name", "type": "bigger"}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("""
                {"field": "name", "type": "filled", "extra": 1}""")).isEqualTo(FormJson.CONDITION);
        assertThat(this.refusal("\"name\"")).isEqualTo(FormJson.CONDITION);
    }

    @Test
    void theConsentIsAlwaysShown() {
        final JsonNode definition = this.definition("""
                {"id": "name", "type": "text", "label": {"de": "Name"}},
                {"id": "consent", "type": "consent", "condition": {"field": "name", "type": "filled"}}""");
        assertThat(this.refusalOf(definition)).isEqualTo(FormJson.CONDITION);
    }

    @Test
    void visibleFieldsForTheAnswers() {
        final JsonNode definition = this.definition("""
                {"id": "topic", "type": "select", "options": [{"value": "appointment"}, {"value": "prescription"}]},
                {"id": "day", "type": "date", "condition": {"field": "topic", "type": "equals", "value": "appointment"}},
                {"id": "time", "type": "text", "condition": {"field": "day", "type": "filled"}},
                {"id": "medicine", "type": "text", "condition": {"field": "topic", "type": "in", "values": ["prescription"]}},
                {"id": "why", "type": "text", "condition": {"field": "medicine", "type": "empty"}},
                {"id": "odd", "type": "text", "condition": {"field": "topic", "type": "unknown"}}""");
        // "medicine" is hidden, so it counts as empty: "why" (shown while it is empty) is shown
        assertThat(FormDefinition.visible(definition, Map.of("topic", "appointment", "day", "2027-03-01")::get))
                .containsExactlyInAnyOrder("topic", "day", "time", "why");
        // a hidden field counts as unanswered, even with an answer: what depends on it is hidden as well
        assertThat(FormDefinition.visible(definition, Map.of("topic", "prescription", "day", "2027-03-01")::get))
                .containsExactlyInAnyOrder("topic", "medicine", "why");
        assertThat(FormDefinition.visible(definition, Map.of("topic", "prescription", "medicine", "Ibu")::get))
                .containsExactlyInAnyOrder("topic", "medicine");
        assertThat(FormDefinition.visible(definition, Map.<String, String>of()::get)).containsExactlyInAnyOrder("topic", "why");
    }

    private JsonNode checkedCondition(final String condition) {
        final JsonNode checked = FormDefinition.validate(this.withCondition(condition), VIEWS);
        return FormDefinition.field(checked, "later").path(FormJson.CONDITION);
    }

    private String refusal(final String condition) {
        return this.refusalOf(this.withCondition(condition));
    }

    private String refusalOf(final JsonNode definition) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> FormDefinition.validate(definition, VIEWS));
        return ((ErrorDto) refused.getResponse().getEntity()).details().get(ErrorDto.FIELD);
    }

    private JsonNode withCondition(final String condition) {
        return this.definition(EARLIER + """
                {"id": "later", "type": "text", "label": {"de": "Später"}, "condition": %s}""".formatted(condition));
    }

    private JsonNode definition(final String fields) {
        try {
            return this.json.readTree("{\"fields\": [" + fields + "]}");
        } catch (final Exception exception) {
            throw new IllegalArgumentException(exception);
        }
    }
}
