package de.cayu.cms.core.wordpress.control;

import java.util.Map;

import de.cayu.cms.core.wordpress.boundary.ImportWarningDto;

/** What a WordPress import reports: the admin has a text for each (import.warning.* in its languages), filled with the values named here. */
public enum ImportWarning {

    /** A shortcode CaYu cannot show: {@link #NAME}. */
    SHORTCODE_REMOVED("shortcodeRemoved"),
    /** An embedded video, map, script …: {@link #ELEMENT}. */
    EMBED_REMOVED("embedRemoved"),
    /** The same, from another server: {@link #ELEMENT}, {@link #HOST}. */
    EMBED_REMOVED_FROM("embedRemovedFrom"),
    /** An image that could not or may not be loaded: {@link #ADDRESS}. */
    IMAGE_NOT_TAKEN("imageNotTaken"),
    /** A table, kept as text. */
    TABLE_AS_TEXT("tableAsText"),
    /** A link to a page of the old website that did not come along, kept as text: {@link #TEXT}. */
    OLD_SITE_LINK("oldSiteLink"),
    /** A page or post that could not be saved: {@link #REASON}. */
    PAGE_NOT_TAKEN("pageNotTaken"),
    /** A WordPress menu beyond the main menu and the footer: {@link #MENU} (its name in WordPress). */
    MENU_UNKNOWN("menuUnknown"),
    /** A main entry beyond the most the main menu holds: {@link #ENTRY}, {@link #MAX}. */
    MENU_ENTRY_TOO_MANY("menuEntryTooMany"),
    /** An entry leading to a category or tag: {@link #ENTRY}. */
    MENU_ENTRY_CATEGORY("menuEntryCategory"),
    /** An entry whose page did not come along: {@link #ENTRY}. */
    MENU_ENTRY_NO_TARGET("menuEntryNoTarget"),
    /** A menu here has entries already: {@link #MENU} (MAIN or FOOTER). */
    MENU_HAS_ENTRIES("menuHasEntries"),
    /** A menu that could not be saved: {@link #MENU} (MAIN or FOOTER), {@link #REASON}. */
    MENU_FAILED("menuFailed"),
    /** The social menu not taken: the website has social media links already (ticket #28). */
    SOCIAL_HAS_ENTRIES("socialHasEntries");

    /** The title of the page a warning is on. */
    public static final String PAGE = "page";
    public static final String NAME = "name";
    public static final String ELEMENT = "element";
    public static final String HOST = "host";
    public static final String ADDRESS = "address";
    public static final String TEXT = "text";
    public static final String REASON = "reason";
    public static final String MENU = "menu";
    public static final String ENTRY = "entry";
    public static final String MAX = "max";

    private final String json;

    ImportWarning(final String json) {
        this.json = json;
    }

    /** The name the admin knows it by. */
    public String json() {
        return this.json;
    }

    /** This warning with the values of its text. */
    public ImportWarningDto with(final Map<String, String> values) {
        return new ImportWarningDto(this.json, values);
    }
}
