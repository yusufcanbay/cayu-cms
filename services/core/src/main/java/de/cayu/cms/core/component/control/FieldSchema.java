package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

/**
 * One field of a component.
 *
 * @param translatable value is {@code {"de": ..., "en": ...}} per language view
 * @param required     needed before a view can be published (a draft may be incomplete)
 * @param maxLength    texts: maximum characters
 * @param min          number: smallest value; list: fewest items (checked on publish)
 * @param max          number: largest value; list: most items
 * @param step         number: only min, min + step, … are allowed (the side panel shows a slider)
 * @param choices      choice: allowed values
 * @param fields       list: fields of one item
 * @param defaultValue used for rendering when the field is empty (design options)
 * @param initial      stored in a new block — unlike {@code defaultValue}, blocks made before keep their empty field (and its default)
 * @param accept       media: images (default), videos, subtitles or a map picture
 * @param internal     set by the editor itself (e.g. coordinates of a map), not shown as a field in the side panel
 * @param headings     formatted text: may contain subheadings (long texts like a CV); the website gives them the level
 *                     below the block's heading
 * @param when         shown (and required) only while another field of the same level has a value — e.g. the category only when the
 *                     products come from a category
 * @param searchable   choice: many entries — the editor offers a field to search in instead of a long list
 * @param label        the name of the field per language, given by a program next to CaYu (CaYu's own fields have theirs in the texts of the admin)
 */
@JsonIgnoreProperties(ignoreUnknown = false)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldSchema(
        FieldKind kind,
        Boolean translatable,
        Boolean required,
        Integer maxLength,
        Integer min,
        Integer max,
        Integer step,
        List<JsonNode> choices,
        Map<String, FieldSchema> fields,
        @JsonProperty("default") JsonNode defaultValue,
        JsonNode initial,
        MediaKind accept,
        Boolean internal,
        Boolean headings,
        When when,
        Boolean searchable,
        Map<String, String> label
) {

    /** A flag left out of a schema is off — Jackson 3 refuses a missing {@code boolean}, so the flags are {@code Boolean} and never null after this. */
    public FieldSchema {
        translatable = Boolean.TRUE.equals(translatable);
        required = Boolean.TRUE.equals(required);
        internal = Boolean.TRUE.equals(internal);
        headings = Boolean.TRUE.equals(headings);
        searchable = Boolean.TRUE.equals(searchable);
    }

    /** A field of this kind and nothing more — for values that are no fields of a component but are resolved like them. */
    public static FieldSchema of(final FieldKind kind) {
        return new FieldSchema(kind, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** The field and value another field depends on: {@code {"field": "mode", "is": "category"}}. */
    public record When(String field, JsonNode is) {
    }

    /** Key of a choice given with its label per language: {@code {"value": "torten", "label": {"de": "Torten"}}}. */
    public static final String CHOICE_VALUE = "value";
    public static final String CHOICE_LABEL = "label";

    /** Whether {@code value} is one of the choices — a plain one, or the value of one with a label. */
    public boolean allows(final JsonNode value) {
        for (final JsonNode choice : this.choices) {
            final JsonNode own = choice.isObject() ? choice.get(CHOICE_VALUE) : choice;
            if (value.equals(own)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the field counts beside these values of its level: always, or while the field it depends on has the value named. */
    public boolean appliesWith(final JsonNode siblings, final Map<String, FieldSchema> level) {
        if (this.when == null) {
            return true;
        }
        JsonNode value = null;
        if (siblings != null) {
            value = siblings.get(this.when.field());
        }
        // nothing chosen yet: the field depended on shows its default, so that counts (a new block stores none)
        if (value == null && level.get(this.when.field()) != null) {
            value = level.get(this.when.field()).defaultValue();
        }
        return this.when.is().equals(value);
    }

    /** Media kind of a media field (images unless the schema says otherwise). */
    public MediaKind mediaKind() {
        return this.accept != null ? this.accept : MediaKind.IMAGE;
    }
}
