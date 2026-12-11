package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How large a form may be — steps, fields, options, the longest answer: each exactly at its limit taken, one more refused. */
class FormDefinitionLimitsTest {

    private static final List<String> VIEWS = List.of("de");
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Test
    void stepsUpToTheLimit() {
        assertThat(FormDefinition.validate(this.definition(FormDefinition.MAX_STEPS, 1), VIEWS).path(FormJson.STEPS)).hasSize(FormDefinition.MAX_STEPS);
        assertThatThrownBy(() -> FormDefinition.validate(this.definition(FormDefinition.MAX_STEPS + 1, 1), VIEWS)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void fieldsUpToTheLimitAcrossAllSteps() {
        // counted over all steps together: two steps of half the limit each are exactly the limit
        final int half = FormDefinition.MAX_FIELDS / 2;
        assertThat(FormDefinition.fields(FormDefinition.validate(this.definition(2, half), VIEWS))).hasSize(FormDefinition.MAX_FIELDS);
        final ObjectNode oneMore = this.definition(2, half);
        ((ArrayNode) oneMore.path(FormJson.STEPS).get(1).path(FormJson.FIELDS)).add(this.text("extra", null));
        assertThatThrownBy(() -> FormDefinition.validate(oneMore, VIEWS)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void theLongestAnswerFromOneToTheLimit() {
        assertThat(this.withMaxLength(1).path(FormJson.MAX_LENGTH).asInt()).isEqualTo(1);
        assertThat(this.withMaxLength(FormDefinition.MAX_TEXT).path(FormJson.MAX_LENGTH).asInt()).isEqualTo(FormDefinition.MAX_TEXT);
        assertThatThrownBy(() -> this.withMaxLength(0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> this.withMaxLength(FormDefinition.MAX_TEXT + 1)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void optionsUpToTheLimit() {
        assertThat(this.withOptions(FormDefinition.MAX_OPTIONS).path(FormJson.OPTIONS)).hasSize(FormDefinition.MAX_OPTIONS);
        assertThatThrownBy(() -> this.withOptions(FormDefinition.MAX_OPTIONS + 1)).isInstanceOf(BadRequestException.class);
    }

    private ObjectNode definition(final int steps, final int fieldsPerStep) {
        final ObjectNode definition = JSON.objectNode();
        final ArrayNode list = definition.putArray(FormJson.STEPS);
        for (int step = 0; step < steps; step++) {
            final ArrayNode fields = list.addObject().putArray(FormJson.FIELDS);
            for (int field = 0; field < fieldsPerStep; field++) {
                fields.add(this.text("f" + step + "x" + field, null));
            }
        }
        return definition;
    }

    private ObjectNode text(final String id, final Integer maxLength) {
        final ObjectNode field = JSON.objectNode().put(FormJson.ID, id).put(FormJson.TYPE, FormJson.TYPE_TEXT);
        field.putObject(FormJson.LABEL).put(VIEWS.getFirst(), id);
        if (maxLength != null) {
            field.put(FormJson.MAX_LENGTH, maxLength);
        }
        return field;
    }

    private ObjectNode withMaxLength(final int maxLength) {
        final ObjectNode definition = JSON.objectNode();
        definition.putArray(FormJson.STEPS).addObject().putArray(FormJson.FIELDS).add(this.text("name", maxLength));
        return (ObjectNode) FormDefinition.fields(FormDefinition.validate(definition, VIEWS)).getFirst();
    }

    private ObjectNode withOptions(final int count) {
        final ObjectNode field = JSON.objectNode().put(FormJson.ID, "choice").put(FormJson.TYPE, FormJson.TYPE_SELECT);
        field.putObject(FormJson.LABEL).put(VIEWS.getFirst(), "Auswahl");
        final ArrayNode options = field.putArray(FormJson.OPTIONS);
        for (int option = 0; option < count; option++) {
            options.addObject().put("value", "o" + option).putObject(FormJson.LABEL).put(VIEWS.getFirst(), "Option " + option);
        }
        final ObjectNode definition = JSON.objectNode();
        definition.putArray(FormJson.STEPS).addObject().putArray(FormJson.FIELDS).add(field);
        return (ObjectNode) FormDefinition.fields(FormDefinition.validate(definition, VIEWS)).getFirst();
    }
}
