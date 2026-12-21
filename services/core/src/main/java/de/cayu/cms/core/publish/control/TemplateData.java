package de.cayu.cms.core.publish.control;

/**
 * The names the theme templates read ({@code {title}}, {@code {image.src}}, {@code {field.label}}) — what SiteRenderer hands them, written once. A theme can use all of them; a
 * name renamed here must be renamed in the templates ({@code services/themes/basis/}) too.
 */
public final class TemplateData {

    // every page (layout.html)
    public static final String TITLE = "title";
    public static final String DESCRIPTION = "description";
    public static final String LEAD = "lead";
    public static final String CANONICAL = "canonical";
    /** Image of a shared link (Open Graph): {@code src} (whole address), {@code alt} — null without one. */
    public static final String SHARE_IMAGE = "shareImage";
    /** Language of the page for Open Graph ({@code de_DE}). */
    public static final String SHARE_LOCALE = "shareLocale";
    /** schema.org of the page as JSON-LD (the website on the home page, a post) — null for other pages. */
    public static final String STRUCTURED_DATA = "structuredData";
    public static final String ALTERNATES = "alternates";
    public static final String LANGUAGE_LINKS = "languageLinks";
    public static final String EASY_HREF = "easyHref";
    public static final String NORMAL_HREF = "normalHref";
    public static final String SIGN_HREF = "signHref";
    /** What the website takes from its country (SiteModel.SiteCountry): phone links, the order of an address. */
    public static final String COUNTRY = "country";
    /** The language of the page in the country, for dates and times ({@code en-DE}): {@code {entry.from.clock(locale)}}. */
    public static final String LOCALE = "locale";
    public static final String SEARCH_HREF = "searchHref";
    /** The feed of the posts of the view (ticket #10), for the head of each page — null without posts. */
    public static final String FEED_HREF = "feedHref";
    /** The links of programs next to CaYu in the header ("Shop"): each with href, label and icon (an icon name, or null). */
    public static final String EXTENSION_LINKS = "extensionLinks";
    public static final String ICON = "icon";
    public static final String HOME_HREF = "homeHref";
    public static final String CURRENT_PATH = "currentPath";
    public static final String SCRIPTS = "scripts";
    public static final String BLOCKS = "blocks";
    public static final String NOTICE = "notice";
    /** The website is kept out of search engines (setting "site", searchEngines off): every page says {@code noindex}. */
    public static final String NOINDEX = "noindex";
    public static final String IS_POST = "isPost";
    public static final String POST_DATE = "postDate";
    public static final String HERO_FIRST = "heroFirst";
    public static final String EDIT = "edit";
    public static final String LANG = "lang";
    public static final String VIEW = "view";
    public static final String ASSET_BASE = "assetBase";
    public static final String ASSET_VERSION = "assetVersion";
    /** Whether the page links assets/custom.css (own CSS of the experts, ticket #20, switched on). */
    public static final String CUSTOM_CSS = "customCss";
    public static final String SITE_NAME = "siteName";
    public static final String LOGO = "logo";
    /** Whether the page links the website's icons, and whether there is the SVG among them (only without a logo, SiteIcons). */
    public static final String ICONS = "icons";
    public static final String ICON_SVG = "iconSvg";
    public static final String SHOW_NAME = "showName";
    /** Classes of {@code <body>} from the design ({@code cayu-body cayu-nav-top cayu-surface-tinted …}). */
    public static final String BODY_CLASSES = "bodyClasses";
    /** Classes of {@code <html>} from the design: corners and font ({@code cayu-corners-soft cayu-font-inter}). */
    public static final String HTML_CLASSES = "htmlClasses";
    public static final String MAIN_MENU = "mainMenu";
    /** The way to the current page through the main menu (MenuLinks, the page last) — only where the tabs left the main entry. */
    public static final String BREADCRUMBS = "breadcrumbs";
    /** The entry whose pages are the one row of tabs below the header (SiteRenderer.section), or null. */
    public static final String SECTION = "section";
    public static final String FOOTER_MENU = "footerMenu";
    public static final String FOOTER_COLUMNS = "footerColumns";
    /** The colour of the footer chosen in the editor as the modifier of its class ({@code dark} → cayu-footer--dark), empty for light. */
    public static final String FOOTER_TONE = "footerTone";
    /** The number of columns chosen for the footer (1 to FooterColumns.MAX), 0 for as many as fit. */
    public static final String FOOTER_COLUMN_COUNT = "footerColumnCount";
    /** footer-links: the number of this column of links among the footer's, from 2 on — so two lists of links are told apart by their names. */
    public static final String LINKS_NUMBER = "linksNumber";
    /** The main menu as a panel from the right with sub entries to open ({@code Nav.PANEL}). */
    public static final String NAV_PANEL = "navPanel";
    public static final String FOOTER_TEXT = "footerText";
    public static final String FOOTER_CONTACT = "footerContact";
    public static final String FOOTER_HOURS = "footerHours";
    /** The links to the website's social media profiles (ticket #28): each with {@link #HREF}, {@link #LABEL} (the platform) and {@link #ICON}. */
    public static final String FOOTER_SOCIAL = "footerSocial";
    /** The footer in its order: grids of columns and full-width rows, each {@link #ROW} and its {@link #PARTS} (ticket #45). */
    public static final String FOOTER_SEGMENTS = "footerSegments";
    /** A footer block or segment stands in a full-width row of its own. */
    public static final String ROW = "row";
    public static final String PARTS = "parts";
    /** The marks of the editor in the footer (EditMarks): on only in the editor preview, where the footer gets a place to add a block. */
    public static final String FOOTER_EDIT = "footerEdit";
    /** The image of a footer-image block: src, alt, width, height. */
    public static final String IMAGE = "image";
    /**
     * The bar above the header (ticket #24) when the design has it and there is something to show: the main address's {@code phone} and
     * {@code email} and {@link #HOURS_HREF} (each "" when there is none); null otherwise.
     */
    public static final String CONTACT_BAR = "contactBar";
    /** In the contact bar: the page with the opening hours (the first that has them, the home page first), or none. */
    public static final String HOURS_HREF = "hoursHref";

