package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.ApiErrors;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * Checks the structure of page content:
 * {@code {"blocks": [{"type": "...", "id": "...", "show": "all|normal|easy", "data": {...}}]}}.
 * {@code show} (optional, default all) decides whether a block appears in the normal and/or easy-language view.
 * Unknown keys are rejected. Checking each block type against its schema follows with the components.
 */
@ApplicationScoped
public class PageContentValidator {

    static final int MAX_BLOCKS = 200;
    private static final Set<String> CONTENT_KEYS = Set.of("blocks");
    private static final Set<String> BLOCK_KEYS = Set.of("type", "id", "show", "data");
    private static final Set<String> SHOW_VALUES = Set.of("all", "normal", "easy");

    public void validate(final JsonNode content) {
        if (content == null || !content.isObject() || !this.hasOnlyKeys(content, CONTENT_KEYS)) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
        final JsonNode blocks = content.get("blocks");
        if (blocks == null || !blocks.isArray() || blocks.size() > MAX_BLOCKS) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
        final Set<String> ids = new HashSet<>();
        for (final JsonNode block : blocks) {
            if (!block.isObject() || !this.hasOnlyKeys(block, BLOCK_KEYS)
                    || !this.isNonBlankText(block.get("type")) || !this.isNonBlankText(block.get("id"))) {
                throw ApiErrors.badRequest("page.content.invalid");
            }
            if (block.has("show") && !SHOW_VALUES.contains(block.get("show").asText(null))) {
                throw ApiErrors.badRequest("page.content.invalid");
            }
            if (block.has("data") && !block.get("data").isObject()) {
                throw ApiErrors.badRequest("page.content.invalid");
            }
            if (!ids.add(block.get("id").asText())) {
                throw ApiErrors.badRequest("page.content.duplicateBlockId");
            }
        }
    }

    private boolean hasOnlyKeys(final JsonNode node, final Set<String> allowed) {
        final Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            if (!allowed.contains(names.next())) {
                return false;
            }
        }
        return true;
    }

    private boolean isNonBlankText(final JsonNode node) {
        return node != null && node.isTextual() && !node.asText().isBlank();
    }
}
