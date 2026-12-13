package de.cayu.cms.core.setting.boundary;

/** In the order the admin shows them. Roboto is the default of tokens.css; the others are faces in design-system. */
public enum Font implements DesignChoice {
    ROBOTO,
    ATKINSON,
    INTER,
    NUNITO,
    BARLOW,
    LEXEND,
    OPENSANS,
    FIRA,
    MERRIWEATHER,
    SOURCE,
    ELEGANT,
    SYSTEM;

    /** Prefix of the class on the website — the same in design-choices.json and tokens.css ({@code cayu-font-…}). */
    public static final String CLASS_PREFIX = "cayu-font-";

    /** {@code cayu-font-inter} on {@code <html>}: the typeface tokens, which the typescale tokens are made from (tokens.css). */
    public String htmlClass() {
        return CLASS_PREFIX + this.key();
    }
}
