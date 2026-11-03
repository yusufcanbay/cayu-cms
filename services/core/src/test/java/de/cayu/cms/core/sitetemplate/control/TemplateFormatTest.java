package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateFormatTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void templateWithoutVersionIsReadAsTheFirstAndMarked() throws Exception {
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree("{\"name\": \"Alt\", \"pages\": []}"));
        assertThat(read.path("format").asText()).isEqualTo(TemplateFormat.FORMAT);
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        assertThat(read.path("name").asText()).isEqualTo("Alt");
    }

    @Test
    void versionOneLosesTheCheckboxLinksToPagesOfAnotherWebsite() throws Exception {
        final String first = """
                {"format": "cayu-site-template", "version": 1, "forms": [{"key": "kontakt", "definition": {"steps": [{"id": "s1",
                  "fields": [{"id": "agb", "type": "checkbox", "label": {"de": "Ich akzeptiere die"},
                              "linkPageId": "019a0000-0000-7000-8000-000000000000", "linkLabel": {"de": "Bedingungen"}}]}]}}]}""";
        final ObjectNode read = TemplateFormat.current(this.objectMapper.readTree(first));
        assertThat(read.path("version").asInt()).isEqualTo(TemplateFormat.VERSION);
        final ObjectNode field = (ObjectNode) read.at("/forms/0/definition/steps/0/fields/0");
        assertThat(field.has("linkPageId")).isFalse();
        assertThat(field.has("linkLabel")).isFalse();
        assertThat(field.path("label").path("de").asText()).isEqualTo("Ich akzeptiere die");
    }

    @Test
    void templateOfANewerCayuIsRefusedNotReadHalf() throws Exception {
        final String newer = "{\"format\": \"cayu-site-template\", \"version\": " + (TemplateFormat.VERSION + 1) + "}";
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree(newer)))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isTrue());
    }

    @Test
    void somethingElseIsNoTemplate() throws Exception {
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree("{\"format\": \"cayu-export\", \"version\": 1}")))
                .isInstanceOfSatisfying(TemplateFormat.UnknownFormatException.class, exception -> assertThat(exception.isNewer()).isFalse());
        assertThatThrownBy(() -> TemplateFormat.current(this.objectMapper.readTree("[]")))
                .isInstanceOf(TemplateFormat.UnknownFormatException.class);
    }
}
