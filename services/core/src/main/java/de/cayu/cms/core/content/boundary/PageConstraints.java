package de.cayu.cms.core.content.boundary;

/**
 * Shared validation patterns for page input.
 */
public final class PageConstraints {

    /** Small letters and digits, words joined by single "-": "unsere-leistungen" ✓, "Leistungen" ✗, "a--b" ✗, "-a" ✗. */
    public static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";

    private PageConstraints() {
    }
}
