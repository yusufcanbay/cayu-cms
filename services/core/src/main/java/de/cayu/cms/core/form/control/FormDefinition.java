package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.JsonFields;
import de.cayu.cms.core.component.control.RichTextSanitizer;
import org.jsoup.Jsoup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Checks and normalizes a form definition:
 * <pre>
 * {"steps": [{"id": "s1", "title": {"de": "Ihre Angaben"},
 *             "fields": [{"id": "name", "type": "text", "label": {"de": "Name"}, "required": true, "maxLength": 200,
 *                         "autocomplete": "name", "hint": {"de": "<p>…</p>"},
 *                         "options": [{"value": "a", "label": {...}}],
 *                         "condition": {"field": "topic", "type": "equals", "value": "a"}}]}],
 *  "consentPageId": "…", "submitLabel": {...}, "successMessage": {...}}
 * </pre>
 * A form has one or more steps (the website shows them one after another). The older shape {@code {"fields": [...]}}
 * is read as one step. A {@code note} is formatted text in the form (sanitized like page texts), no input; every
 * other field may have a formatted {@code hint} below its label (the label stays short plain text); a checkbox
 * may link a page ({@code linkPageId}, {@code linkLabel}). A field with a {@code condition} is only shown —
 * and only required — while an earlier field's answer fits: {@code equals}/{@code in} (choices), {@code filled}/
 * {@code empty} (any answer; a checkbox is filled when ticked). Field ids become the names of the HTML inputs, so
 * they are restricted; texts are plain text per view.
 */
public final class FormDefinition {

    public static final Set<String> TYPES = Set.of("text", "email", "phone", "textarea", "select", "checkbox", "date", "number",
            "note");
    public static final Set<String> CONDITIONS = Set.of("equals", "in", "filled", "empty");
    /** Purposes from HTML autocomplete (WCAG 1.3.5) that small websites need. */
    public static final Set<String> AUTOCOMPLETE = Set.of("name", "given-name", "family-name", "email", "tel",
            "street-address", "postal-code", "address-level2", "organization", "bday");
    /** Names the endpoint uses itself — never field ids. */
    public static final Set<String> RESERVED = Set.of("website", "view", "consent");
    static final int MAX_FIELDS = 30;
    static final int MAX_STEPS = 10;
    static final int MAX_OPTIONS = 30;
    static final int MAX_TEXT = 10000;
    /**
     * Id of a field (the name in the mail and the webhook): a small letter, then up to 30 small letters, digits or "-".
     * "e-mail" ✓, "anliegen2" ✓, "2te" ✗ (digit first), "E-Mail" ✗, "e mail" ✗.
     */
    private static final Pattern FIELD_ID = Pattern.compile("^[a-z][a-z0-9-]{0,30}$");
    /** Value of an option (what is sent), and id of a step: 1 to 40 small letters, digits or "-". "termin" ✓, "Termin" ✗. */
    private static final Pattern OPTION_VALUE = Pattern.compile("^[a-z0-9-]{1,40}$");
    private static final Pattern STEP_ID = OPTION_VALUE;
    private static final Set<String> KEYS = Set.of("steps", "fields", "consentPageId", "submitLabel", "successMessage");
    private static final Set<String> STEP_KEYS = Set.of("id", "title", "fields");
    private static final Set<String> FIELD_KEYS = Set.of("id", "type", "label", "required", "maxLength", "autocomplete", "options",
            "condition", "linkPageId", "linkLabel", "hint");
    private static final int NOTE_LENGTH = 3000;
    private static final int HINT_LENGTH = 1000;
    private static final Set<String> CONDITION_KEYS = Set.of("field", "type", "value", "values");

    private FormDefinition() {
    }

