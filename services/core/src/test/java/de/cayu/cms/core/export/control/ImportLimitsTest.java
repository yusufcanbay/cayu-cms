package de.cayu.cms.core.export.control;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Limits when reading an export: the name of a page template exactly at its limit taken, one more refused. */
class ImportLimitsTest {

    private final ImportPlan plan = new ImportPlan();

    @Test
    void templateNameUpToTheLimit() {
        final String longest = "n".repeat(ImportPlan.MAX_TEMPLATE_NAME);
        assertThat(this.plan.templateName(named(longest))).isEqualTo(longest);
        assertThatThrownBy(() -> this.plan.templateName(named(longest + "n"))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void templateNameCountedWithoutTheSpacesAround() {
        // spaces around are cut off first: they never make a name too long, and a name of spaces only is empty
        final String longest = "n".repeat(ImportPlan.MAX_TEMPLATE_NAME);
        assertThat(this.plan.templateName(named(" " + longest + " "))).isEqualTo(longest);
        assertThatThrownBy(() -> this.plan.templateName(named(" "))).isInstanceOf(BadRequestException.class);
    }

    private static ObjectNode named(final String name) {
        return JsonNodeFactory.instance.objectNode().put(ExportJson.NAME, name);
    }
}
