package de.cayu.cms.core.setting.boundary;

/** Background of the pages: M3 as computed (default), white or coloured. */
public enum Background implements DesignChoice {
    TINTED,
    WHITE,
    COLORED;

    /** Prefix of the class of {@code <body>} on the website — the same in design-choices.json and the CSS ({@code cayu-surface-…}). */
    public static final String CLASS_PREFIX = "cayu-surface-";

    /** {@code cayu-surface-white}: the palettes switch their surfaces by it. */
    public String bodyClass() {
        return CLASS_PREFIX + this.key();
    }
}
