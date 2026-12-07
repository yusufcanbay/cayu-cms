package de.cayu.cms.core.publish.control;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * The frame of the website for pages that are made elsewhere but live under the same domain ({@code assets/frame-<lang>.json}): the
 * header and footer as on every page, the stylesheets and classes — another program puts its own {@code <main>} in between and looks
 * like the website. Written on every publish, one file per language; the links of the language menu are placeholders
 * ({@link #languageHref}), which that program replaces with its own pages in the other languages.
 */
final class SiteFrame {

    /** Version of the file format — changed format → count up (others read it). */
    static final int FORMAT = 1;

    /** Where the file goes: {@code assets/frame-de.json}. */
    static final String FILE_PREFIX = "frame-";
    static final String FILE_SUFFIX = ".json";
    private static final String CLASS = "class";

    private SiteFrame() {
    }

    /** Placeholder for the address of the page in another language, e.g. {@code {{lang-href:en}}}. */
    static String languageHref(final String language) {
        return "{{lang-href:" + language + "}}";
    }

    /** The parts of a page without content (the layout, rendered without blocks) — in a fixed order, the file stays the same. */
    static Map<String, Object> of(final String html, final String language, final String siteName) {
        final Document page = Jsoup.parse(html);
        final Element skipLink = page.selectFirst("body > .cayu-skip-link");
        final Element header = page.selectFirst("body > header");
        final Element footer = page.selectFirst("body > footer");
        final Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("format", FORMAT);
        frame.put("lang", language);
        frame.put("siteName", siteName);
        frame.put("htmlClasses", page.child(0).attr(CLASS));
        frame.put("bodyClasses", page.body().attr(CLASS));
        frame.put("stylesheets", hrefs(page, "head > link[rel=stylesheet]", "href"));
        frame.put("scripts", hrefs(page, "head > script[src]", "src"));
        frame.put("header", outer(skipLink) + outer(header));
        frame.put("footer", outer(footer));
        return frame;
    }

    private static List<String> hrefs(final Document page, final String query, final String attribute) {
        return page.select(query).stream().map(element -> element.attr(attribute)).toList();
    }

    private static String outer(final Element element) {
        return element == null ? "" : element.outerHtml();
    }
}
