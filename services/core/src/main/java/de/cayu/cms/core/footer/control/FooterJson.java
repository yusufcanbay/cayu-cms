package de.cayu.cms.core.footer.control;

import java.util.List;

/**
 * Names of the footer (ticket #45), stored as the settings {@link #DRAFT} and {@link #PUBLISHED}, both
 * {@code {"blocks": [{id, type, data, options}], "legal": {"imprint": "<pageId>", "privacy": "<pageId>"}}}.
 */
public final class FooterJson {

    /** Setting of the footer being edited — the editor preview shows it. */
    public static final String DRAFT = "footer";
    /** Setting of the footer online — the website shows it. */
    public static final String PUBLISHED = "footerPublished";

    public static final String LEGAL = "legal";
    /** How many columns the footer has side by side on wide screens: {@link FooterColumns#AUTO} (as many as fit) or 1 to {@link FooterColumns#MAX}. */
    public static final String COLUMNS = "columns";
    /** The colour of the footer: {@link FooterTone#DARK}, or left out for light. */
    public static final String TONE = "tone";
    public static final String IMPRINT = "imprint";
    public static final String PRIVACY = "privacy";
    /** The page of the accessibility statement — set by CaYu when it makes that page, linked like the legal notice. */
    public static final String STATEMENT = "statement";
    /** The kinds of {@link #LEGAL} pages: chosen in the editor (legal notice, privacy policy) or made by CaYu (accessibility statement). */
    public static final List<String> LEGAL_KINDS = List.of(IMPRINT, PRIVACY, STATEMENT);
    /**
     * The social media links of the draft ({@code [{"platform", "url"}]}, as SocialLinks writes them) — the website shows those of the setting "social"
     * until the footer is published; without it the draft has the links of that setting.
     */
    public static final String SOCIAL = "social";

    /** Field of footer-links: the list of entries. */
    public static final String LINKS = "links";
    /** footer-links entry and footer-button: the label per language, where it leads ({@code page:<id>} or an address), the icon. */
    public static final String LABEL = "label";
    public static final String LINK = "link";
    public static final String ICON = "icon";
    /**
     * Option of every footer block: {@link #SPAN_COLUMN} (default, not stored) — a column of the grid — or {@link #SPAN_ROW}, a full-width row of its own
     * between the columns before and after it.
     */
    public static final String SPAN = "span";
    public static final String SPAN_COLUMN = "column";
    public static final String SPAN_ROW = "row";
    /** footer-text: the short text per language; option showName: the website's name above it. */
    public static final String TEXT = "text";
    public static final String SHOW_NAME = "showName";
    /** footer-contact: the id of one of the website's addresses, empty for the main one. */
    public static final String ADDRESS = "address";
    /** footer-image: the medium and its description per language. */
    public static final String IMAGE = "image";
    public static final String ALT = "alt";

    public static final String TYPE_TEXT = "footer-text";
    public static final String TYPE_CONTACT = "footer-contact";
    public static final String TYPE_HOURS = "footer-hours";
    public static final String TYPE_LINKS = "footer-links";
    /** The social media links of the website (setting "social", SocialService) — the block only says where they stand. */
    public static final String TYPE_SOCIAL = "footer-social";
    public static final String TYPE_IMAGE = "footer-image";
    public static final String TYPE_BUTTON = "footer-button";

    private FooterJson() {
    }
}
