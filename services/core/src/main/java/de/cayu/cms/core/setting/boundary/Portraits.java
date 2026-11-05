package de.cayu.cms.core.setting.boundary;

/** Shape of the photos of people: as the theme draws them (default) or one for all themes. */
public enum Portraits implements DesignChoice {
    THEME,
    ROUND,
    ROUNDED,
    SQUARE;

    /** Prefix of the class of {@code <body>} on the website — the same in design-choices.json and the CSS ({@code cayu-portraits-…}). */
    public static final String CLASS_PREFIX = "cayu-portraits-";

    /** {@code cayu-portraits-round}: the theme shapes the photos of people by it. */
    public String bodyClass() {
        return CLASS_PREFIX + this.key();
    }
}
