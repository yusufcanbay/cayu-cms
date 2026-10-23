package de.cayu.cms.core.common;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Link safety rules shared by menu, components and generator.
 */
public final class Urls {

    public static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto", "tel");
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");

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
}
