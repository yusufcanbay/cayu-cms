package de.cayu.cms.core.common;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Link safety rules shared by menu, components and generator.
 */
public final class Urls {

    public static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto", "tel");
    /** A link to a page of the website: {@code page:<id>} — the website puts in its address in each language. */
    public static final String PAGE_PREFIX = "page:";
    /** Calling the website: the phone of its main address — the website puts in the number it has now ({@code tel:…}). */
    public static final String SITE_PHONE = "site:phone";
    /** Writing to the website: the mail address of its main address ({@code mailto:…}). */
    public static final String SITE_EMAIL = "site:email";
    /** The control character after the printable ASCII ones (U+007F). */
    private static final char DELETE = '\u007f';
    /**
     * The scheme at the start of an address, up to the first ":" (group 1): a letter, then letters, digits, "+", "." or
     * "-". "https://x.de" → "https", "mailto:a@b.de" → "mailto", "javascript:alert(1)" → "javascript" (then refused).
     */
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");

    private Urls() {
    }

    /** Only http(s), mailto and tel — never {@code javascript:} or {@code data:}. Relative paths starting with "/" are fine. */
    public static boolean isSafe(final String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        final String trimmed = url.strip();
        if (trimmed.startsWith("/")) {
            return isSameSitePath(trimmed);
        }
        final var matcher = SCHEME.matcher(trimmed);
        if (!matcher.find()) {
            return false;
        }
        // the scheme before the first ":": https, mailto, javascript
        final int scheme = 1;
        final String found = matcher.group(scheme).toLowerCase(Locale.ROOT);
        return SAFE_SCHEMES.contains(found);
    }

    /**
     * A path on the same website ({@code /shop/a.webp}), not one to another server: no "//" at the start, no "\" and no control character anywhere —
     * browsers read "\" as "/" and drop tabs and line breaks from addresses (WHATWG URL Standard, "basic URL parser"), so {@code /\other.example}
     * and {@code /<tab>/other.example} would become {@code //other.example}.
     */
    public static boolean isSameSitePath(final String path) {
        return path != null && path.startsWith("/") && !path.startsWith("//") && !path.contains("\\")
                && path.chars().noneMatch(character -> character < ' ' || character == DELETE);
    }

    /** A link to a page of the website ({@code page:<id>}), not an address. */
    public static boolean isPageLink(final String url) {
        return url != null && url.startsWith(PAGE_PREFIX) && TextRules.isUuid(url.substring(PAGE_PREFIX.length()));
    }

    /** A link to the phone or the mail address of the website ({@link #SITE_PHONE}, {@link #SITE_EMAIL}), not an address. */
    public static boolean isSiteContact(final String url) {
        return SITE_PHONE.equals(url) || SITE_EMAIL.equals(url);
    }

    /** The id of the page a page link leads to. */
    public static String pageIdOf(final String pageLink) {
        return pageLink.substring(PAGE_PREFIX.length());
    }
}
