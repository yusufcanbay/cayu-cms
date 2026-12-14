package de.cayu.cms.core.component.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Every name in Components is a component and a field of it — a renamed one fails here, not on a website. */
class ComponentsTest {

    private static final Path DIRECTORY = Path.of("src/main/resources/components");

    /** Each component core knows by name, with the fields core reads or writes in it. */
    private static final Map<String, List<String>> USED = Map.of(
            Components.TEXT, List.of(Components.FIELD_TEXT),
            Components.HEADING, List.of(Components.FIELD_TEXT, Components.FIELD_LEVEL),
            Components.IMAGE, List.of(Components.FIELD_IMAGE),
            Components.DIVIDER, List.of(),
            Components.HERO, List.of(Components.FIELD_HEADING, Components.FIELD_TEXT),
            Components.FORM, List.of(Components.FIELD_HEADING, Components.FIELD_FORM, Components.FIELD_TARGET),
            Components.OPENING_HOURS, List.of(Components.FIELD_HEADING, Components.FIELD_DAYS),
            Components.EVENTS, List.of(Components.FIELD_HEADING, Components.FIELD_EVENTS),
            Components.LATEST_POSTS, List.of(Components.FIELD_HEADING, Components.FIELD_POSTS));

    @Test
    void everyNameIsAComponentWithItsFields() throws IOException {
        final ObjectMapper objectMapper = JsonMapper.builder().build();
        for (final Map.Entry<String, List<String>> used : USED.entrySet()) {
            final Path file = DIRECTORY.resolve(used.getKey() + ".json");
            assertThat(file).as("component %s", used.getKey()).exists();
            final JsonNode schema = objectMapper.readTree(file.toFile());
            assertThat(schema.path("type").asString()).isEqualTo(used.getKey());
            for (final String field : used.getValue()) {
                assertThat(schema.path("fields").has(field)).as("%s.json has the field %s", used.getKey(), field).isTrue();
            }
        }
    }
}
