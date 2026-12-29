package de.cayu.cms.core.sitetemplate.control;

/**
 * The names in a website template ({@code site.json}), written once — what the export writes and the templates, the preview, the archive (ZIP) and making a website read. The
 * blocks of its pages are in the format of a page's content (BlockJson), the definitions of its forms in that of a form (FormJson). A change here is a change of the format: see
 * {@link TemplateFormat}.
 */
public final class TemplateJson {

    // the template as a whole
    /** Which format and version it is ({@code "cayu-site-template"}, see TemplateFormat). */
    public static final String FORMAT = "format";
    public static final String VERSION = "version";
    /** The version of the blocks of its pages (ContentSteps). */
    public static final String CONTENT_VERSION = "contentVersion";
    /** The CaYu that wrote it. */
    public static final String CAYU_VERSION = "cayuVersion";
    public static final String NAME = "name";
    public static final String DESCRIPTION = "description";
    /** The language of its texts. */
    public static final String LANGUAGE = "language";
    /** Further languages its texts come in ({@code ["en"]}) — texts {@code {"de": …, "en": …}}, a page's {@link #VIEWS}. */
    public static final String LANGUAGES = "languages";
    /** A page in a further language: {@code {"en": {"slug": …, "title": …, "description": …}}}. */
    public static final String VIEWS = "views";
    /** The day of a post, counted from the day the template is applied ({@code "$date:-12"}). */
    public static final String POST_DATE = "postDate";
    public static final String CREATED = "created";
    public static final String UPDATED = "updated";
    /** The design settings of the website (setting "design"). */
    public static final String DESIGN = "design";
    /** The photos it brings, the forms, the pages, the menus. */
    public static final String MEDIA = "media";
    public static final String FORMS = "forms";
    public static final String PAGES = "pages";
    public static final String MENUS = "menus";
    /** The key of the home page. */
    public static final String HOME = "home";
    /** The photo on its tile in the collection. */
    public static final String PHOTO = "photo";
    /**
     * Addresses besides the main one ({@code [[Name]]}, {@code [[PLZ]]} … — what is typed before it is applied): each with its {@link #KEY} and the
     * fields of an address (ContactField); a contact box names one by {@link #ADDRESS_REF}, or none for the main one.
     */
    public static final String ADDRESSES = "addresses";
    /** The website's social media links ({@code [{"platform", "url"}]}, ticket #28) — only in own templates, those of the collection have none. */
    public static final String SOCIAL = "social";
    /**
     * The footer of an own template (ticket #45, version 12): its blocks as a page's (photos {@code $media:m1}), its legal pages and the links to
     * pages as {@code $page:<key>}, its columns. A template without one gets the footer made from its footer menu.
     */
    public static final String FOOTER = "footer";
    /** Name, address, phone and mail of the website it was made from — shown in its preview instead of {@code [[…]]}. */
    public static final String EXAMPLE = "example";
    /** Whether the template brings texts in easy language ({@code "de-x-easy"}) — then they are applied where the website has it. */
    public static final String EASY_LANGUAGE = "easyLanguage";
    /** Not in the collection — a built-in template for scripts only (the demo: {@code scripts/docker.sh demo}); applied by its key. */
    public static final String HIDDEN = "hidden";
    /** When a template was uploaded as a ZIP (an own template). */
    public static final String IMPORTED = "imported";
    /** A built-in page template the page is made from (instead of its own blocks). */
    public static final String TEMPLATE = "template";

    // a page, photo or form of the template
    /** Its name within the template; pages, photos and forms point to each other by it. */
    public static final String KEY = "key";
    /** A page: PAGE or POST. */
    public static final String TYPE = "type";
    public static final String SLUG = "slug";
    public static final String TITLE = "title";
    /** The title of the page's view in Leichte Sprache. */
    public static final String EASY_TITLE = "easyTitle";
    /** A legal notice or privacy policy: the new website waits for it to be checked (SiteLaunch). */
    public static final String LEGAL = "legal";
    /** A photo: its file in the template and its description. */
    public static final String FILE = "file";
    public static final String ALT = "alt";
    /** A form: the page of its consent, its links to pages (checkbox → page) and its definition (FormJson). */
    public static final String CONSENT_PAGE = "consentPage";
    public static final String LINKS = "links";
    public static final String DEFINITION = "definition";
    /** A link of a form: which field links which page, with which text. */
    public static final String FIELD = "field";

    // an entry of a menu
    /** The key of the page it leads to — or {@link #URL} elsewhere. */
    public static final String PAGE = "page";
    public static final String URL = "url";
    public static final String LABEL = "label";
    /** How deep below the entries before it (0 = main entry, see MenuItemDto); with an icon; shown as a button. */
    public static final String LEVEL = "level";
    public static final String ICON = "icon";
    public static final String BUTTON = "button";

    // the calendar of the template (from version 9): {"categories": [{"key": "c1", "name": "Ferien"}], "events": [{"date": "$date:+21", …}]}
    /** Its categories (each with its {@link #KEY} and {@link #NAME}) and its dates. */
    public static final String CALENDAR = "calendar";
    public static final String CATEGORIES = "categories";
    public static final String EVENTS = "events";
    /**
     * A date: its first day, its last ({@code until}, only over several days), the times ({@code from}, {@code to}), {@link #TITLE}, place and note,
     * the keys of its categories; days counted from the day the template is applied ({@code "$date:+21"}).
     */
    public static final String DATE = "date";
    public static final String UNTIL = "until";
    public static final String FROM = "from";
    public static final String TO = "to";
    public static final String PLACE = "place";
    public static final String NOTE = "note";
    /** A repeated date: {@code {"every": "WEEKLY", "until": "$date:+90"}}. */
    public static final String REPEAT = "repeat";
    public static final String EVERY = "every";
    /** Registration for a date (from version 10): {@code {"places": 20, "personsMax": 2, "daysSelectable": true, "lastDay": "$date:+5"}}. */
    public static final String REGISTRATION = "registration";
    public static final String PLACES = "places";
    public static final String PERSONS_MAX = "personsMax";
    public static final String DAYS_SELECTABLE = "daysSelectable";
    public static final String WAITLIST = "waitlist";
    public static final String LAST_DAY = "lastDay";

    /**
     * The notes of the pinboard (from version 15), the newest first: the last day on the website ({@link #UNTIL}, {@code "$date:+28"}), {@link #TITLE} and
     * text per language, the photo ({@code $media:m1}) and the link where a note has one.
     */
    public static final String PINBOARD = "pinboard";
    public static final String TEXT = "text";
    public static final String IMAGE = "image";
    public static final String LINK = "link";

    // values that stand for something of the new website
    /** {@code $media:m1} — the photo with key m1. */
    public static final String MEDIA_REF = "$media:";
    /** {@code $form:f1} — the form with key f1. */
    public static final String FORM_REF = "$form:";
    /**
     * {@code $page:kontakt} — a link to the page with key kontakt ({@code page:<id>}: in every language to that page in it); only to a page
     * before the one that links it in {@link #PAGES}, which is made first.
     */
    public static final String PAGE_REF = "$page:";
    /** {@code $address:a1} — the address with key a1. */
    public static final String ADDRESS_REF = "$address:";
    /** {@code $category:c1} — the category of dates with key c1 (the block "Termine" shows its dates). */
    public static final String CATEGORY_REF = "$category:";

    private TemplateJson() {
    }
}
