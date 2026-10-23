package de.cayu.cms.core.content.boundary;

/**
 * Shared validation patterns for page input.
 */
public final class PageConstraints {

    /** Lowercase words separated by single hyphens, e.g. {@code "unsere-leistungen"}. */
    public static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";

    /** Simplified BCP-47 tag, e.g. {@code "de"}, {@code "en-GB"}. */
    public static final String LANGUAGE = "^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$";

    private PageConstraints() {
    }
}
