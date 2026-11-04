package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentStepsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CONTENT = """
            {"blocks": [
              {"type": "hero", "id": "b1", "data": {"heading": {"de": "Willkommen"}, "old": 1}, "options": {"background": "dark"}},
              {"type": "cards", "id": "b2", "data": {"items": [{"title": {"de": "Eins"}}, {"title": {"de": "Zwei"}}, {}]}},
              {"type": "gone", "id": "b3"},
              {"type": "text", "id": "b4", "data": {"heading": {"de": "Bleibt"}}}
            ]}""";

    @Test
    void stepsChangeOnlyTheirComponent() throws Exception {
        final List<ContentStep> steps = List.of(ContentSteps.renameType("hero", "banner"),
                ContentSteps.renameField("banner", "data.heading", "title"),
                ContentSteps.removeField("banner", "data.old"),
                ContentSteps.convertField("banner", "options.background", value -> TextNode.valueOf("dark".equals(value.asText()) ? "primary" : "surface")),
                ContentSteps.renameField("cards", "data.items.title", "heading"),
                ContentSteps.removeType("gone"));
        final JsonNode content = MAPPER.readTree(CONTENT);
        final ObjectNode upgraded = ContentSteps.upgrade(content, 1, steps);
        assertThat(upgraded).isEqualTo(MAPPER.readTree("""
                {"blocks": [
                  {"type": "banner", "id": "b1", "data": {"title": {"de": "Willkommen"}}, "options": {"background": "primary"}},
                  {"type": "cards", "id": "b2", "data": {"items": [{"heading": {"de": "Eins"}}, {"heading": {"de": "Zwei"}}, {}]}},
                  {"type": "text", "id": "b4", "data": {"heading": {"de": "Bleibt"}}}
                ]}"""));
        assertThat(content).as("works on a copy").isEqualTo(MAPPER.readTree(CONTENT));
    }

    @Test
    void onlyTheMissingStepsAreApplied() throws Exception {
        final List<ContentStep> steps = List.of(ContentSteps.renameType("hero", "banner"), ContentSteps.renameType("banner", "intro"));
        final ObjectNode fromTwo = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 2, steps);
        assertThat(fromTwo.at("/blocks/0/type").asText()).isEqualTo("hero");
        final ObjectNode fromOne = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 1, steps);
        assertThat(fromOne.at("/blocks/0/type").asText()).isEqualTo("intro");
    }

    @Test
    void convertingToNullRemovesTheValue() throws Exception {
        final List<ContentStep> steps = List.of(ContentSteps.convertField("hero", "data.old", value -> null));
        final ObjectNode upgraded = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 1, steps);
        assertThat(upgraded.at("/blocks/0/data").has("old")).isFalse();
    }

    @Test
    void contentOfNowStaysAsItIs() throws Exception {
        final JsonNode content = MAPPER.readTree(CONTENT);
        assertThat(ContentSteps.current(content, ContentSteps.VERSION)).isEqualTo(content);
        assertThat(ContentSteps.current(MAPPER.readTree("{}"), ContentSteps.VERSION)).isEqualTo(MAPPER.readTree("{}"));
    }

    @Test
    void unknownVersionsAndBrokenContentAreRefused() throws Exception {
        final JsonNode content = MAPPER.readTree(CONTENT);
        assertThatThrownBy(() -> ContentSteps.current(content, ContentSteps.VERSION + 1)).hasMessageContaining("this CaYu reads");
        assertThatThrownBy(() -> ContentSteps.current(content, 0)).hasMessageContaining("version 0");
        final JsonNode array = MAPPER.readTree("[]");
        assertThatThrownBy(() -> ContentSteps.current(array, 1)).hasMessageContaining("not an object");
    }

    @Test
    void fieldPathsStartWithDataOrOptions() {
        assertThatThrownBy(() -> ContentSteps.renameField("hero", "heading", "title")).hasMessageContaining("data.<field>");
        assertThatThrownBy(() -> ContentSteps.removeField("hero", "data")).hasMessageContaining("data.<field>");
        assertThatThrownBy(() -> ContentSteps.convertField("hero", "data..x", value -> value)).hasMessageContaining("data.<field>");
    }
}
