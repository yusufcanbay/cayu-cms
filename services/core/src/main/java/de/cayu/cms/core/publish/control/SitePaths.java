package de.cayu.cms.core.publish.control;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageType;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * URL rules of the public site. Pages in the default language live at the root, others below
 * {@code /<language>/}; posts below {@code /blog/}.
 */
public final class SitePaths {

    private static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto", "tel");
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");

    private SitePaths() {
    }

    public static String home(final String language, final String defaultLanguage) {
        return prefix(language, defaultLanguage) + "/";
    }

    public static String of(final Page page, final String defaultLanguage) {
        final String section = page.getType() == PageType.POST ? "/blog" : "";
        return prefix(page.getLanguage(), defaultLanguage) + section + "/" + page.getSlug() + "/";
    }

    /** Only http(s), mailto and tel — never {@code javascript:} or {@code data:}. Relative paths starting with "/" are fine. */
    public static boolean isSafeExternalUrl(final String url) {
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

    private static String prefix(final String language, final String defaultLanguage) {
        if (language.equals(defaultLanguage)) {
            return "";
        }
        return "/" + language;
    }
}
