package de.cayu.cms.core.component.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.StringNode;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.address.control.AddressBook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentStepsTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    /** For steps that move no address out of the blocks. */
    private static final ContentContext NO_ADDRESSES = values -> {
        throw new IllegalStateException("no address expected: " + values);
    };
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
                ContentSteps.convertField("banner", "options.background", value -> StringNode.valueOf("dark".equals(value.asString()) ? "primary" : "surface")),
                ContentSteps.renameField("cards", "data.items.title", "heading"),
                ContentSteps.removeType("gone"));
        final JsonNode content = MAPPER.readTree(CONTENT);
        final ObjectNode upgraded = ContentSteps.upgrade(content, 1, steps, NO_ADDRESSES);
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
        final ObjectNode fromTwo = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 2, steps, NO_ADDRESSES);
        assertThat(fromTwo.at("/blocks/0/type").asString()).isEqualTo("hero");
        final ObjectNode fromOne = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 1, steps, NO_ADDRESSES);
        assertThat(fromOne.at("/blocks/0/type").asString()).isEqualTo("intro");
    }

    @Test
    void convertingToNullRemovesTheValue() throws Exception {
        final List<ContentStep> steps = List.of(ContentSteps.convertField("hero", "data.old", value -> null));
        final ObjectNode upgraded = ContentSteps.upgrade(MAPPER.readTree(CONTENT), 1, steps, NO_ADDRESSES);
        assertThat(upgraded.at("/blocks/0/data").has("old")).isFalse();
    }

    @Test
    void contactBoxesNameTheWebsitesAddressesInsteadOfTheirOwn() throws Exception {
        final ArrayNode addresses = MAPPER.createArrayNode();
        addresses.addObject().put("id", "main").put("name", "Praxis Sonne").put("city", "Berlin");
        // a new address is numbered by the ones before it
        final AddressBook book = new AddressBook(addresses, () -> "new-" + addresses.size());
        final JsonNode content = MAPPER.readTree("""
                {"blocks": [
                  {"type": "contact-box", "id": "b1", "data": {"heading": {"de": "Kontakt"}, "name": " Praxis Sonne ", "city": "Berlin"}},
                  {"type": "contact-box", "id": "b2", "data": {"name": "Zweigstelle", "phone": "030 1"}},
                  {"type": "contact-box", "id": "b3", "data": {"phone": "030 1", "name": "Zweigstelle"}},
                  {"type": "contact-box", "id": "b4", "data": {"name": "", "heading": {"de": "Leer"}}},
                  {"type": "text", "id": "b5", "data": {"name": "bleibt"}}
                ]}""");
        final ObjectNode upgraded = ContentSteps.current(content, 1, book);
        assertThat(upgraded).isEqualTo(MAPPER.readTree("""
                {"blocks": [
                  {"type": "contact-box", "id": "b1", "data": {"heading": {"de": "Kontakt"}, "address": "main"}},
                  {"type": "contact-box", "id": "b2", "data": {"address": "new-1"}},
                  {"type": "contact-box", "id": "b3", "data": {"address": "new-1"}},
                  {"type": "contact-box", "id": "b4", "data": {"heading": {"de": "Leer"}}},
                  {"type": "text", "id": "b5", "data": {"name": "bleibt"}}
                ]}"""));
        assertThat(addresses).as("the same values once, stripped").hasSize(2);
        assertThat(addresses.get(1)).isEqualTo(MAPPER.readTree("{\"name\": \"Zweigstelle\", \"phone\": \"030 1\", \"id\": \"new-1\"}"));
    }

    @Test
    void contentOfNowStaysAsItIs() throws Exception {
        final JsonNode content = MAPPER.readTree(CONTENT);
        assertThat(ContentSteps.current(content, ContentSteps.VERSION, NO_ADDRESSES)).isEqualTo(content);
        assertThat(ContentSteps.current(MAPPER.readTree("{}"), ContentSteps.VERSION, NO_ADDRESSES)).isEqualTo(MAPPER.readTree("{}"));
    }

    @Test
    void unknownVersionsAndBrokenContentAreRefused() throws Exception {
        final JsonNode content = MAPPER.readTree(CONTENT);
        assertThatThrownBy(() -> ContentSteps.current(content, ContentSteps.VERSION + 1, NO_ADDRESSES)).hasMessageContaining("this CaYu reads");
        assertThatThrownBy(() -> ContentSteps.current(content, 0, NO_ADDRESSES)).hasMessageContaining("version 0");
        final JsonNode array = MAPPER.readTree("[]");
        assertThatThrownBy(() -> ContentSteps.current(array, 1, NO_ADDRESSES)).hasMessageContaining("not an object");
    }

    @Test
    void fieldPathsStartWithDataOrOptions() {
        assertThatThrownBy(() -> ContentSteps.renameField("hero", "heading", "title")).hasMessageContaining("data.<field>");
        assertThatThrownBy(() -> ContentSteps.removeField("hero", "data")).hasMessageContaining("data.<field>");
        assertThatThrownBy(() -> ContentSteps.convertField("hero", "data..x", value -> value)).hasMessageContaining("data.<field>");
    }
}
