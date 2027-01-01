package de.cayu.cms.core.setting.boundary;

/** Colour of the header with the menu, whatever the background of the pages: as the theme draws it (default) or one for all themes. */
public enum HeaderTone implements DesignChoice {
    THEME,
    WHITE,
    TINTED,
    PRIMARY,
    DARK;

    /** Prefix of the class of {@code <body>} on the website — the same in design-choices.json and the CSS ({@code cayu-header-tone-…}). */
    public static final String CLASS_PREFIX = "cayu-header-tone-";

    /** {@code cayu-header-tone-dark}: basis/theme.css colours the header by it, in every theme. */
    public String bodyClass() {
        return CLASS_PREFIX + this.key();
    }
}
