package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.JsonFields;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.MissingText;

/**
 * Checks page content
 * {@code {"blocks": [{"type", "id", "show": "all|normal|easy", "data": {...}, "options": {...}}]}}
 * and returns it normalized. Block data/options are checked against the component schema. A block of an
 * unknown type (e.g. from a previous theme) is only accepted if it is unchanged from the stored content.
 */
@ApplicationScoped
public class PageContentValidator {

    static final int MAX_BLOCKS = 200;
    private static final Set<String> CONTENT_KEYS = Set.of(BlockJson.BLOCKS);
    private static final Set<String> BLOCK_KEYS = Set.of(BlockJson.TYPE, BlockJson.ID, BlockJson.SHOW, BlockJson.DATA, BlockJson.OPTIONS);
    private static final Set<String> SHOW_VALUES = Set.of(BlockJson.SHOW_ALL, BlockJson.SHOW_NORMAL, BlockJson.SHOW_EASY);
    /** The content is not of the shape above. */
    private static final String INVALID = "page.content.invalid";

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    /**
     * @param previous stored content (may be null for new pages)
     * @param views    language views switched on for the site
     */
    public JsonNode validate(final JsonNode content, final JsonNode previous, final Collection<String> views) {
        if (content == null || !content.isObject() || JsonFields.hasOtherKeys(content, CONTENT_KEYS)) {
            throw ApiErrors.badRequest(INVALID);
        }
        final JsonNode blocks = content.get(BlockJson.BLOCKS);
        if (blocks == null || !blocks.isArray() || blocks.size() > MAX_BLOCKS) {
            throw ApiErrors.badRequest(INVALID);
        }
        final Map<String, JsonNode> stored = this.blocksById(previous);
        final Set<String> ids = new HashSet<>();
        final ArrayNode normalized = JsonNodeFactory.instance.arrayNode();
        for (final JsonNode block : blocks) {
            this.checkStructure(block);
            final String id = block.get(BlockJson.ID).asText();
            if (!ids.add(id)) {
                throw ApiErrors.badRequest("page.content.duplicateBlockId", Map.of(BlockJson.BLOCK_ID, id));
            }
            normalized.add(this.normalizeBlock(block, stored.get(id), views));
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set(BlockJson.BLOCKS, normalized);
        return result;
    }

    /** Required values (and image descriptions) still empty per view, only for blocks visible in that view. */
    public Map<String, List<MissingText>> missing(final JsonNode content, final Collection<String> views,
                                                  final Map<String, JsonNode> mediaAltTexts) {
        final Map<String, List<MissingText>> result = new HashMap<>();
        for (final String view : views) {
            final List<MissingText> missing = new ArrayList<>();
            for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
                if (!this.isVisible(block, view)) {
                    continue;
                }
                this.componentRegistry.find(block.path(BlockJson.TYPE).asText()).ifPresent(schema -> missing.addAll(
                        this.componentValidator.missing(block.path(BlockJson.ID).asText(), schema, block.get(BlockJson.DATA), view,
                                mediaAltTexts)));
            }
            result.put(view, missing);
        }
        return result;
    }

    public boolean isVisible(final JsonNode block, final String view) {
        return BlockJson.isShownIn(block, view);
    }

    private JsonNode normalizeBlock(final JsonNode block, final JsonNode stored, final Collection<String> views) {
        final String id = block.get(BlockJson.ID).asText();
        final String type = block.get(BlockJson.TYPE).asText();
        final Optional<ComponentSchema> schema = this.componentRegistry.find(type);
        if (schema.isEmpty()) {
            if (block.equals(stored)) {
                return block.deepCopy();
            }
            throw ApiErrors.badRequest("block.unknownType", Map.of(BlockJson.BLOCK_ID, id, BlockJson.TYPE, type));
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put(BlockJson.TYPE, type);
        result.put(BlockJson.ID, id);
        if (block.has(BlockJson.SHOW) && !block.get(BlockJson.SHOW).asText().equals(BlockJson.SHOW_ALL)) {
            result.put(BlockJson.SHOW, block.get(BlockJson.SHOW).asText());
        }
        result.set(BlockJson.DATA, this.componentValidator.validateData(id, schema.get(), block.get(BlockJson.DATA), views));
        final ObjectNode options = this.componentValidator.validateOptions(id, schema.get(), block.get(BlockJson.OPTIONS), views);
        if (!options.isEmpty()) {
            result.set(BlockJson.OPTIONS, options);
        }
        return result;
    }

    private void checkStructure(final JsonNode block) {
        if (!block.isObject() || JsonFields.hasOtherKeys(block, BLOCK_KEYS)
                || !this.isNonBlankText(block.get(BlockJson.TYPE)) || !this.isNonBlankText(block.get(BlockJson.ID))
                || block.get(BlockJson.ID).asText().length() > 50) {
            throw ApiErrors.badRequest(INVALID);
        }
        if (block.has(BlockJson.SHOW) && !SHOW_VALUES.contains(block.get(BlockJson.SHOW).asText(null))) {
            throw ApiErrors.badRequest(INVALID);
        }
    }

    private Map<String, JsonNode> blocksById(final JsonNode content) {
        final Map<String, JsonNode> result = new HashMap<>();
        if (content != null) {
            for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
                result.put(block.path(BlockJson.ID).asText(), block);
            }
        }
        return result;
    }


    private boolean isNonBlankText(final JsonNode node) {
        return node != null && node.isTextual() && !node.asText().isBlank();
    }
}
