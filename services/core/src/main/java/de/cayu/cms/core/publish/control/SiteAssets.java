package de.cayu.cms.core.publish.control;

import java.io.InputStream;

/**
 * What every website gets from the application — design system, themes, scripts — below {@code site-assets/} in the classpath (the build copies
 * them there), and the names of the two stylesheets each website has.
 */
public final class SiteAssets {

    /** The palettes: {@code index.json}, {@code check.json} and {@code <key>.css}, written by generate-site-colors.mjs. */
    public static final String COLORS = "design-system/css/colors/";
    /** The stylesheet of the chosen design (colours, corners, font) below {@code assets/} — the previews serve it under the same name. */
    public static final String DESIGN_CSS = "design.css";
    /** The stylesheet of the theme, with the one it builds on — the file in the theme and below {@code assets/} of the website. */
    public static final String THEME_CSS = "theme.css";
    /** The own CSS of the experts (ticket #20), after the theme — only while switched on; the preview serves the stored one under the same name. */
    public static final String CUSTOM_CSS = "custom.css";
    /** The search, only on its page. */
    static final String SEARCH_SCRIPT = "search.js";
    /** Steps and conditions of forms — only on pages with such a form. */
    static final String FORMS_SCRIPT = "forms.js";
    /** The button that copies the IBAN — only on pages with a donation block. */
    static final String COPY_SCRIPT = "copy.js";

    private static final String ROOT = "site-assets/";

    private SiteAssets() {
    }

    /** The file below site-assets/, null if there is none — the caller closes it. */
    public static InputStream open(final String path) {
        return Thread.currentThread().getContextClassLoader().getResourceAsStream(ROOT + path);
    }

    public static boolean exists(final String path) {
        return Thread.currentThread().getContextClassLoader().getResource(ROOT + path) != null;
    }

    /** Its name in the classpath, for Resources.readGenerated. */
    public static String resource(final String path) {
        return ROOT + path;
    }
}
