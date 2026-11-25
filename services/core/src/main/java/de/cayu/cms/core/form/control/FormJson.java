package de.cayu.cms.core.form.control;

/**
 * The names in the definition of a form, written once — what FormDefinition checks and the renderer, the templates,
 * the submission and the statement read and write (the whole shape: see FormDefinition).
 */
public final class FormJson {

    /** The steps the website shows one after another. */
    public static final String STEPS = "steps";
    /** The fields of a step (or of the whole form, in the older shape). */
    public static final String FIELDS = "fields";
    /** The id of a step or field — the name of a field in the mail and the webhook. */
    public static final String ID = "id";
    /** The title of a step, per view. */
    public static final String TITLE = "title";
    /** The kind of a field ({@link #TYPE_TEXT} …) or of a condition ({@link #CONDITION_EQUALS} …). */
    public static final String TYPE = "type";
    /** The label of a field or option, per view. */
    public static final String LABEL = "label";
    /** A field that must be filled in. */
    public static final String REQUIRED = "required";
    /** The most characters of a text field. */
    public static final String MAX_LENGTH = "maxLength";
    /** What the browser may fill in for the person ("name", "email" … see FormDefinition.AUTOCOMPLETE). */
    public static final String AUTOCOMPLETE = "autocomplete";
    /** The choices of a select field: {@code [{"value": "a", "label": {...}}]}. */
    public static final String OPTIONS = "options";
    /** What an option sends, or what a condition compares with. */
    public static final String VALUE = "value";
    /** The values a condition "in" accepts. */
    public static final String VALUES = "values";
    /** A help text below a field, per view. */
    public static final String HINT = "hint";
    /** A checkbox with a link to a page ("Ich habe die Datenschutzerklärung gelesen"). */
    public static final String LINK_PAGE_ID = "linkPageId";
    public static final String LINK_LABEL = "linkLabel";
    /** When the field is shown: {@code {"field": "topic", "type": "equals", "value": "a"}}. */
    public static final String CONDITION = "condition";
    /** The earlier field a condition looks at. */
    public static final String CONDITION_FIELD = "field";
    /** The page of the consent to the privacy policy. */
    public static final String CONSENT_PAGE_ID = "consentPageId";
    /** The text of the send button, per view. */
    public static final String SUBMIT_LABEL = "submitLabel";
    /** What the website says after sending, per view. */
    public static final String SUCCESS_MESSAGE = "successMessage";

    /** Kinds of fields (all of them: FormDefinition.TYPES). */
    public static final String TYPE_TEXT = "text";
    public static final String TYPE_EMAIL = "email";
    public static final String TYPE_PHONE = "phone";
    public static final String TYPE_TEXTAREA = "textarea";
    public static final String TYPE_SELECT = "select";
    public static final String TYPE_CHECKBOX = "checkbox";
    public static final String TYPE_DATE = "date";
    public static final String TYPE_NUMBER = "number";
    /** Only a text between the fields, nothing to fill in. */
    public static final String TYPE_NOTE = "note";
    /** The consent to the privacy policy: a checkbox that is always required, at most one per form, its id is always {@link #CONSENT_ID}. */
    public static final String TYPE_CONSENT = "consent";
    /** The id (the name of the input) of the consent field. */
    public static final String CONSENT_ID = "consent";

    /** Kinds of conditions (all of them: FormDefinition.CONDITIONS). */
    public static final String CONDITION_EQUALS = "equals";
    public static final String CONDITION_IN = "in";
    public static final String CONDITION_FILLED = "filled";
    public static final String CONDITION_EMPTY = "empty";

    private FormJson() {
    }
}
