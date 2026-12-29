package de.cayu.cms.core.export.control;

/**
 * The names in content.json of an export — a format of its own (not that of the website templates, though some names are alike), read by
 * people and other software, so the names must stay: changed → raise ExportService.FORMAT_VERSION.
 */
public final class ExportJson {

    /** What content.json says it is. */
    public static final String FORMAT_NAME = "cayu-export";

    /** The file content.json: what it is, its version (FORMAT_VERSION in ExportService) and the version of the content, when it was written, and its parts. */
    public static final String FORMAT = "format";
    public static final String VERSION = "version";
    public static final String CONTENT_VERSION = "contentVersion";
    public static final String EXPORTED_AT = "exportedAt";
    public static final String SETTINGS = "settings";
    public static final String PAGES = "pages";
    public static final String MENU_ITEMS = "menuItems";
    public static final String FORMS = "forms";
    public static final String PAGE_TEMPLATES = "pageTemplates";
    public static final String MEDIA = "media";
    public static final String REVISIONS = "revisions";
    /** The calendar (from version 6): its categories and dates (ExportCalendar). */
    public static final String CALENDAR = "calendar";
    public static final String CATEGORIES = "categories";
    public static final String EVENTS = "events";
    /** The notes of the pinboard (from version 12, ExportPinboard). */
    public static final String PINBOARD = "pinboard";
    /** The name of a category per view. */
    public static final String NAMES = "names";

    /** Of pages, forms, templates and media alike. */
    public static final String ID = "id";
    public static final String NAME = "name";
    public static final String CONTENT = "content";

    /** A page or post: its kind and state, its texts per view, its content as published. */
    public static final String TYPE = "type";
    public static final String STATUS = "status";
    public static final String POST_DATE = "postDate";
    public static final String PUBLISHED_AT = "publishedAt";
    public static final String TRANSLATIONS = "translations";
    public static final String SLUG = "slug";
    public static final String TITLE = "title";
    public static final String DESCRIPTION = "description";
    public static final String PUBLISHED_TITLE = "publishedTitle";
    public static final String PUBLISHED_DESCRIPTION = "publishedDescription";
    public static final String PUBLISHED_CONTENT = "publishedContent";

    /** An entry of a menu. */
    public static final String MENU = "menu";
    public static final String POSITION = "position";
    public static final String PAGE_ID = "pageId";
    public static final String URL = "url";
    public static final String PARENT_ID = "parentId";
    public static final String ICON = "icon";
    public static final String LABELS = "labels";
    public static final String BUTTON = "button";

    /** A form — where its answers go, its fields and steps. */
    public static final String RECIPIENT_EMAIL = "recipientEmail";
    /** Whether the answers went to a webhook — to be set up again after an import. */
    public static final String WEBHOOK = "webhook";
    /** The address of the webhook, up to version 10 (since then only {@link #WEBHOOK}): still read, never written. */
    public static final String WEBHOOK_URL = "webhookUrl";
    public static final String DEFINITION = "definition";
    public static final String TARGETS = "targets";

    /** An earlier version of a page: why it was taken and when (its texts as TRANSLATIONS and CONTENT). */
    public static final String REASON = "reason";
    public static final String CREATED_AT = "createdAt";
    public static final String MODIFIED_AT = "modifiedAt";

    /** A medium: where it lies in the ZIP and what it is. */
    public static final String FILE = "file";
    public static final String MIME_TYPE = "mimeType";
    public static final String WIDTH = "width";
    public static final String HEIGHT = "height";
    public static final String ALT_TEXTS = "altTexts";

    private ExportJson() {
    }
}
