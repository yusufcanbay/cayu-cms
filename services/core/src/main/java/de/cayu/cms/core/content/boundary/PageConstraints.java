package de.cayu.cms.core.content.boundary;

/**
 * Shared validation patterns for page input.
 */
public final class PageConstraints {

    /** Small letters and digits, words joined by single "-": "unsere-leistungen" ✓, "Leistungen" ✗, "a--b" ✗, "-a" ✗. */
    public static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";

    /** Upper bound of language views per page. */
    public static final int MAX_TRANSLATIONS = 20;

    private PageConstraints() {
    }
}
