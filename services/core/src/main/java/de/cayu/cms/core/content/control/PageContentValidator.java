package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.MissingText;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Checks page content
 * {@code {"blocks": [{"type", "id", "show": "all|normal|easy", "data": {...}, "options": {...}}]}}
 * and returns it normalized. Block data/options are checked against the component schema. A block of an
 * unknown type (e.g. from a previous theme) is only accepted if it is unchanged from the stored content.
 */
@ApplicationScoped
public class PageContentValidator {

    static final int MAX_BLOCKS = 200;
    private static final Set<String> CONTENT_KEYS = Set.of("blocks");
    private static final Set<String> BLOCK_KEYS = Set.of("type", "id", "show", "data", "options");
    private static final Set<String> SHOW_VALUES = Set.of("all", "normal", "easy");

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    /**
     * @param previous stored content (may be null for new pages)
     * @param views    language views switched on for the site
     */
    public JsonNode validate(final JsonNode content, final JsonNode previous, final Collection<String> views) {
        if (content == null || !content.isObject() || !this.hasOnlyKeys(content, CONTENT_KEYS)) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
        final JsonNode blocks = content.get("blocks");
        if (blocks == null || !blocks.isArray() || blocks.size() > MAX_BLOCKS) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
        final Map<String, JsonNode> stored = this.blocksById(previous);
        final Set<String> ids = new HashSet<>();
        final ArrayNode normalized = JsonNodeFactory.instance.arrayNode();
        for (final JsonNode block : blocks) {
            this.checkStructure(block);
            final String id = block.get("id").asText();
            if (!ids.add(id)) {
                throw ApiErrors.badRequest("page.content.duplicateBlockId", Map.of("blockId", id));
            }
            normalized.add(this.normalizeBlock(block, stored.get(id), views));
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set("blocks", normalized);
        return result;
    }

    /** Required values (and image descriptions) still empty per view, only for blocks visible in that view. */
    public Map<String, List<MissingText>> missing(final JsonNode content, final Collection<String> views,
                                                  final Map<String, JsonNode> mediaAltTexts) {
        final Map<String, List<MissingText>> result = new HashMap<>();
        for (final String view : views) {
            final List<MissingText> missing = new ArrayList<>();
            for (final JsonNode block : content.path("blocks")) {
                if (!this.isVisible(block, view)) {
                    continue;
                }
                this.componentRegistry.find(block.path("type").asText()).ifPresent(schema -> missing.addAll(
                        this.componentValidator.missing(block.path("id").asText(), schema, block.get("data"), view,
                                mediaAltTexts)));
            }
            result.put(view, missing);
        }
        return result;
    }

    public boolean isVisible(final JsonNode block, final String view) {
        final String show = block.path("show").asText("all");
        return show.equals("all") || show.equals(Languages.isEasy(view) ? "easy" : "normal");
    }

    private JsonNode normalizeBlock(final JsonNode block, final JsonNode stored, final Collection<String> views) {
        final String id = block.get("id").asText();
        final String type = block.get("type").asText();
        final Optional<ComponentSchema> schema = this.componentRegistry.find(type);
        if (schema.isEmpty()) {
            if (block.equals(stored)) {
                return block.deepCopy();
            }
            throw ApiErrors.badRequest("block.unknownType", Map.of("blockId", id, "type", type));
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put("type", type);
        result.put("id", id);
        if (block.has("show") && !block.get("show").asText().equals("all")) {
            result.put("show", block.get("show").asText());
        }
        result.set("data", this.componentValidator.validateData(id, schema.get(), block.get("data"), views));
        final ObjectNode options = this.componentValidator.validateOptions(id, schema.get(), block.get("options"), views);
        if (!options.isEmpty()) {
            result.set("options", options);
        }
        return result;
    }

    private void checkStructure(final JsonNode block) {
        if (!block.isObject() || !this.hasOnlyKeys(block, BLOCK_KEYS)
                || !this.isNonBlankText(block.get("type")) || !this.isNonBlankText(block.get("id"))
                || block.get("id").asText().length() > 50) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
        if (block.has("show") && !SHOW_VALUES.contains(block.get("show").asText(null))) {
            throw ApiErrors.badRequest("page.content.invalid");
        }
    }

    private Map<String, JsonNode> blocksById(final JsonNode content) {
        final Map<String, JsonNode> result = new HashMap<>();
        if (content != null) {
            for (final JsonNode block : content.path("blocks")) {
                result.put(block.path("id").asText(), block);
            }
        }
        return result;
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
