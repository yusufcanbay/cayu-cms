package de.cayu.cms.core.publish.control;

/**
 * CSS classes core writes into the page itself, not the templates — the other way round than {@link ThemeClasses}: here Java writes, the CSS styles.
 * CoreClassesTest checks that the stylesheet has each of them, so a class renamed on one side is noticed.
 */
final class CoreClasses {

    /** On {@code <body>} of every page: the base styles (basis/theme.css — every theme builds on it). */
    static final String BODY = "cayu-body";
    /** On {@code <body>} when the header stays at the top while scrolling (basis/theme.css, the others build on it). */
    static final String STICKY_HEADER = "cayu-header-sticky";
    /** On {@code <body>} of a page whose header lies see-through on the photo it starts with — then without a colour of its own. */
    static final String HEADER_ON_PHOTO = "cayu-header-on-photo";
    /**
     * On {@code <body>} beside the header in the main colour when the design shows the chosen colour itself (scheme "brand"): the header then has it
     * too, like the tiles — the palette's own main colour is a darker one there (a yellow's is brown).
     */
    static final String BRAND_HEADER = "cayu-header-tone-brand";
    /** Around a block in the editor preview (editor-frame.css of the admin). */
    static final String EDIT_BLOCK = "cayu-edit-block";
    /**
     * The note behind a link that leaves the easy-language part ("in Alltags-Sprache"). Not styled on purpose: it is read as part of the link text, in
     * the same size and colour.
     */
    static final String LINK_NOTE = "cayu-link-note";

    private CoreClasses() {
    }
}
