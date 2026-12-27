package de.cayu.cms.core.component.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.common.Iban;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.content.control.BlockJson;

/**
 * Checks block data and options against the component schema and returns them normalized (formatted text
 * sanitized, empty values removed). Required values are not enforced here — a draft may be incomplete;
 * {@link #missing} reports what a view still needs before it can be published.
 */
@ApplicationScoped
public class ComponentValidator {

    /** The description of an image field and its "decorative" switch ({@code <field>Alt} in lists: see altOf). */
    public static final String ALT = "alt";
    public static final String DECORATIVE = "decorative";
    /** The field of a block in error messages ({@code {{field}}}, beside {@code {{blockId}}}). */
    /**
     * {@code [[…]]} in a text: a spot of a template still to be filled in (e.g. the name in the legal notice). "[[",
     * at least one character that is not "]", "]]". "Inhaber: [[Name]]" ✓ (found), "[[]]" ✗, "[Name]" ✗.
     */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\[\\[[^\\]]+]]");
    private static final Set<FieldKind> TEXT_KINDS = Set.of(FieldKind.TEXT, FieldKind.MULTILINE, FieldKind.RICHTEXT);

    private static final int DEFAULT_TEXT_LENGTH = 500;
    private static final int DEFAULT_MULTILINE_LENGTH = 5000;
    private static final int DEFAULT_RICHTEXT_LENGTH = 20000;
    private static final int DEFAULT_LIST_SIZE = 50;
    /** Longest name of an icon of the website icon set ("calendar-check"). */
    public static final int ICON_LENGTH = 40;
    /** A time as "hh:mm". */
    private static final int TIME_LENGTH = "hh:mm".length();
    /** A date as "yyyy-mm-dd" (ISO 8601). */
    private static final int DATE_LENGTH = "yyyy-mm-dd".length();
    /** An id in its usual form (RFC 9562): 32 hex digits and 4 dashes. */
    private static final int UUID_LENGTH = 36;
    private static final int MAX_POSTS = 24;

    public ObjectNode validateData(final String blockId, final ComponentSchema schema, final JsonNode data,
                                   final Collection<String> views) {
        return this.validateFields(blockId, schema.fields(), data, "", views, true);
    }

    public ObjectNode validateOptions(final String blockId, final ComponentSchema schema, final JsonNode options,
                                      final Collection<String> views) {
        return this.validateFields(blockId, schema.options(), options, "", views, false);
    }

    /**
     * Required values still empty in {@code view} (the easy-language view may use the text of its language). An image needs a description too (WCAG 1.1.1): the block's own alt
     * text or the medium's ({@code mediaAltTexts}, per medium id) — unless it is marked as decorative.
     */
    public List<MissingText> missing(final String blockId, final ComponentSchema schema, final JsonNode data,
                                     final String view, final Map<String, JsonNode> mediaAltTexts) {
        final Search search = new Search(blockId, view, mediaAltTexts, new ArrayList<>());
        this.collectMissing(search, schema.fields(), data, "");
        return search.missing();
    }

    /** What the search for missing texts carries through all fields of a block, also into its lists. */
    private record Search(String blockId, String view, Map<String, JsonNode> mediaAltTexts, List<MissingText> missing) {
    }

    /**
     * Data for rendering: every schema field present (empty ones as null), defaults filled in, formatted text
     * sanitized again (defense in depth).
     */
    public ObjectNode prepareData(final ComponentSchema schema, final JsonNode data) {
        return this.prepare(schema.fields(), data);
    }

    /** Options for rendering: defaults filled in. */
    public ObjectNode prepareOptions(final ComponentSchema schema, final JsonNode options) {
        return this.prepare(schema.options(), options);
    }

    private ObjectNode validateFields(final String blockId, final Map<String, FieldSchema> fields, final JsonNode values,
                                      final String prefix, final Collection<String> views, final boolean allowTranslatable) {
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        if (values == null || values.isNull()) {
            return result;
        }
        if (!values.isObject()) {
            throw this.invalid(blockId, prefix.isEmpty() ? BlockJson.DATA : prefix);
        }
        for (final Map.Entry<String, JsonNode> entry : values.properties()) {
            final String path = prefix + entry.getKey();
            final FieldSchema field = fields.get(entry.getKey());
            if (field == null) {
                throw ApiErrors.badRequest("block.unknownField", Map.of(BlockJson.BLOCK_ID, blockId, ErrorDto.FIELD, path));
            }
            if (field.translatable() && !allowTranslatable) {
                throw this.invalid(blockId, path);
            }
            final JsonNode value = this.validateValue(blockId, path, field, entry.getValue(), views);
            if (value != null) {
                result.set(entry.getKey(), value);
            }
        }
        return result;
    }

    /** Returns the normalized value, or null if it is empty. */
    private JsonNode validateValue(final String blockId, final String path, final FieldSchema field, final JsonNode value,
                                   final Collection<String> views) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!field.translatable()) {
            return this.validateSingle(blockId, path, field, value, views);
        }
        if (!value.isObject()) {
            throw this.invalid(blockId, path);
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        for (final Map.Entry<String, JsonNode> entry : value.properties()) {
            if (!views.contains(entry.getKey())) {
                throw ApiErrors.badRequest("block.languageNotEnabled",
                        Map.of(BlockJson.BLOCK_ID, blockId, ErrorDto.FIELD, path, "language", entry.getKey()));
            }
            final JsonNode single = this.validateSingle(blockId, path, field, entry.getValue(), views);
            if (single != null) {
                result.set(entry.getKey(), single);
            }
        }
        return result.isEmpty() ? null : result;
    }

    private JsonNode validateSingle(final String blockId, final String path, final FieldSchema field, final JsonNode value,
                                    final Collection<String> views) {
        if (value == null || value.isNull()) {
            return null;
        }
        return switch (field.kind()) {
            case TEXT -> this.text(blockId, path, value, this.limit(field, DEFAULT_TEXT_LENGTH), false);
            case MULTILINE -> this.text(blockId, path, value, this.limit(field, DEFAULT_MULTILINE_LENGTH), true);
            case RICHTEXT -> {
                final JsonNode text = this.text(blockId, path, value, this.limit(field, DEFAULT_RICHTEXT_LENGTH), true);
                if (text == null) {
                    yield null;
                }
                final String plain = RichTextSanitizer.fromPlain(text.asString());
                final String clean = RichTextSanitizer.sanitize(plain, field.headings()).strip();
                yield clean.isEmpty() ? null : StringNode.valueOf(clean);
            }
            case NUMBER -> {
                // first whether it is a number: text has no value to compare with
                if (!value.isNumber() || !allowedNumber(field, value.asDouble())) {
                    throw this.invalid(blockId, path);
                }
                yield value;
            }
            case BOOLEAN -> {
                if (!value.isBoolean()) {
                    throw this.invalid(blockId, path);
                }
                yield value;
            }
            case CHOICE -> {
                if (!field.allows(value)) {
                    throw this.invalid(blockId, path);
                }
                yield value;
            }
            case ICON -> this.matching(blockId, path, value, ICON_LENGTH, SiteIcons::exists);
            case URL -> this.matching(blockId, path, value, TextRules.URL_LENGTH, text -> Urls.isSafe(text) || Urls.isPageLink(text) || Urls.isSiteContact(text));
            case EMAIL -> this.matching(blockId, path, value, TextRules.EMAIL_LENGTH, text -> TextRules.EMAIL_PATTERN.matcher(text).matches());
            case PHONE -> this.matching(blockId, path, value, TextRules.PHONE_LENGTH, text -> TextRules.PHONE_PATTERN.matcher(text).matches());
            case IBAN -> {
                final JsonNode typed = this.matching(blockId, path, value, Iban.TYPED_LENGTH, Iban::isValid);
                if (typed == null) {
                    yield null;
                }
                yield StringNode.valueOf(Iban.normalized(typed.asString()));
            }
            case TIME -> this.matching(blockId, path, value, TIME_LENGTH, this::isTime);
            case DATE -> this.matching(blockId, path, value, DATE_LENGTH, TextRules::isDate);
            case MEDIA, FORM, TARGET, ADDRESS -> this.matching(blockId, path, value, UUID_LENGTH, TextRules::isUuid);
            case LIST -> this.list(blockId, path, field, value, views);
            case POSTS -> this.ids(blockId, path, value, MAX_POSTS);
            case CATEGORIES -> this.ids(blockId, path, value, EventDto.MAX_CATEGORIES);
        };
    }

    /** Within the limits of the field, and on one of its steps counted from the smallest value. */
    private static boolean allowedNumber(final FieldSchema field, final double number) {
        if (field.min() != null && number < field.min()) {
            return false;
        }
        if (field.max() != null && number > field.max()) {
            return false;
        }
        final int start = field.min() != null ? field.min() : 0;
        return field.step() == null || (number - start) % field.step() == 0;
    }

    /** Ids chosen (posts, categories of dates), each once, at most {@code max} — which of them still exist is decided when rendering. */
    private JsonNode ids(final String blockId, final String path, final JsonNode value, final int max) {
        if (!value.isArray() || value.size() > max) {
            throw this.invalid(blockId, path);
        }
        final ArrayNode ids = JsonNodeFactory.instance.arrayNode();
        final Set<String> seen = new HashSet<>();
        for (final JsonNode id : value) {
            if (!id.isString() || !TextRules.isUuid(id.asString()) || !seen.add(id.asString())) {
                throw this.invalid(blockId, path);
            }
            ids.add(id.asString());
        }
        return ids.isEmpty() ? null : ids;
    }

    private JsonNode text(final String blockId, final String path, final JsonNode value, final int maxLength,
                          final boolean lineBreaks) {
        if (!value.isString()) {
            throw this.invalid(blockId, path);
        }
        final String text = value.asString().replace("\r\n", "\n");
        if (text.length() > maxLength || TextRules.CONTROL_CHARACTERS.matcher(text).find() || (!lineBreaks && text.indexOf('\n') >= 0)) {
            throw this.invalid(blockId, path);
        }
        return text.isBlank() ? null : StringNode.valueOf(text);
    }

    private JsonNode matching(final String blockId, final String path, final JsonNode value, final int maxLength,
                              final java.util.function.Predicate<String> rule) {
        if (!value.isString()) {
            throw this.invalid(blockId, path);
        }
        final String text = value.asString().strip();
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() > maxLength || !rule.test(text)) {
            throw this.invalid(blockId, path);
        }
        return StringNode.valueOf(text);
    }

    private JsonNode list(final String blockId, final String path, final FieldSchema field, final JsonNode value,
                          final Collection<String> views) {
        if (!value.isArray()) {
            throw this.invalid(blockId, path);
        }
        final int max = field.max() != null ? field.max() : DEFAULT_LIST_SIZE;
        if (value.size() > max) {
            throw ApiErrors.badRequest("block.tooManyItems", Map.of(BlockJson.BLOCK_ID, blockId, ErrorDto.FIELD, path));
        }
        final ArrayNode result = JsonNodeFactory.instance.arrayNode();
        for (int index = 0; index < value.size(); index++) {
            result.add(this.validateFields(blockId, field.fields(), value.get(index), path + "[" + index + "].", views, true));
        }
        return result;
    }

    private void collectMissing(final Search search, final Map<String, FieldSchema> fields, final JsonNode values, final String prefix) {
        for (final Map.Entry<String, FieldSchema> entry : fields.entrySet()) {
            final String path = prefix + entry.getKey();
            final FieldSchema field = entry.getValue();
            // depends on another field that has another value: not shown, so not needed
            if (!field.appliesWith(values, fields)) {
                continue;
            }
            final JsonNode value = values != null ? values.get(entry.getKey()) : null;
            if (field.kind() == FieldKind.LIST) {
                this.collectMissingInList(search, field, value, path);
            } else if (this.isMissingIn(search, fields, field, values, value)) {
                search.missing().add(new MissingText(search.blockId(), path));
            }
        }
    }

    /** A list with too few entries counts as missing itself; each entry is searched like a block of its own. */
    private void collectMissingInList(final Search search, final FieldSchema field, final JsonNode value, final String path) {
        final int size;
        if (value != null && value.isArray()) {
            size = value.size();
        } else {
            size = 0;
        }
        if ((field.required() && size == 0) || (field.min() != null && size < field.min())) {
            search.missing().add(new MissingText(search.blockId(), path));
        }
        for (int index = 0; index < size; index++) {
            this.collectMissing(search, field.fields(), value.get(index), path + "[" + index + "].");
        }
    }

    /** A required field not filled in, an image without a description, or a text with a placeholder still in it. */
    private boolean isMissingIn(final Search search, final Map<String, FieldSchema> fields, final FieldSchema field, final JsonNode values,
                                final JsonNode value) {
        if (field.required() && this.isMissing(field, value, search.view())) {
            return true;
        }
        return this.needsDescription(fields, field, values, value, search.view(), search.mediaAltTexts()) || this.hasPlaceholder(field, value, search.view());
    }

    /**
     * A chosen image of a component with an "alt" field, without own or medium alt text, not decorative. An unknown
     * medium is not counted — the website leaves it out anyway.
     */
    private boolean needsDescription(final Map<String, FieldSchema> fields, final FieldSchema field, final JsonNode values,
                                     final JsonNode value, final String view, final Map<String, JsonNode> mediaAltTexts) {
        final FieldSchema alt = fields.get(ALT);
        if (field.kind() != FieldKind.MEDIA || field.mediaKind() != MediaKind.IMAGE || alt == null
                || value == null || !value.isString() || !mediaAltTexts.containsKey(value.asString())
                || values.path(DECORATIVE).asBoolean(false)) {
            return false;
        }
        return this.isMissing(alt, values.get(ALT), view) && this.isMissing(alt, mediaAltTexts.get(value.asString()), view);
    }

    /** A text shown in this view that still contains a {@code [[…]]} placeholder counts as not filled in. */
    private boolean hasPlaceholder(final FieldSchema field, final JsonNode value, final String view) {
        if (!TEXT_KINDS.contains(field.kind()) || value == null || value.isNull()) {
            return false;
        }
        JsonNode text = value;
        if (field.translatable()) {
            text = value.get(view);
            if ((text == null || text.asString().isBlank()) && Languages.isEasy(view)) {
                text = value.get(Languages.base(view));
            }
        }
        return text != null && text.isString() && PLACEHOLDER.matcher(text.asString()).find();
    }

    /** Empty in this view (the easy-language view may use the text of its language). */
    private boolean isMissing(final FieldSchema field, final JsonNode value, final String view) {
        if (value == null || value.isNull()) {
            return true;
        }
        if (!field.translatable()) {
            return value.isString() && value.asString().isBlank();
        }
        final JsonNode own = value.get(view);
        if (own != null && own.isString() && !own.asString().isBlank()) {
            return false;
        }
        final JsonNode base = Languages.isEasy(view) ? value.get(Languages.base(view)) : null;
        return base == null || !base.isString() || base.asString().isBlank();
    }

    private ObjectNode prepare(final Map<String, FieldSchema> fields, final JsonNode values) {
        final ObjectNode result;
        if (values != null && values.isObject()) {
            result = ((ObjectNode) values).deepCopy();
        } else {
            result = JsonNodeFactory.instance.objectNode();
        }
        fields.forEach((name, field) -> {
            final JsonNode value = result.get(name);
            if ((value == null || value.isNull()) && field.defaultValue() != null) {
                result.set(name, field.defaultValue().deepCopy());
            } else if (value == null) {
                // every schema field exists (as null), so templates can test it without "not found" errors
                result.putNull(name);
            } else if (field.kind() == FieldKind.RICHTEXT) {
                result.set(name, this.sanitizeAll(value, field.headings()));
            } else if (field.kind() == FieldKind.LIST && value.isArray()) {
                final ArrayNode items = JsonNodeFactory.instance.arrayNode();
                value.forEach(item -> items.add(this.prepare(field.fields(), item)));
                result.set(name, items);
            }
        });
        return result;
    }

    private JsonNode sanitizeAll(final JsonNode value, final boolean headings) {
        if (value.isString()) {
            // values saved as plain text (the field was multi-line text before) keep their paragraphs
            final String plain = RichTextSanitizer.fromPlain(value.asString());
            return StringNode.valueOf(RichTextSanitizer.sanitize(plain, headings));
        }
        if (value.isObject()) {
            final ObjectNode result = JsonNodeFactory.instance.objectNode();
            value.properties().forEach(entry -> result.set(entry.getKey(), this.sanitizeAll(entry.getValue(), headings)));
            return result;
        }
        return JsonNodeFactory.instance.nullNode();
    }

    private int limit(final FieldSchema field, final int fallback) {
        return field.maxLength() != null ? field.maxLength() : fallback;
    }

    /** A time of day as hh:mm (at most 5 characters): "08:30" ✓, "8:30" ✗ (two digits), "24:00" ✗, "12:60" ✗. */
    private boolean isTime(final String text) {
        try {
            LocalTime.parse(text);
            return true;
        } catch (final DateTimeParseException _) {
            // not a time: the value is invalid, the editor is told so
            return false;
        }
    }


    private RuntimeException invalid(final String blockId, final String path) {
        return ApiErrors.badRequest("block.invalidValue", Map.of(BlockJson.BLOCK_ID, blockId, ErrorDto.FIELD, path));
    }
}
