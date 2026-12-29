package de.cayu.cms.core.component.control;

/**
 * Names of the components ({@code components/<type>.json}) and of their fields that core reads or writes itself — the accessibility statement, the
 * WordPress import, the header and footer of the website, the check of a page. ComponentsTest checks every one against the component files, so a
 * renamed component or field fails there and not on a website. The contact box has its own: {@link ContactField}.
 */
public final class Components {

    // the types of the blocks
    public static final String TEXT = "text";
    public static final String HEADING = "heading";
    public static final String IMAGE = "image";
    public static final String DIVIDER = "divider";
    /** The large picture at the top of a page. */
    public static final String HERO = "hero";
    public static final String FORM = "form";
    public static final String OPENING_HOURS = "opening-hours";
    public static final String EVENTS = "events";
    public static final String LATEST_POSTS = "latest-posts";
    /** The bank account for donations. */
    public static final String DONATION = "donation";
    /** Short notes that take themselves off the website. */
    public static final String PINBOARD = "pinboard";

    // their fields
    /** The text of a text block, a heading or the hero. */
    public static final String FIELD_TEXT = "text";
    /** The heading above a block (form, opening hours, events, latest posts, hero). */
    public static final String FIELD_HEADING = "heading";
    /** 2 to 4: {@code <h2>} to {@code <h4>}. */
    public static final String FIELD_LEVEL = "level";
    /** The medium of an image block. */
    public static final String FIELD_IMAGE = "image";
    /** The id of the form a form block shows. */
    public static final String FIELD_FORM = "form";
    /** The id of a further target of a form block (another address, another webhook). */
    public static final String FIELD_TARGET = "target";
    /** The days of the opening hours. */
    public static final String FIELD_DAYS = "days";
    /** The dates of an events block. */
    public static final String FIELD_EVENTS = "events";
    /** The posts chosen by hand in the latest-posts block. */
    public static final String FIELD_POSTS = "posts";

    private Components() {
    }
}
