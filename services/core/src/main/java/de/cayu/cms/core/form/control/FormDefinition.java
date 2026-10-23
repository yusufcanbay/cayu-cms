package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Checks and normalizes a form definition:
 * <pre>
 * {"fields": [{"id": "name", "type": "text", "label": {"de": "Name"}, "required": true, "maxLength": 200,
 *              "autocomplete": "name", "options": [{"value": "a", "label": {...}}]}],
 *  "consentPageId": "…", "submitLabel": {...}, "successMessage": {...}}
 * </pre>
 * Field ids become the names of the HTML inputs, so they are restricted; texts are plain text per view.
 */
public final class FormDefinition {

    public static final Set<String> TYPES = Set.of("text", "email", "phone", "textarea", "select", "checkbox", "date", "number");
    /** Purposes from HTML autocomplete (WCAG 1.3.5) that small websites need. */
    public static final Set<String> AUTOCOMPLETE = Set.of("name", "given-name", "family-name", "email", "tel",
            "street-address", "postal-code", "address-level2", "organization", "bday");
    /** Names the endpoint uses itself — never field ids. */
    public static final Set<String> RESERVED = Set.of("website", "view", "consent");
    static final int MAX_FIELDS = 30;
    static final int MAX_OPTIONS = 30;
    static final int MAX_TEXT = 10000;
    private static final Pattern FIELD_ID = Pattern.compile("^[a-z][a-z0-9-]{0,30}$");
    private static final Pattern OPTION_VALUE = Pattern.compile("^[a-z0-9-]{1,40}$");
    private static final Set<String> KEYS = Set.of("fields", "consentPageId", "submitLabel", "successMessage");
    private static final Set<String> FIELD_KEYS = Set.of("id", "type", "label", "required", "maxLength", "autocomplete", "options");

    private FormDefinition() {
    }

    public static ObjectNode validate(final JsonNode definition, final Collection<String> views) {
        if (definition == null || !definition.isObject() || !onlyKeys(definition, KEYS)) {
            throw invalid("definition");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        final JsonNode fields = definition.get("fields");
        if (fields == null || !fields.isArray() || fields.isEmpty() || fields.size() > MAX_FIELDS) {
            throw invalid("fields");
        }
        final ArrayNode normalized = result.putArray("fields");
        final Set<String> ids = new HashSet<>();
        for (final JsonNode field : fields) {
            normalized.add(field(field, views, ids));
        }
        if (definition.hasNonNull("consentPageId")) {
            try {
                result.put("consentPageId", UUID.fromString(definition.get("consentPageId").asText()).toString());
            } catch (final IllegalArgumentException e) {
                throw invalid("consentPageId");
            }
        }
        putTexts(result, "submitLabel", definition.get("submitLabel"), views, 60);
        putTexts(result, "successMessage", definition.get("successMessage"), views, 500);
        return result;
    }

    private static ObjectNode field(final JsonNode field, final Collection<String> views, final Set<String> ids) {
        if (!field.isObject() || !onlyKeys(field, FIELD_KEYS)) {
            throw invalid("field");
        }
        final String id = field.path("id").asText("");
        if (!FIELD_ID.matcher(id).matches() || RESERVED.contains(id) || !ids.add(id)) {
            throw invalid("fieldId");
        }
        final String type = field.path("type").asText("");
        if (!TYPES.contains(type)) {
            throw invalid("fieldType");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put("id", id);
        result.put("type", type);
        putTexts(result, "label", field.get("label"), views, 200);
        if (!result.has("label")) {
            throw invalid("fieldLabel");
        }
        result.put("required", field.path("required").asBoolean(false));
        if (type.equals("text") || type.equals("textarea")) {
            final int fallback = type.equals("textarea") ? 5000 : 200;
            final int maxLength = field.path("maxLength").asInt(fallback);
            if (maxLength < 1 || maxLength > MAX_TEXT) {
                throw invalid("maxLength");
            }
            result.put("maxLength", maxLength);
        }
        if (field.hasNonNull("autocomplete")) {
            final String autocomplete = field.get("autocomplete").asText();
            if (!AUTOCOMPLETE.contains(autocomplete)) {
                throw invalid("autocomplete");
            }
            result.put("autocomplete", autocomplete);
        }
        if (type.equals("select")) {
            final JsonNode options = field.get("options");
            if (options == null || !options.isArray() || options.isEmpty() || options.size() > MAX_OPTIONS) {
                throw invalid("options");
            }
            final ArrayNode normalized = result.putArray("options");
            final Set<String> values = new HashSet<>();
            for (final JsonNode option : options) {
                final String value = option.path("value").asText("");
                if (!OPTION_VALUE.matcher(value).matches() || !values.add(value)) {
                    throw invalid("optionValue");
                }
                final ObjectNode normalizedOption = normalized.addObject().put("value", value);
                putTexts(normalizedOption, "label", option.get("label"), views, 200);
                if (!normalizedOption.has("label")) {
                    throw invalid("optionLabel");
                }
            }
        }
        return result;
    }

    /** Plain texts per view; empty ones are dropped. No line breaks, no control characters. */
    private static void putTexts(final ObjectNode target, final String name, final JsonNode texts,
                                 final Collection<String> views, final int maxLength) {
        if (texts == null || texts.isNull()) {
            return;
        }
        if (!texts.isObject()) {
            throw invalid(name);
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        for (final Map.Entry<String, JsonNode> entry : texts.properties()) {
            if (!views.contains(entry.getKey()) || !entry.getValue().isTextual()) {
                throw invalid(name);
            }
            final String text = entry.getValue().asText().strip();
            if (text.length() > maxLength || text.chars().anyMatch(c -> c < 0x20 || c == 0x7F)) {
                throw invalid(name);
            }
            if (!text.isEmpty()) {
                result.put(entry.getKey(), text);
            }
        }
        if (!result.isEmpty()) {
            target.set(name, result);
        }
    }

    private static boolean onlyKeys(final JsonNode node, final Set<String> allowed) {
        for (final Map.Entry<String, JsonNode> entry : node.properties()) {
            if (!allowed.contains(entry.getKey())) {
                return false;
            }
        }
        return true;
    }

    private static RuntimeException invalid(final String what) {
        return ApiErrors.badRequest("form.invalid", Map.of("field", what));
    }
}
