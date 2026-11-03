package de.cayu.cms.core.publish.control;

/**
 * CSS classes of the theme templates ({@code services/themes/klar/blocks/}, the other themes only change the CSS)
 * that Java reads in the rendered page — the accessibility check and the AI's view of a page. The templates write
 * them as plain text, so a renamed class there is not seen by the compiler: ThemeClassesTest renders the real
 * blocks and fails then.
 */
public final class ThemeClasses {

    /** Formatted text of a block (text, hero lead, cards …) — blocks/text.html and others. */
    public static final String TEXT = "cayu-text";
    /** A button — blocks/button.html, hero.html, call-to-action.html. */
    public static final String BUTTON = "cayu-button";
    /** The text inside a button. */
    public static final String BUTTON_LABEL = "cayu-button__label";
    /** A hero with its photo behind the text — blocks/hero.html. */
    public static final String HERO_COVER = "cayu-hero--cover";
    /** The text below the heading of a hero. */
    public static final String HERO_LEAD = "cayu-hero__lead";
    /** A part of a hero the editor hid (heading, text, button): still in the page, for screen readers or not shown. */
    public static final String HERO_HIDDEN = "cayu-hero__part--hidden";

    private ThemeClasses() {
    }

    /** As a CSS selector: "cayu-text" → ".cayu-text". */
    public static String selector(final String themeClass) {
        return "." + themeClass;
    }
}