    // a block (blocks/<type>.html)
    public static final String DATA = "data";
    public static final String OPTIONS = "options";
    public static final String FIRST = "first";
    public static final String INDEX = "index";
    /** Position of the block on the page (from 0): unique ids inside a block, e.g. the large view of a gallery image. */
    public static final String BLOCK_NUMBER = "blockNumber";
    public static final String POSTS = "posts";
    public static final String BLOG_HREF = "blogHref";

    // search page (search.html) and sitemap (sitemap.xml)
    public static final String PAGES = "pages";
    public static final String INDEX_URL = "indexUrl";
    public static final String ENTRIES = "entries";
    public static final String LOC = "loc";
    public static final String LAST_MODIFIED = "lastModified";

    // a link to another language, a post, a search entry, a notice, a date
    public static final String HREFLANG = "hreflang";
    public static final String HREF = "href";
    public static final String URL = "url";
    public static final String TEXT = "text";
    public static final String PAGE_ID = "pageId";
    public static final String DATE = "date";
    public static final String ISO = "iso";
    public static final String LABEL = "label";

    // an image or other medium
    public static final String SRC = "src";
    public static final String SRCSET = "srcset";
    public static final String WEBP = "webp";
    public static final String FULL = "full";
    public static final String ALT = "alt";
    public static final String WIDTH = "width";
    public static final String HEIGHT = "height";
    public static final String TYPE = "type";

    // a form (blocks/form.html): the definition's names for its parts, plus what the website needs
    public static final String ID = "id";
    public static final String ACTION = "action";
    public static final String UID = "uid";
    public static final String SUBMIT_LABEL = "submitLabel";
    public static final String CONSENT_HREF = "consentHref";
    public static final String MULTI_STEP = "multiStep";
    public static final String NEEDS_SCRIPT = "needsScript";
    /** The form has a required field (the consent always is): the sentence that explains the star. */
    public static final String HAS_REQUIRED = "hasRequired";
    /** Easy language: "(required)" in words instead of the star. */
    public static final String REQUIRED_IN_WORDS = "requiredInWords";
    public static final String STEPS = "steps";
    public static final String FIELDS = "fields";
    /** The condition of a form field in form.html: the earlier field it looks at and the values that show it ({@code condition.field}, {@code condition.match}). */
    public static final String CONDITION_FIELD = "field";
    public static final String MATCH = "match";
    public static final String REQUIRED = "required";
    public static final String HINT = "hint";
    public static final String LINK = "link";
    public static final String MAX_LENGTH = "maxLength";
    public static final String AUTOCOMPLETE = "autocomplete";
    public static final String VALUE = "value";
    public static final String CONDITION = "condition";

    // the address of a contact box with "show QR code" (ContactCards)
    /** The picture of the QR code: its file on the website, a data address in the editor. */
    public static final String QR_SRC = "qrSrc";
    /** The contact card to save: its file on the website, a data address in the editor. */
    public static final String VCARD_HREF = "vcardHref";
    /** Whose contact it is, for the alt text of the QR code: the name of the address, else of the website. */
    public static final String CARD_NAME = "cardName";

    private TemplateData() {
    }
}
