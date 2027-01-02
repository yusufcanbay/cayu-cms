package de.cayu.cms.core.setting.control;

/**
 * The names in the settings of a website, written once — what SiteSettingsService stores and the renderer, the
 * templates, the export and the forms read.
 */
public final class SiteJson {

    /** Setting "site": the name of the website. */
    public static final String NAME = "name";
    /** Setting "site": the language of the website's main address, the languages it has, those with Leichte Sprache. */
    public static final String DEFAULT_LANGUAGE = "defaultLanguage";
    public static final String LANGUAGES = "languages";
    public static final String EASY_LANGUAGES = "easyLanguages";
    /** Setting "site": the text in the footer, per view. */
    public static final String FOOTER_TEXT = "footerText";
    /** Setting "site": whether search engines may take up the website (missing: yes — as every website was before). */
    public static final String SEARCH_ENGINES = "searchEngines";

    /** Setting "design": the palette and the fixed choices ({@link de.cayu.cms.core.setting.boundary.DesignChoice}). */
    public static final String COLOR = "color";
    public static final String SCHEME = "scheme";
    public static final String CORNERS = "corners";
    public static final String FONT = "font";
    public static final String NAV = "nav";
    public static final String BACKGROUND = "background";
    public static final String HEADER_TONE = "headerTone";
    public static final String PORTRAITS = "portraits";
    public static final String FOOTER = "footer";
    public static final String WIDTH = "width";
    /** Setting "design": an own colour {@code #rrggbb}, the palettes made from it and their accent colour. */
    public static final String CUSTOM_COLOR = "customColor";
    public static final String CUSTOM_PALETTES = "customPalettes";
    public static final String ACCENT_COLOR = "accentColor";
    /** Setting "design": the logo (a medium) and whether the name is shown beside it. */
    public static final String LOGO_ID = "logoId";
    public static final String SHOW_NAME = "showName";
    /** Setting "design": the style (theme) and whether the header stays on top when scrolling. */
    public static final String THEME = "theme";
    public static final String STICKY_HEADER = "stickyHeader";
    /** Setting "design": the header lies see-through on the photo a page starts with (missing: off). */
    public static final String HEADER_ON_PHOTO = "headerOnPhoto";
    /** Setting "design": the bar with phone, mail and opening hours above the header (missing: off — as every website was before). */
    public static final String CONTACT_BAR = "contactBar";

    /** Settings "homePage" and "signLanguage": the page they point to. */
    public static final String PAGE_ID = "pageId";

    private SiteJson() {
    }
}
