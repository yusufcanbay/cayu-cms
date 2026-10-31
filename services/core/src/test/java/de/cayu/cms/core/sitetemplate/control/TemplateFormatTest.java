package de.cayu.cms.core.sitetemplate.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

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
