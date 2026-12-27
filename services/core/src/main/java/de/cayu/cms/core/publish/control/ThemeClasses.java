package de.cayu.cms.core.publish.control;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * CSS classes of the theme templates ({@code services/themes/basis/}, the other themes only change the CSS) that Java
 * reads in the rendered page — the accessibility check and the AI's view of a page. The templates write them as plain
 * text, so a renamed class there is not seen by the compiler. Two tests guard them: ThemeClassesTest renders the real
 * blocks, ThemeTemplatesTest reads the files of {@link Templates} ("cayu-hero__lead is missing in blocks/hero.html").
 */
public final class ThemeClasses {

    /** Formatted text of a block — the bold paragraph meant as a heading is looked for in it. */
    @Templates({"blocks/donation.html", "blocks/text.html", "blocks/text-image.html", "blocks/hero.html", "blocks/cards.html", "blocks/team.html",
            "blocks/faq.html", "blocks/events.html", "blocks/opening-hours.html", "blocks/contact-box.html",
            "blocks/call-to-action.html"})
    public static final String TEXT = "cayu-text";
    /** A button — one without a target is reported. */
    @Templates({"blocks/button.html", "blocks/donation.html", "blocks/hero.html", "blocks/call-to-action.html", "blocks/form.html", "blocks/contact-box.html", "blocks/events.html",
            "blocks/events-month.html", "search.html", "registration.html", "footer/footer-button.html"})
    public static final String BUTTON = "cayu-button";
    /** The text inside a button. */
    @Templates({"blocks/button.html", "blocks/hero.html", "blocks/call-to-action.html", "blocks/contact-box.html", "footer/footer-button.html"})
    public static final String BUTTON_LABEL = "cayu-button__label";
    /** A hero with its photo behind the text. */
    @Templates("blocks/hero.html")
    public static final String HERO_COVER = "cayu-hero--cover";
    /** The text below the heading of a hero — much of it on a photo is reported. */
    @Templates("blocks/hero.html")
    public static final String HERO_LEAD = "cayu-hero__lead";
    /** A part of a hero the editor hid (heading, text, button): still in the page, for screen readers or not shown. */
    @Templates("blocks/hero.html")
    public static final String HERO_HIDDEN = "cayu-hero__part--hidden";

    private ThemeClasses() {
    }

    /** As a CSS selector: "cayu-text" → ".cayu-text". */
    public static String selector(final String themeClass) {
        return "." + themeClass;
    }

    /**
     * The templates (below {@code services/themes/basis/}) that write the class — all of them, so a template that
     * drops it, or a new one that uses it, is noticed.
     */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    public @interface Templates {
        String[] value();
    }
}
