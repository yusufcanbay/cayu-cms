package de.cayu.cms.core.publish.control;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.entity.PageType;

import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * URL rules of the public site. The default language lives at the root, other languages below
 * {@code /<language>/}; the easy-language variant below {@code <language prefix>/<easy segment>/}
 * (e.g. {@code /leichte-sprache/}); posts below {@code .../blog/}.
 */
public final class SitePaths {

    private static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto", "tel");
    private static final Pattern SCHEME = Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*):");

    private final String defaultLanguage;
    private final UnaryOperator<String> easySegment;

    /**
     * @param easySegment language → URL segment of its easy-language variant, e.g. {@code de → leichte-sprache}
     */
    public SitePaths(final String defaultLanguage, final UnaryOperator<String> easySegment) {
        this.defaultLanguage = defaultLanguage;
        this.easySegment = easySegment;
    }

    public String home(final String view) {
        return this.prefix(view) + "/";
    }

    /** {@code slug} is the slug of the base language (the easy variant has none of its own). */
    public String of(final PageType type, final String slug, final String view) {
        final String section = type == PageType.POST ? "/blog" : "";
        return this.prefix(view) + section + "/" + slug + "/";
    }

    private String prefix(final String view) {
        final String language = Languages.base(view);
        String prefix = language.equals(this.defaultLanguage) ? "" : "/" + language.toLowerCase();
        if (Languages.isEasy(view)) {
            prefix += "/" + this.easySegment.apply(language);
        }
        return prefix;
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
}
