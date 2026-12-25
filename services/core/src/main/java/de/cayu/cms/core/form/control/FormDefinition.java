package de.cayu.cms.core.form.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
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

import org.jsoup.Jsoup;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.common.JsonFields;
import de.cayu.cms.core.component.control.RichTextSanitizer;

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
 * they are restricted; texts are plain text per view. The {@code consent} to the privacy policy is a checkbox with the id {@code consent} (so at
 * most one), always required, never hidden by a condition and no condition looks at it; its label may stay empty (the website then says
 * the usual sentence with the link to {@code consentPageId}).
 */
public final class FormDefinition {

    public static final Set<String> TYPES = Set.of(FormJson.TYPE_TEXT, FormJson.TYPE_EMAIL, FormJson.TYPE_PHONE, FormJson.TYPE_TEXTAREA,
            FormJson.TYPE_SELECT, FormJson.TYPE_CHECKBOX, FormJson.TYPE_DATE, FormJson.TYPE_NUMBER, FormJson.TYPE_NOTE, FormJson.TYPE_CONSENT);
    public static final Set<String> CONDITIONS = Set.of(FormJson.CONDITION_EQUALS, FormJson.CONDITION_IN, FormJson.CONDITION_FILLED,
            FormJson.CONDITION_EMPTY);
    /** Purposes from HTML autocomplete (WCAG 1.3.5) that small websites need. */
    public static final Set<String> AUTOCOMPLETE = Set.of("name", "given-name", "family-name", "email", "tel",
            "street-address", "postal-code", "address-level2", "organization", "bday");
    /** Names the endpoint uses itself (the form block sends them as inputs) — never field ids. */
    public static final Set<String> RESERVED = Set.of(FormSubmissionService.HONEYPOT, FormSubmissionService.VIEW, FormSubmissionService.TARGET);
    /** The script of the website reads {@code form.elements}: a field of this name would hide it, and conditions and steps would stop working. */
    private static final String FORM_ELEMENTS = "elements";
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
    private static final Set<String> KEYS = Set.of(FormJson.STEPS, FormJson.FIELDS, FormJson.CONSENT_PAGE_ID, FormJson.SUBMIT_LABEL,
            FormJson.SUCCESS_MESSAGE);
    private static final Set<String> STEP_KEYS = Set.of(FormJson.ID, FormJson.TITLE, FormJson.FIELDS);
    private static final Set<String> FIELD_KEYS = Set.of(FormJson.ID, FormJson.TYPE, FormJson.LABEL, FormJson.REQUIRED, FormJson.MAX_LENGTH,
            FormJson.AUTOCOMPLETE, FormJson.OPTIONS, FormJson.CONDITION, FormJson.LINK_PAGE_ID, FormJson.LINK_LABEL, FormJson.HINT);
    static final int NOTE_LENGTH = 3000;
    private static final int HINT_LENGTH = 1000;
    /** Longest step title per language — a short heading above the step. */
    private static final int STEP_TITLE_LENGTH = 120;
    /** Longest text of the send button per language — must fit on one button. */
    private static final int SUBMIT_LABEL_LENGTH = 60;
    /** Longest thank-you message after sending per language — a few sentences. */
    private static final int SUCCESS_MESSAGE_LENGTH = 500;
    /** Longest label of a field or an option per language. */
    static final int LABEL_LENGTH = 200;
    /** Longest link text in a consent field per language — a few words inside the sentence. */
    private static final int LINK_LABEL_LENGTH = 80;
    /** Answer length of a single-line text field when the form sets none. */
    static final int DEFAULT_TEXT_LENGTH = 200;
    /** Answer length of a multi-line text field when the form sets none — room for a longer message. */
    static final int DEFAULT_TEXTAREA_LENGTH = 5000;
    /** The space — the first character that is no control character; all below it are (NUL, tab, line breaks …). */
    private static final int SPACE = 0x20;
    /** DEL — the one control character above the space. */
    private static final int DELETE = 0x7F;
    private static final Set<String> CONDITION_KEYS = Set.of(FormJson.CONDITION_FIELD, FormJson.TYPE, FormJson.VALUE, FormJson.VALUES);
    /** Names of wrong parts in the error message that are no key of the definition. */
    private static final String INVALID_LINK = "link";
    private static final String INVALID_FIELD_ID = "fieldId";
    /** The wrong part in the error message ({@code {{field}}}). */

