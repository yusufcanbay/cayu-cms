package de.cayu.cms.core.setting.boundary;

/**
 * How wide the website may get on large screens: as before (default), wide or wider — the pages and with them their running text; on small screens
 * nothing changes (it is always "at most").
 */
public enum Width implements DesignChoice {
    NORMAL,
    WIDE,
    WIDER;

    /** Prefix of the class of {@code <body>} on the website — the same in design-choices.json and the CSS ({@code cayu-width-…}). */
    public static final String CLASS_PREFIX = "cayu-width-";

    /** {@code cayu-width-wide}: the theme sets its widths by it. */
    public String bodyClass() {
        return CLASS_PREFIX + this.key();
    }
}
