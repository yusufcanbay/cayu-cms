package de.cayu.cms.core.publish.control;

/**
 * CSS classes core writes into the page itself, not the templates — the other way round than {@link ThemeClasses}: here Java writes, the CSS styles.
 * CoreClassesTest checks that the stylesheet has each of them, so a class renamed on one side is noticed.
 */
final class CoreClasses {

    /** On {@code <body>} of every page: the base styles (klar/theme.css — the other themes build on it). */
    static final String BODY = "cayu-body";
    /** On {@code <body>} when the header stays at the top while scrolling (klar/theme.css, the others build on it). */
    static final String STICKY_HEADER = "cayu-header-sticky";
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