    private FormDefinition() {
    }

    public static ObjectNode validate(final JsonNode definition, final Collection<String> views) {
        if (definition == null || !definition.isObject() || JsonFields.hasOtherKeys(definition, KEYS)) {
            throw invalid("definition");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        final JsonNode steps = steps(definition);
        if (steps == null || !steps.isArray() || steps.isEmpty() || steps.size() > MAX_STEPS) {
            throw invalid(FormJson.STEPS);
        }
        final ArrayNode normalizedSteps = result.putArray(FormJson.STEPS);
        final Set<String> stepIds = new HashSet<>();
        // conditions may only look back: at fields of this step above, and of the steps before
        final Map<String, ObjectNode> earlier = new LinkedHashMap<>();
        int count = 0;
        for (final JsonNode step : steps) {
            if (!step.isObject() || JsonFields.hasOtherKeys(step, STEP_KEYS)) {
                throw invalid("step");
            }
            final String stepId = step.path(FormJson.ID).asString("s" + (normalizedSteps.size() + 1));
            if (!STEP_ID.matcher(stepId).matches() || !stepIds.add(stepId)) {
                throw invalid("stepId");
            }
            final ObjectNode normalizedStep = normalizedSteps.addObject().put(FormJson.ID, stepId);
            putTexts(normalizedStep, FormJson.TITLE, step.get(FormJson.TITLE), views, STEP_TITLE_LENGTH);
            final JsonNode fields = step.get(FormJson.FIELDS);
            if (fields == null || !fields.isArray() || fields.isEmpty()) {
                throw invalid(FormJson.FIELDS);
            }
            count += fields.size();
            if (count > MAX_FIELDS) {
                throw invalid(FormJson.FIELDS);
            }
            final ArrayNode normalized = normalizedStep.putArray(FormJson.FIELDS);
            for (final JsonNode field : fields) {
                final ObjectNode checked = field(field, views, earlier);
                normalized.add(checked);
                earlier.put(checked.get(FormJson.ID).asString(), checked);
            }
        }
        if (earlier.values().stream().allMatch(field -> FormJson.TYPE_NOTE.equals(field.get(FormJson.TYPE).asString()))) {
            throw invalid(FormJson.FIELDS);
        }
        if (definition.hasNonNull(FormJson.CONSENT_PAGE_ID)) {
            try {
                result.put(FormJson.CONSENT_PAGE_ID, UUID.fromString(definition.get(FormJson.CONSENT_PAGE_ID).asString()).toString());
            } catch (final IllegalArgumentException _) {
                throw invalid(FormJson.CONSENT_PAGE_ID);
            }
        }
        putTexts(result, FormJson.SUBMIT_LABEL, definition.get(FormJson.SUBMIT_LABEL), views, SUBMIT_LABEL_LENGTH);
        putTexts(result, FormJson.SUCCESS_MESSAGE, definition.get(FormJson.SUCCESS_MESSAGE), views, SUCCESS_MESSAGE_LENGTH);
        return result;
    }

    /** The steps, or the older shape (only fields) as one step. */
    private static JsonNode steps(final JsonNode definition) {
        if (definition.has(FormJson.STEPS)) {
            return definition.has(FormJson.FIELDS) ? null : definition.get(FormJson.STEPS);
        }
        final JsonNode fields = definition.get(FormJson.FIELDS);
        if (fields == null) {
            return null;
        }
        final ArrayNode steps = JsonNodeFactory.instance.arrayNode();
        steps.addObject().put(FormJson.ID, "s1").set(FormJson.FIELDS, fields);
        return steps;
    }

    private static ObjectNode field(final JsonNode field, final Collection<String> views, final Map<String, ObjectNode> earlier) {
        if (!field.isObject() || JsonFields.hasOtherKeys(field, FIELD_KEYS)) {
            throw invalid("field");
        }
        final String id = fieldId(field, earlier);
        final String type = fieldType(field, id);
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.put(FormJson.ID, id);
        result.put(FormJson.TYPE, type);
        putLabel(result, field, type, views);
        putCondition(result, field, type, earlier);
        if (type.equals(FormJson.TYPE_NOTE)) {
            // text in the form, nothing to fill in
            return result;
        }
        result.put(FormJson.REQUIRED, type.equals(FormJson.TYPE_CONSENT) || field.path(FormJson.REQUIRED).asBoolean(false));
        putRichTexts(result, FormJson.HINT, field.get(FormJson.HINT), views, HINT_LENGTH);
        putLink(result, field, type, views);
        putMaxLength(result, field, type);
        putAutocomplete(result, field);
        if (type.equals(FormJson.TYPE_SELECT)) {
            putOptions(result, field.get(FormJson.OPTIONS), views);
        }
        return result;
    }

    private static String fieldId(final JsonNode field, final Map<String, ObjectNode> earlier) {
        final String id = field.path(FormJson.ID).asString("");
        if (!FIELD_ID.matcher(id).matches() || RESERVED.contains(id) || FORM_ELEMENTS.equals(id) || earlier.containsKey(id)) {
            throw invalid(INVALID_FIELD_ID);
        }
        return id;
    }

    private static String fieldType(final JsonNode field, final String id) {
        final String type = field.path(FormJson.TYPE).asString("");
        if (!TYPES.contains(type)) {
            throw invalid("fieldType");
        }
        // the consent and only the consent has this id
        if (type.equals(FormJson.TYPE_CONSENT) != id.equals(FormJson.CONSENT_ID)) {
            throw invalid(INVALID_FIELD_ID);
        }
        return type;
    }

    /** The label — of a note its formatted text; only the consent may go without one. */
    private static void putLabel(final ObjectNode result, final JsonNode field, final String type, final Collection<String> views) {
        if (type.equals(FormJson.TYPE_NOTE)) {
            putRichTexts(result, FormJson.LABEL, field.get(FormJson.LABEL), views, NOTE_LENGTH);
        } else {
            putTexts(result, FormJson.LABEL, field.get(FormJson.LABEL), views, LABEL_LENGTH);
        }
        if (!result.has(FormJson.LABEL) && !type.equals(FormJson.TYPE_CONSENT)) {
            throw invalid("fieldLabel");
        }
    }

    private static void putCondition(final ObjectNode result, final JsonNode field, final String type, final Map<String, ObjectNode> earlier) {
        if (!field.hasNonNull(FormJson.CONDITION)) {
            return;
        }
        if (type.equals(FormJson.TYPE_CONSENT)) {
            // without it nothing may be sent: it is always shown
            throw invalid(FormJson.CONDITION);
        }
        result.set(FormJson.CONDITION, condition(field.get(FormJson.CONDITION), earlier));
    }

    /** A checkbox may link a page of the website, e.g. the terms of participation. */
    private static void putLink(final ObjectNode result, final JsonNode field, final String type, final Collection<String> views) {
        if (!field.hasNonNull(FormJson.LINK_PAGE_ID) && !field.hasNonNull(FormJson.LINK_LABEL)) {
            return;
        }
        if (!type.equals(FormJson.TYPE_CHECKBOX) || !field.hasNonNull(FormJson.LINK_PAGE_ID)) {
            throw invalid(INVALID_LINK);
        }
        try {
            result.put(FormJson.LINK_PAGE_ID, UUID.fromString(field.get(FormJson.LINK_PAGE_ID).asString()).toString());
        } catch (final IllegalArgumentException _) {
            throw invalid(INVALID_LINK);
        }
        putTexts(result, FormJson.LINK_LABEL, field.get(FormJson.LINK_LABEL), views, LINK_LABEL_LENGTH);
    }

    /** How long an answer may be — text fields only. */
    private static void putMaxLength(final ObjectNode result, final JsonNode field, final String type) {
        if (!type.equals(FormJson.TYPE_TEXT) && !type.equals(FormJson.TYPE_TEXTAREA)) {
            return;
        }
        final int maxLength = field.path(FormJson.MAX_LENGTH).asInt(defaultLength(type));
        if (maxLength < 1 || maxLength > MAX_TEXT) {
            throw invalid(FormJson.MAX_LENGTH);
        }
        result.put(FormJson.MAX_LENGTH, maxLength);
    }

    private static void putAutocomplete(final ObjectNode result, final JsonNode field) {
        if (!field.hasNonNull(FormJson.AUTOCOMPLETE)) {
            return;
        }
        final String autocomplete = field.get(FormJson.AUTOCOMPLETE).asString();
        if (!AUTOCOMPLETE.contains(autocomplete)) {
            throw invalid(FormJson.AUTOCOMPLETE);
        }
        result.put(FormJson.AUTOCOMPLETE, autocomplete);
    }

    /** The options of a select field: each with a value of its own and a label. */
    private static void putOptions(final ObjectNode result, final JsonNode options, final Collection<String> views) {
        if (options == null || !options.isArray() || options.isEmpty() || options.size() > MAX_OPTIONS) {
            throw invalid(FormJson.OPTIONS);
        }
        final ArrayNode normalized = result.putArray(FormJson.OPTIONS);
        final Set<String> values = new HashSet<>();
        for (final JsonNode option : options) {
            final String value = option.path(FormJson.VALUE).asString("");
            if (!OPTION_VALUE.matcher(value).matches() || !values.add(value)) {
                throw invalid("optionValue");
            }
            final ObjectNode normalizedOption = normalized.addObject().put(FormJson.VALUE, value);
            putTexts(normalizedOption, FormJson.LABEL, option.get(FormJson.LABEL), views, LABEL_LENGTH);
            if (!normalizedOption.has(FormJson.LABEL)) {
                throw invalid("optionLabel");
            }
        }
    }

    /** Answer length of a text field when the form sets none. */
    static int defaultLength(final String type) {
        return type.equals(FormJson.TYPE_TEXTAREA) ? DEFAULT_TEXTAREA_LENGTH : DEFAULT_TEXT_LENGTH;
    }

    /** A condition on an earlier field, checked against what that field can answer. */
    private static ObjectNode condition(final JsonNode condition, final Map<String, ObjectNode> earlier) {
        if (!condition.isObject() || JsonFields.hasOtherKeys(condition, CONDITION_KEYS)) {
            throw invalid(FormJson.CONDITION);
        }
        final ObjectNode trigger = earlier.get(condition.path(FormJson.CONDITION_FIELD).asString(""));
        final String type = condition.path(FormJson.TYPE).asString("");
        final String triggerType = trigger == null ? FormJson.TYPE_NOTE : trigger.get(FormJson.TYPE).asString();
        // a note has no answer, the consent always the same one
        if (FormJson.TYPE_NOTE.equals(triggerType) || FormJson.TYPE_CONSENT.equals(triggerType) || !CONDITIONS.contains(type)) {
            throw invalid(FormJson.CONDITION);
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode()
                .put(FormJson.CONDITION_FIELD, trigger.get(FormJson.ID).asString())
                .put(FormJson.TYPE, type);
        final boolean choice = FormJson.TYPE_SELECT.equals(triggerType);
        switch (type) {
            case FormJson.CONDITION_EQUALS -> {
                final String value = condition.path(FormJson.VALUE).asString("");
                if (!choice || !isOption(trigger, value)) {
                    throw invalid(FormJson.CONDITION);
                }
                result.put(FormJson.VALUE, value);
            }
            case FormJson.CONDITION_IN -> {
                final JsonNode values = condition.get(FormJson.VALUES);
                if (!choice || values == null || !values.isArray() || values.isEmpty()) {
                    throw invalid(FormJson.CONDITION);
                }
                final ArrayNode normalized = result.putArray(FormJson.VALUES);
                for (final JsonNode value : values) {
                    if (!isOption(trigger, value.asString())) {
                        throw invalid(FormJson.CONDITION);
                    }
                    normalized.add(value.asString());
                }
            }
            // filled or empty: no value to compare with
            case FormJson.CONDITION_FILLED, FormJson.CONDITION_EMPTY -> {
            }
            // a text, not an enum: CONDITIONS above lets no other through
            default -> throw invalid(FormJson.CONDITION);
        }
        return result;
    }

    /** Whether the value is one of the options of a choice field. */
    static boolean isOption(final JsonNode field, final String value) {
        for (final JsonNode option : field.path(FormJson.OPTIONS)) {
            if (option.path(FormJson.VALUE).asString().equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a definition (checked or not, also of the older shape) has the consent to the privacy policy among its fields. */
    public static boolean hasConsent(final JsonNode definition) {
        return fields(definition).stream().anyMatch(field -> FormJson.TYPE_CONSENT.equals(field.path(FormJson.TYPE).asString()));
    }

    /**
     * The consent as the last field of the last step, if it has none — for definitions from before the consent was a field (the form block
     * asked for it below the fields); changes the definition in place and returns it.
     */
    public static JsonNode withConsentAtEnd(final JsonNode definition) {
        if (!(definition instanceof ObjectNode) || hasConsent(definition)) {
            return definition;
        }
        final List<JsonNode> steps = stepsOf(definition);
        final JsonNode fields = steps.isEmpty() ? null : steps.getLast().get(FormJson.FIELDS);
        if (fields instanceof final ArrayNode list) {
            list.addObject().put(FormJson.ID, FormJson.CONSENT_ID).put(FormJson.TYPE, FormJson.TYPE_CONSENT).put(FormJson.REQUIRED, true);
        }
        return definition;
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

    /**
     * All fields of all steps, in order (also of the older shape {@code {"fields": [...]}}). Only objects: a broken definition (a template not checked yet) gives fewer fields,
     * never an error. They can be changed in place.
     */
    public static List<ObjectNode> fields(final JsonNode definition) {
        final List<ObjectNode> fields = new ArrayList<>();
        final JsonNode steps = definition.get(FormJson.STEPS);
        if (steps != null) {
            steps.forEach(step -> addObjects(step.path(FormJson.FIELDS), fields));
        } else {
            addObjects(definition.path(FormJson.FIELDS), fields);
        }
        return fields;
    }

    /** The field with this id, or null. */
    public static ObjectNode field(final JsonNode definition, final String id) {
        return fields(definition).stream().filter(field -> id.equals(field.path(FormJson.ID).asString())).findFirst().orElse(null);
    }

    private static void addObjects(final JsonNode list, final List<ObjectNode> into) {
        for (final JsonNode entry : list) {
            if (entry instanceof final ObjectNode object) {
                into.add(object);
            }
        }
    }

    /**
     * Ids of the fields shown for these answers: without a condition always, with one when its field is shown and
     * its answer fits. A hidden field counts as unanswered, so what depends on it is hidden too.
     */
    public static Set<String> visible(final JsonNode definition, final Function<String, String> answers) {
        final Set<String> visible = new HashSet<>();
        for (final JsonNode field : fields(definition)) {
            final JsonNode condition = field.get(FormJson.CONDITION);
            if (condition == null || matches(condition, answerOf(condition, visible, answers))) {
                visible.add(field.path(FormJson.ID).asString());
            }
        }
        return visible;
    }

    /** The answer of the field a condition looks at — empty while that field is hidden itself. */
    private static String answerOf(final JsonNode condition, final Set<String> visible, final Function<String, String> answers) {
        final String trigger = condition.path(FormJson.CONDITION_FIELD).asString();
        if (!visible.contains(trigger)) {
            return "";
        }
        return answers.apply(trigger);
    }

    private static boolean matches(final JsonNode condition, final String answer) {
        final String value = answer == null ? "" : answer;
        return switch (condition.path(FormJson.TYPE).asString()) {
            case FormJson.CONDITION_EQUALS -> value.equals(condition.path(FormJson.VALUE).asString());
            case FormJson.CONDITION_IN -> {
                for (final JsonNode option : condition.path(FormJson.VALUES)) {
                    if (option.asString().equals(value)) {
                        yield true;
                    }
                }
                yield false;
            }
            case FormJson.CONDITION_FILLED -> !value.isEmpty();
            case FormJson.CONDITION_EMPTY -> value.isEmpty();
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
            if (!views.contains(entry.getKey()) || !entry.getValue().isString()) {
                throw invalid(name);
            }
            final String text = cleaned.apply(entry.getValue().asString());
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
        // stricter than TextRules.CONTROL_CHARACTERS, which lets tab and line breaks through for text of several lines: a label, an option or a
        // step title is one line — in the form, in the mail and in the webhook
        if (plain.length() > maxLength || plain.chars().anyMatch(FormDefinition::isControlCharacter)) {
            throw invalid(name);
        }
        return plain;
    }

    /** Below the space, or DEL: "\t" ✓, "\n" ✓, "a" ✗, "ä" ✗. */
    private static boolean isControlCharacter(final int character) {
        return character < SPACE || character == DELETE;
    }


    private static RuntimeException invalid(final String what) {
        return ApiErrors.badRequest("form.invalid", Map.of(ErrorDto.FIELD, what));
    }
}
