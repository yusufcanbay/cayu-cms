package de.cayu.cms.core.common;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Link safety rules shared by menu, components and generator.
 */
public final class Urls {

    public static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto", "tel");
    /** A link to a page of the website: {@code page:<id>} — the website puts in its address in each language. */
    public static final String PAGE_PREFIX = "page:";
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");
    private static final Pattern PAGE_LINK = Pattern.compile("^page:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private Urls() {
    }

    /** Only http(s), mailto and tel — never {@code javascript:} or {@code data:}. Relative paths starting with "/" are fine. */
    public static boolean isSafe(final String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        final String trimmed = url.strip();
        if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
            return true;
        }
        final var matcher = SCHEME.matcher(trimmed);
        return matcher.find() && SAFE_SCHEMES.contains(matcher.group(1).toLowerCase());
    }

    /** A link to a page of the website ({@code page:<id>}), not an address. */
    public static boolean isPageLink(final String url) {
        return url != null && PAGE_LINK.matcher(url).matches();
    }

    /** The id of the page a page link leads to. */
    public static String pageIdOf(final String pageLink) {
        return pageLink.substring(PAGE_PREFIX.length());
    }
}
