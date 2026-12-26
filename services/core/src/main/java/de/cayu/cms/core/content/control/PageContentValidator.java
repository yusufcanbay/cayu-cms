package de.cayu.cms.core.content.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.common.JsonFields;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.MissingText;
import de.cayu.cms.core.extension.control.ExtensionBlocks;

/**
 * Checks page content
 * {@code {"blocks": [{"type", "id", "show": "all|normal|easy", "data": {...}, "options": {...}}]}}
 * and returns it normalized. Block data/options are checked against the component schema. A block of an
 * unknown type (e.g. from a previous theme) is only accepted if it is unchanged from the stored content.
 */
@ApplicationScoped
public class PageContentValidator {

    static final int MAX_BLOCKS = 200;
    /** Most characters of the values of a block of an extension that could not be checked (a heading, a choice, a few products). */
    static final int MAX_UNCHECKED = 20_000;
    /** Longest id of a block — the editor makes short ones ("b1a2c3"); a limit against huge requests. */
    static final int MAX_BLOCK_ID = 50;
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
        return this.validate(content, previous, views, Map.of());
    }

    /**
     * @param extensions the blocks of programs next to CaYu by their type (ExtensionBlocks) — a block of an extension not among them (it did not
     *                   answer, or the frame is off) is kept as it was, or taken with its values checked only for their shape
     */
    public JsonNode validate(final JsonNode content, final JsonNode previous, final Collection<String> views, final Map<String, ComponentSchema> extensions) {
        if (content == null || !content.isObject() || JsonFields.hasOtherKeys(content, CONTENT_KEYS)) {
            throw ApiErrors.badRequest(INVALID);
        }
        final JsonNode blocks = content.get(BlockJson.BLOCKS);
        if (blocks == null || !blocks.isArray() || blocks.size() > MAX_BLOCKS) {
            throw ApiErrors.badRequest(INVALID);
        }
        final Map<String, JsonNode> stored = this.blocksById(previous);
        return this.wrapped(this.normalized(blocks, block -> this.normalizeBlock(block, stored.get(block.get(BlockJson.ID).asString()), views, extensions)));
    }

    /**
     * The blocks of the footer (ticket #45), checked like a page's against the components of the footer — no other, and no unknown type kept.
     * {@code max}: most blocks.
     */
    public ArrayNode validateFooter(final JsonNode blocks, final Collection<String> views, final int max) {
        if (blocks == null || !blocks.isArray() || blocks.size() > max) {
            throw ApiErrors.badRequest(INVALID);
        }
        return this.normalized(blocks, block -> this.checked(block, this.componentRegistry.findInFooter(block.get(BlockJson.TYPE).asString()), views));
    }

    /** Every block checked for its shape and a unique id, then normalized by {@code normalize}. */
    private ArrayNode normalized(final JsonNode blocks, final Function<JsonNode, JsonNode> normalize) {
        final Set<String> ids = new HashSet<>();
        final ArrayNode normalized = JsonNodeFactory.instance.arrayNode();
        for (final JsonNode block : blocks) {
            this.checkStructure(block);
            final String id = block.get(BlockJson.ID).asString();
            if (!ids.add(id)) {
                throw ApiErrors.badRequest("page.content.duplicateBlockId", Map.of(BlockJson.BLOCK_ID, id));
            }
            normalized.add(normalize.apply(block));
        }
        return normalized;
    }

    private JsonNode wrapped(final ArrayNode blocks) {
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set(BlockJson.BLOCKS, blocks);
        return result;
    }

    /**
     * Required values (and image descriptions) still empty per view, only for blocks visible in that view. A block of an extension not among
     * {@code extensions} (it did not answer) lacks nothing: what it needs is not known, and the website must not wait for it.
     */
    public Map<String, List<MissingText>> missing(final JsonNode content, final Collection<String> views, final Map<String, JsonNode> mediaAltTexts,
                                                  final Map<String, ComponentSchema> extensions) {
        final Map<String, List<MissingText>> result = new HashMap<>();
        for (final String view : views) {
            final List<MissingText> missing = new ArrayList<>();
            for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
                if (!this.isVisible(block, view)) {
                    continue;
                }
                this.schemaOf(block.path(BlockJson.TYPE).asString(), extensions).ifPresent(schema -> missing.addAll(
                        this.componentValidator.missing(block.path(BlockJson.ID).asString(), schema, block.get(BlockJson.DATA), view,
                                mediaAltTexts)));
            }
            result.put(view, missing);
        }
        return result;
    }

    /** The schema of a block of CaYu or of one of the {@code extensions}. */
    private Optional<ComponentSchema> schemaOf(final String type, final Map<String, ComponentSchema> extensions) {
        return this.componentRegistry.find(type).or(() -> Optional.ofNullable(extensions.get(type)));
    }

    public boolean isVisible(final JsonNode block, final String view) {
        return BlockJson.isShownIn(block, view);
    }

    private JsonNode normalizeBlock(final JsonNode block, final JsonNode stored, final Collection<String> views,
                                    final Map<String, ComponentSchema> extensions) {
        final String id = block.get(BlockJson.ID).asString();
        final String type = block.get(BlockJson.TYPE).asString();
        final Optional<ComponentSchema> schema = this.schemaOf(type, extensions);
        if (schema.isEmpty()) {
            if (block.equals(stored)) {
                return block.deepCopy();
            }
            if (type.startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                return this.unchecked(block, id);
            }
        }
        return this.checked(block, schema, views);
    }

    /** A block of a known component, its values checked against it; an unknown component is refused. */
    private JsonNode checked(final JsonNode block, final Optional<ComponentSchema> schema, final Collection<String> views) {
        final String id = block.get(BlockJson.ID).asString();
        final String type = block.get(BlockJson.TYPE).asString();
        if (schema.isEmpty()) {
            throw ApiErrors.badRequest("block.unknownType", Map.of(BlockJson.BLOCK_ID, id, BlockJson.TYPE, type));
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put(BlockJson.TYPE, type);
        result.put(BlockJson.ID, id);
        if (block.has(BlockJson.SHOW) && !block.get(BlockJson.SHOW).asString().equals(BlockJson.SHOW_ALL)) {
            result.put(BlockJson.SHOW, block.get(BlockJson.SHOW).asString());
        }
        result.set(BlockJson.DATA, this.componentValidator.validateData(id, schema.get(), block.get(BlockJson.DATA), views));
        final ObjectNode options = this.componentValidator.validateOptions(id, schema.get(), block.get(BlockJson.OPTIONS), views);
        if (!options.isEmpty()) {
            result.set(BlockJson.OPTIONS, options);
        }
        return result;
    }

    /**
     * A block of an extension that cannot be asked now: taken (the editor saves while the shop restarts), its values only checked for their shape —
     * an object of no more than {@value #MAX_UNCHECKED} characters, no options. The next save while the extension answers checks them fully.
     */
    private JsonNode unchecked(final JsonNode block, final String id) {
        final JsonNode data = block.get(BlockJson.DATA);
        final boolean shaped = data == null || data.isObject() && data.toString().length() <= MAX_UNCHECKED;
        if (!shaped || block.has(BlockJson.OPTIONS)) {
            throw ApiErrors.badRequest("block.invalidValue", Map.of(BlockJson.BLOCK_ID, id, ErrorDto.FIELD, BlockJson.DATA));
        }
        return block.deepCopy();
    }

    private void checkStructure(final JsonNode block) {
        if (!block.isObject() || JsonFields.hasOtherKeys(block, BLOCK_KEYS)
                || !this.isNonBlankText(block.get(BlockJson.TYPE)) || !this.isNonBlankText(block.get(BlockJson.ID))
                || block.get(BlockJson.ID).asString().length() > MAX_BLOCK_ID) {
            throw ApiErrors.badRequest(INVALID);
        }
        if (block.has(BlockJson.SHOW) && !SHOW_VALUES.contains(block.get(BlockJson.SHOW).asString(null))) {
            throw ApiErrors.badRequest(INVALID);
        }
    }

    private Map<String, JsonNode> blocksById(final JsonNode content) {
        final Map<String, JsonNode> result = new HashMap<>();
        if (content != null) {
            for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
                result.put(block.path(BlockJson.ID).asString(), block);
            }
        }
        return result;
    }


    private boolean isNonBlankText(final JsonNode node) {
        return node != null && node.isString() && !node.asString().isBlank();
    }
}
