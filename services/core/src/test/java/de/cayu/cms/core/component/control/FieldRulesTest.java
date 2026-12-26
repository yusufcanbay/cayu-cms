package de.cayu.cms.core.component.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Choices with a label per language, fields shown only while another has a value ("when"), searchable choices — as a program next to CaYu
 * describes its blocks (ExtensionBlocks), and as CaYu's own components may.
 */
class FieldRulesTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** Products from a category (then the category is needed) or chosen by hand (then the product). */
    private static final String FIELDS = """
            {
              "mode": { "kind": "choice", "choices": ["category", "hand"], "default": "category" },
              "category": { "kind": "choice", "required": true, "when": { "field": "mode", "is": "category" },
                            "choices": [{ "value": "torten", "label": { "de": "Torten", "en": "Cakes" } }] },
              "product": { "kind": "choice", "required": true, "searchable": true, "when": { "field": "mode", "is": "hand" },
                           "choices": [{ "value": "p1", "label": { "de": "Sachertorte" } }] },
              "count": { "kind": "choice", "choices": [3, 6, "all"] }
            }""";
    private static final List<String> VIEWS = List.of("de");

    private final ComponentValidator validator = new ComponentValidator();

    @Test
    void labelledChoicesTakeTheirValueOnly() throws Exception {
        final ComponentSchema schema = this.schema(FIELDS);
        assertThat(this.validator.validateData("b1", schema, JSON.readTree("{\"category\": \"torten\", \"count\": 6}"), VIEWS))
                .hasToString("{\"category\":\"torten\",\"count\":6}");
        // the label is no value, nor is a value of another field
        assertThatThrownBy(() -> this.validator.validateData("b1", schema, JSON.readTree("{\"category\": \"Torten\"}"), VIEWS))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> this.validator.validateData("b1", schema, JSON.readTree("{\"category\": \"p1\"}"), VIEWS))
                .isInstanceOf(BadRequestException.class);
    }

    /** A width in steps of 5 from 20 to 70, as text beside an image has it. */
    @Test
    void numbersInStepsAreTakenTextIsRefused() throws Exception {
        final ComponentSchema schema = this.schema("{\"width\": {\"kind\": \"number\", \"min\": 20, \"max\": 70, \"step\": 5}}");
        for (final String allowed : List.of("20", "25", "70")) {
            assertThat(this.validator.validateData("b1", schema, JSON.readTree("{\"width\": " + allowed + "}"), VIEWS))
                    .hasToString("{\"width\":" + allowed + "}");
        }
        for (final String refused : List.of("15", "26", "75", "\"breit\"", "\"25\"", "true", "[25]", "{}")) {
            assertThatThrownBy(() -> this.validator.validateData("b1", schema, JSON.readTree("{\"width\": " + refused + "}"), VIEWS))
                    .as(refused).isInstanceOf(BadRequestException.class);
        }
    }

    @Test
    void requiredOnlyWhileItsFieldHasTheValue() throws Exception {
        final ComponentSchema schema = this.schema(FIELDS);
        assertThat(this.missing(schema, "{\"mode\": \"category\"}")).containsExactly("category");
        // a new block stores no mode: its default (category) counts
        assertThat(this.missing(schema, "{}")).containsExactly("category");
        assertThat(this.missing(schema, "{\"mode\": \"hand\"}")).containsExactly("product");
        assertThat(this.missing(schema, "{\"mode\": \"hand\", \"product\": \"p1\"}")).isEmpty();
    }

    @Test
    void schemasThatMakeNoSenseAreRefused() {
        assertThatThrownBy(() -> this.schema("{\"a\": {\"kind\": \"text\", \"when\": {\"field\": \"nobody\", \"is\": \"x\"}}}"))
                .hasMessageContaining("when names no other field");
        assertThatThrownBy(() -> this.schema("{\"a\": {\"kind\": \"text\", \"when\": {\"field\": \"a\", \"is\": \"x\"}}}"))
                .hasMessageContaining("when names no other field");
        assertThatThrownBy(() -> this.schema("{\"a\": {\"kind\": \"text\", \"searchable\": true}}")).hasMessageContaining("searchable only for choice");
        assertThatThrownBy(() -> this.schema("{\"a\": {\"kind\": \"choice\", \"choices\": [{\"value\": \"x\"}]}}"))
                .hasMessageContaining("needs a value and a label");
        assertThatThrownBy(() -> this.schema("{\"a\": {\"kind\": \"choice\", \"choices\": [{\"value\": \"x\", \"label\": {\"de\": 1}}]}}"))
                .hasMessageContaining("needs a value and a label");
    }

    private ComponentSchema schema(final String fields) throws Exception {
        final Map<String, FieldSchema> parsed = JSON.readValue(fields, new TypeReference<>() {
        });
        ComponentRegistry.check("test", parsed);
        return new ComponentSchema("test", false, null, parsed, null);
    }

    private List<String> missing(final ComponentSchema schema, final String data) throws Exception {
        return this.validator.missing("b1", schema, JSON.readTree(data), "de", Map.of()).stream().map(MissingText::field).toList();
    }
}
