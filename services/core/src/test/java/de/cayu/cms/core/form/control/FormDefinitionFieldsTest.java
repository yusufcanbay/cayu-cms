package de.cayu.cms.core.form.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fields of a definition, as the form, the website and the templates find them — with steps, in the older shape without, and in a broken one.
 */
class FormDefinitionFieldsTest {

    private final ObjectMapper json = JsonMapper.builder().build();

    @Test
    void fieldsOfAllStepsInOrder() throws Exception {
        final JsonNode definition = this.json.readTree("""
                {"steps": [{"id": "s1", "fields": [{"id": "name"}, {"id": "email"}]}, {"id": "s2", "fields": [{"id": "message"}]}]}""");
        assertThat(this.ids(definition)).containsExactly("name", "email", "message");
        assertThat(FormDefinition.field(definition, "email").path("id").asString()).isEqualTo("email");
        assertThat(FormDefinition.field(definition, "phone")).isNull();
    }

    @Test
    void theOlderShapeWithoutSteps() throws Exception {
        final JsonNode definition = this.json.readTree("""
                {"fields": [{"id": "name"}, {"id": "message"}]}""");
        assertThat(this.ids(definition)).containsExactly("name", "message");
    }

    /** A template from elsewhere, not checked yet: what is no field is left out, no error. */
    @Test
    void aBrokenDefinitionGivesFewerFields() throws Exception {
        final JsonNode definition = this.json.readTree("""
                {"steps": [{"fields": ["name", 42, {"id": "message"}]}, {"fields": "none"}, "step"]}""");
        assertThat(this.ids(definition)).containsExactly("message");
        assertThat(FormDefinition.fields(this.json.readTree("{}"))).isEmpty();
    }

    private List<String> ids(final JsonNode definition) {
        return FormDefinition.fields(definition).stream().map(field -> field.path("id").asString()).toList();
    }
}
