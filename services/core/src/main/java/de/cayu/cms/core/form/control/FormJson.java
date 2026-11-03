package de.cayu.cms.core.form.control;

/**
 * The names in the definition of a form, written once — what FormDefinition checks and the renderer, the templates
 * and the statement read and write (the whole shape: see FormDefinition).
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
    /** The kind of a field ("text", "email" … see FormDefinition.TYPES) or of a condition. */
    public static final String TYPE = "type";
    /** The label of a field or option, per view. */
    public static final String LABEL = "label";
    /** A field that must be filled in. */
    public static final String REQUIRED = "required";
    /** What the browser may fill in for the person ("name", "email" … see FormDefinition.AUTOCOMPLETE). */
    public static final String AUTOCOMPLETE = "autocomplete";
    /** The text of the send button, per view. */
    public static final String SUBMIT_LABEL = "submitLabel";

    /** Field types the statement's form uses (all of them: FormDefinition.TYPES). */
    public static final String TYPE_TEXT = "text";
    public static final String TYPE_EMAIL = "email";
    public static final String TYPE_TEXTAREA = "textarea";

    private FormJson() {
    }
}
