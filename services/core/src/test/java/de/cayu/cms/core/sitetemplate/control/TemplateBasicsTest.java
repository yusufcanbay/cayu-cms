package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Values of the website that become placeholders in a template: from the shortest length on replaced, one shorter left as it is. */
class TemplateBasicsTest {

    private static final String TEXT = "t";
    private static final String KEY = "city";

    private final SiteTemplateExport export = new SiteTemplateExport();

    TemplateBasicsTest() {
        this.export.objectMapper = new ObjectMapper();
    }

    @Test
    void valuesFromTheShortestLengthBecomePlaceholders() {
        final String shortest = "x".repeat(SiteTemplateExport.MIN_BASIC_LENGTH);
        assertThat(this.replaced(shortest)).isEqualTo("in [[" + KEY + "]]");
        final String tooShort = "x".repeat(SiteTemplateExport.MIN_BASIC_LENGTH - 1);
        assertThat(this.replaced(tooShort)).isEqualTo("in " + tooShort);
    }

    private String replaced(final String value) {
        final ObjectNode template = JsonNodeFactory.instance.objectNode().put(TEXT, "in " + value);
        return this.export.withPlaceholders(template, Map.of(KEY, value)).path(TEXT).asText();
    }
}
