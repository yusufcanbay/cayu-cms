package de.cayu.cms.core.setting.boundary;

/** Main menu: in a row at the top (default), centred under the name, at the side, behind a button, or in a panel from the right behind a button. */
public enum Nav implements DesignChoice {
    TOP,
    CENTERED,
    SIDE,
    HAMBURGER,
    PANEL;

    /** Prefix of the class of {@code <body>} on the website — the same in design-choices.json and the CSS ({@code cayu-nav-…}). */
    public static final String CLASS_PREFIX = "cayu-nav-";

    /** {@code cayu-nav-side}: the theme lays out the header and menu by it. */
    public String bodyClass() {
        return CLASS_PREFIX + this.key();
    }
}
