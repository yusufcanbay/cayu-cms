package de.cayu.cms.core.publish.control;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.entity.PageType;

import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * URL rules of the public site. The default language lives at the root, other languages below
 * {@code /<language>/}; the easy-language variant below {@code <language prefix>/<easy segment>/}
 * (e.g. {@code /leichte-sprache/}); posts below {@code .../blog/}.
 */
public final class SitePaths {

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

    /** List of all posts of a view: {@code …/blog/}. */
    public String blog(final String view) {
        return this.prefix(view) + "/blog/";
    }

    /** Search page of a view: {@code …/search/}, its index next to it ({@code …/search/index.json}). */
    public String search(final String view) {
        return this.prefix(view) + "/search/";
    }

    /** Static page after sending a form: {@code …/form/<id>/sent/} (thank you) or {@code …/form/<id>/failed/}. */
    public String formResult(final UUID formId, final String view, final boolean sent) {
        return this.prefix(view) + "/form/" + formId + (sent ? "/sent/" : "/failed/");
    }

    private String prefix(final String view) {
        final String language = Languages.base(view);
        String prefix = language.equals(this.defaultLanguage) ? "" : "/" + language.toLowerCase();
        if (Languages.isEasy(view)) {
            prefix += "/" + this.easySegment.apply(language);
        }
        return prefix;
    }
}
