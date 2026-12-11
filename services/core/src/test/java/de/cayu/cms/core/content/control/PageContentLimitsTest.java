package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.extension.control.ExtensionBlocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How much a page may hold — blocks, values of an extension block that cannot be checked now: exactly at the limit taken, one more refused. */
class PageContentLimitsTest {

    private static final List<String> VIEWS = List.of("de");
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    /** A block of an extension that is not running: taken with its values checked for their shape only. */
    private static final String SLEEPING_EXTENSION = ExtensionBlocks.TYPE_PREFIX + "sleeping";
    /** What the values {"t":"…"} add around the text itself: braces, quotes, colon. */
    private static final String VALUE_KEY = "t";
    private static final int AROUND_TEXT = "{\"t\":\"\"}".length();

    private final PageContentValidator validator = new PageContentValidator();

    PageContentLimitsTest() {
        // the blocks here belong to an extension that is not running: the registry of CaYu's own blocks is never asked for one
        this.validator.componentRegistry = new ComponentRegistry();
    }

    @Test
    void blocksUpToTheLimit() {
        assertThat(this.validator.validate(this.page(PageContentValidator.MAX_BLOCKS), null, VIEWS).path(BlockJson.BLOCKS)).hasSize(PageContentValidator.MAX_BLOCKS);
        assertThatThrownBy(() -> this.validator.validate(this.page(PageContentValidator.MAX_BLOCKS + 1), null, VIEWS)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void uncheckedValuesUpToTheLimit() {
        final int longest = PageContentValidator.MAX_UNCHECKED - AROUND_TEXT;
        assertThat(this.validator.validate(this.withValues(longest), null, VIEWS).path(BlockJson.BLOCKS)).hasSize(1);
        assertThatThrownBy(() -> this.validator.validate(this.withValues(longest + 1), null, VIEWS)).isInstanceOf(BadRequestException.class);
    }

    private ObjectNode page(final int blocks) {
        final ObjectNode content = JSON.objectNode();
        final ArrayNode list = content.putArray(BlockJson.BLOCKS);
        for (int block = 0; block < blocks; block++) {
            list.addObject().put(BlockJson.TYPE, SLEEPING_EXTENSION).put(BlockJson.ID, "b" + block);
        }
        return content;
    }

    private JsonNode withValues(final int textLength) {
        final ObjectNode content = JSON.objectNode();
        final ObjectNode block = content.putArray(BlockJson.BLOCKS).addObject().put(BlockJson.TYPE, SLEEPING_EXTENSION).put(BlockJson.ID, "b");
        block.putObject(BlockJson.DATA).put(VALUE_KEY, "x".repeat(textLength));
        return content;
    }
}