    public static ObjectNode validate(final JsonNode definition, final Collection<String> views) {
        if (definition == null || !definition.isObject() || JsonFields.hasOtherKeys(definition, KEYS)) {
            throw invalid("definition");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        final JsonNode steps = steps(definition);
        if (steps == null || !steps.isArray() || steps.isEmpty() || steps.size() > MAX_STEPS) {
            throw invalid("steps");
        }
        final ArrayNode normalizedSteps = result.putArray("steps");
        final Set<String> stepIds = new HashSet<>();
        // conditions may only look back: at fields of this step above, and of the steps before
        final Map<String, ObjectNode> earlier = new LinkedHashMap<>();
        int count = 0;
        for (final JsonNode step : steps) {
            if (!step.isObject() || JsonFields.hasOtherKeys(step, STEP_KEYS)) {
                throw invalid("step");
            }
            final String stepId = step.path("id").asText("s" + (normalizedSteps.size() + 1));
            if (!STEP_ID.matcher(stepId).matches() || !stepIds.add(stepId)) {
                throw invalid("stepId");
            }
            final ObjectNode normalizedStep = normalizedSteps.addObject().put("id", stepId);
            putTexts(normalizedStep, "title", step.get("title"), views, 120);
            final JsonNode fields = step.get("fields");
            if (fields == null || !fields.isArray() || fields.isEmpty()) {
                throw invalid("fields");
            }
            count += fields.size();
            if (count > MAX_FIELDS) {
                throw invalid("fields");
            }
            final ArrayNode normalized = normalizedStep.putArray("fields");
            for (final JsonNode field : fields) {
                final ObjectNode checked = field(field, views, earlier);
                normalized.add(checked);
                earlier.put(checked.get("id").asText(), checked);
            }
        }
        if (earlier.values().stream().allMatch(field -> "note".equals(field.get("type").asText()))) {
            throw invalid("fields");
        }
        if (definition.hasNonNull("consentPageId")) {
            try {
                result.put("consentPageId", UUID.fromString(definition.get("consentPageId").asText()).toString());
            } catch (final IllegalArgumentException _) {
                throw invalid("consentPageId");
            }
        }
        putTexts(result, "submitLabel", definition.get("submitLabel"), views, 60);
        putTexts(result, "successMessage", definition.get("successMessage"), views, 500);
        return result;
    }

    /** The steps, or the older shape (only fields) as one step. */
    private static JsonNode steps(final JsonNode definition) {
        if (definition.has("steps")) {
            return definition.has("fields") ? null : definition.get("steps");
        }
        final JsonNode fields = definition.get("fields");
        if (fields == null) {
            return null;
        }
        final ArrayNode steps = JsonNodeFactory.instance.arrayNode();
        steps.addObject().put("id", "s1").set("fields", fields);
        return steps;
    }

    private static ObjectNode field(final JsonNode field, final Collection<String> views, final Map<String, ObjectNode> earlier) {
        if (!field.isObject() || JsonFields.hasOtherKeys(field, FIELD_KEYS)) {
            throw invalid("field");
        }
        final String id = field.path("id").asText("");
        if (!FIELD_ID.matcher(id).matches() || RESERVED.contains(id) || earlier.containsKey(id)) {
            throw invalid("fieldId");
        }
        final String type = field.path("type").asText("");
        if (!TYPES.contains(type)) {
            throw invalid("fieldType");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put("id", id);
        result.put("type", type);
        if (type.equals("note")) {
            putRichTexts(result, "label", field.get("label"), views, NOTE_LENGTH);
        } else {
            putTexts(result, "label", field.get("label"), views, 200);
        }
        if (!result.has("label")) {
            throw invalid("fieldLabel");
        }
        if (field.hasNonNull("condition")) {
            result.set("condition", condition(field.get("condition"), earlier));
        }
        if (type.equals("note")) {
            // text in the form, nothing to fill in
            return result;
        }
        result.put("required", field.path("required").asBoolean(false));
        putRichTexts(result, "hint", field.get("hint"), views, HINT_LENGTH);
        if (field.hasNonNull("linkPageId") || field.hasNonNull("linkLabel")) {
            // a checkbox may link a page of the website, e.g. the terms of participation
            if (!type.equals("checkbox") || !field.hasNonNull("linkPageId")) {
                throw invalid("link");
            }
            try {
                result.put("linkPageId", UUID.fromString(field.get("linkPageId").asText()).toString());
            } catch (final IllegalArgumentException _) {
                throw invalid("link");
            }
            putTexts(result, "linkLabel", field.get("linkLabel"), views, 80);
        }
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

    /** A condition on an earlier field, checked against what that field can answer. */
    private static ObjectNode condition(final JsonNode condition, final Map<String, ObjectNode> earlier) {
        if (!condition.isObject() || JsonFields.hasOtherKeys(condition, CONDITION_KEYS)) {
            throw invalid("condition");
        }
        final ObjectNode trigger = earlier.get(condition.path("field").asText(""));
        final String type = condition.path("type").asText("");
        if (trigger == null || "note".equals(trigger.get("type").asText()) || !CONDITIONS.contains(type)) {
            throw invalid("condition");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode()
                .put("field", trigger.get("id").asText())
                .put("type", type);
        final boolean choice = "select".equals(trigger.get("type").asText());
        if (type.equals("equals")) {
            final String value = condition.path("value").asText("");
            if (!choice || !isOption(trigger, value)) {
                throw invalid("condition");
            }
            result.put("value", value);
        } else if (type.equals("in")) {
            final JsonNode values = condition.get("values");
            if (!choice || values == null || !values.isArray() || values.isEmpty()) {
                throw invalid("condition");
            }
            final ArrayNode normalized = result.putArray("values");
            for (final JsonNode value : values) {
                if (!isOption(trigger, value.asText())) {
                    throw invalid("condition");
                }
                normalized.add(value.asText());
            }
        }
        return result;
    }

    private static boolean isOption(final JsonNode field, final String value) {
        for (final JsonNode option : field.path("options")) {
            if (option.path("value").asText().equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** The steps of a stored definition (the older shape {@code {"fields": [...]}} as one step). */
    public static List<JsonNode> stepsOf(final JsonNode definition) {
        final List<JsonNode> steps = new ArrayList<>();
        final JsonNode found = steps(definition);
        if (found != null) {
            found.forEach(steps::add);
        }
        return steps;
    }

    /** All fields of all steps, in order (also of the older shape {@code {"fields": [...]}}). */
    public static List<JsonNode> fields(final JsonNode definition) {
        final List<JsonNode> fields = new ArrayList<>();
        if (definition.has("steps")) {
            definition.get("steps").forEach(step -> step.path("fields").forEach(fields::add));
        } else {
            definition.path("fields").forEach(fields::add);
        }
        return fields;
    }

    /**
     * Ids of the fields shown for these answers: without a condition always, with one when its field is shown and
     * its answer fits. A hidden field counts as unanswered, so what depends on it is hidden too.
     */
    public static Set<String> visible(final JsonNode definition, final Function<String, String> answers) {
        final Set<String> visible = new HashSet<>();
        for (final JsonNode field : fields(definition)) {
            final JsonNode condition = field.get("condition");
            if (condition == null || matches(condition, visible.contains(condition.path("field").asText())
                    ? answers.apply(condition.path("field").asText()) : "")) {
                visible.add(field.path("id").asText());
            }
        }
        return visible;
    }

    private static boolean matches(final JsonNode condition, final String answer) {
        final String value = answer == null ? "" : answer;
        return switch (condition.path("type").asText()) {
            case "equals" -> value.equals(condition.path("value").asText());
            case "in" -> {
                for (final JsonNode option : condition.path("values")) {
                    if (option.asText().equals(value)) {
                        yield true;
                    }
                }
                yield false;
            }
            case "filled" -> !value.isEmpty();
            case "empty" -> value.isEmpty();
            default -> false;
        };
    }

    /** Formatted texts per view (note, hint): sanitized like the texts of pages; empty ones are dropped. */
    private static void putRichTexts(final ObjectNode target, final String name, final JsonNode texts,
                                     final Collection<String> views, final int maxLength) {
        putPerView(target, name, texts, views, text -> richText(text, name, maxLength));
    }

    /** Plain texts per view; empty ones are dropped. No line breaks, no control characters. */
    private static void putTexts(final ObjectNode target, final String name, final JsonNode texts,
                                 final Collection<String> views, final int maxLength) {
        putPerView(target, name, texts, views, text -> plainText(text, name, maxLength));
    }

    /** Texts per view, each made safe by {@code cleaned} (empty = dropped); nothing is set if none remains. */
    private static void putPerView(final ObjectNode target, final String name, final JsonNode texts,
                                   final Collection<String> views, final UnaryOperator<String> cleaned) {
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
            final String text = cleaned.apply(entry.getValue().asText());
            if (!text.isEmpty()) {
                result.put(entry.getKey(), text);
            }
        }
        if (!result.isEmpty()) {
            target.set(name, result);
        }
    }

    private static String richText(final String text, final String name, final int maxLength) {
        final String html = RichTextSanitizer.sanitize(text).strip();
        if (html.length() > maxLength) {
            throw invalid(name);
        }
        // only tags, no text ("<p><br></p>"): nothing was written
        return Jsoup.parseBodyFragment(html).text().isBlank() ? "" : html;
    }

    private static String plainText(final String text, final String name, final int maxLength) {
        final String plain = text.strip();
        if (plain.length() > maxLength || plain.chars().anyMatch(character -> character < 0x20 || character == 0x7F)) {
            throw invalid(name);
        }
        return plain;
    }


    private static RuntimeException invalid(final String what) {
        return ApiErrors.badRequest("form.invalid", Map.of("field", what));
    }
}
