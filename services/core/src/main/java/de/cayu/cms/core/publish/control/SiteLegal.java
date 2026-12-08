package de.cayu.cms.core.publish.control;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.internal.StringUtil;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * The legal texts of the website for another program under the same domain ({@code assets/legal-<lang>.json}, e.g. a shop, which puts
 * them into its order mail): terms and right of withdrawal with address, title and plain text, privacy with address and title only.
 * Made from the pages of the same publish, so file and pages never differ. A kind is missing when no page is chosen for it or the page is
 * not published in that language.
 */
final class SiteLegal {

    /** Version of the file format — changed format → count up (others read it). */
    static final int FORMAT = 1;

    /** Where the file goes: {@code assets/legal-de.json}. */
    static final String FILE_PREFIX = "legal-";
    private static final String HREF = "href";
    private static final String TITLE = "title";
    /** A blank line between blocks of text. */
    private static final String BLOCK_GAP = "\n\n";
    private static final String LIST_ITEM = "- ";
    private static final String ITEM = "li";

    private SiteLegal() {
    }

    /** The file for one language, in a fixed order (terms, withdrawal, privacy). */
    static Map<String, Object> of(final SiteModel model, final String language, final Map<String, byte[]> files) {
        final Map<String, Object> legal = new LinkedHashMap<>();
        legal.put("format", FORMAT);
        legal.put("lang", language);
        for (final Map.Entry<String, String> chosen : model.legalPages().entrySet()) {
            final String kind = chosen.getKey();
            for (final SiteModel.PageView page : model.pages()) {
                if (page.pageId().equals(chosen.getValue()) && page.view().equals(language)) {
                    legal.put(kind, entry(kind, page, files));
                }
            }
        }
        return legal;
    }

    private static Map<String, Object> entry(final String kind, final SiteModel.PageView page, final Map<String, byte[]> files) {
        final Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(HREF, page.path());
        entry.put(TITLE, page.title());
        // privacy: the program only links to it, the customer reads it on the website
        if (!FrameSettings.PRIVACY.equals(kind)) {
            final byte[] html = files.get(page.path().substring(1) + SiteRenderer.INDEX_HTML);
            entry.put("text", html == null ? "" : text(new String(html, StandardCharsets.UTF_8)));
        }
        return entry;
    }

    /** The content of the page ({@code <main>}) as plain text: headings and paragraphs as blocks, list items with "- ", links with address. */
    static String text(final String html) {
        final Element main = Jsoup.parse(html).selectFirst("main");
        if (main == null) {
            return "";
        }
        final StringBuilder text = new StringBuilder();
        boolean afterItem = false;
        for (final Element block : main.select("h1, h2, h3, h4, h5, h6, p, li")) {
            // a paragraph inside a list item is already part of the item
            if (block.tagName().equals("p") && block.closest(ITEM) != null) {
                continue;
            }
            final String line = inline(block).strip();
            if (line.isEmpty()) {
                continue;
            }
            final boolean item = block.tagName().equals(ITEM);
            if (!text.isEmpty()) {
                // items of a list stay together, everything else is a block of its own
                if (item && afterItem) {
                    text.append('\n');
                } else {
                    text.append(BLOCK_GAP);
                }
            }
            if (item) {
                text.append(LIST_ITEM);
            }
            text.append(line);
            afterItem = item;
        }
        return text.toString();
    }

    /** The text of an element with spaces collapsed; a link to elsewhere gets its address in brackets. */
    private static String inline(final Element element) {
        final StringBuilder line = new StringBuilder();
        for (final Node node : element.childNodes()) {
            if (node instanceof final TextNode textNode) {
                line.append(textNode.text());
            } else if (node instanceof final Element child && !child.is("ul, ol")) {
                // a list inside an item: its items are blocks of their own
                line.append(child.tagName().equals("br") ? " " : inline(child));
                final String href = child.attr(HREF);
                if (child.tagName().equals("a") && !href.isEmpty() && !href.equals(child.text().strip())) {
                    line.append(" (").append(href).append(')');
                }
            }
        }
        return StringUtil.normaliseWhitespace(line.toString());
    }
}
