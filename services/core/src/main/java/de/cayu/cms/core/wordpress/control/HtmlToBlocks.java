package de.cayu.cms.core.wordpress.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.RichTextSanitizer;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.media.boundary.MediaUpdateDto;
import de.cayu.cms.core.wordpress.boundary.ImportWarningDto;

/**
 * Turns the content of a WordPress page or post into CaYu blocks: headings, text (paragraphs, lists, links) and
 * images; a horizontal line becomes a divider. What CaYu has no component for is left out and reported: shortcodes,
 * embedded content of other servers (would load from there — against "nothing from other servers"), forms, scripts.
 * Tables become text, one paragraph per row. The text itself is sanitized again when the page is saved.
 */
public final class HtmlToBlocks {

    /** Below the 20 000 characters of a text field, split at paragraphs. */
    private static final int TEXT_BLOCK_LENGTH = 15_000;
    /** The components a post becomes and their fields: text (formatted), image (the medium and its description). */
    /** HTML of WordPress: images, their address and description, links. */
    private static final String IMG = "img";
    static final String SRC = "src";
    private static final String ALT_ATTRIBUTE = "alt";
    private static final String HREF = "href";
    /** Longest heading taken over from WordPress — longer ones are cut with "…". */
    static final int HEADING_LENGTH = 200;
    /** Longest image description and caption taken over, as for a medium in the admin — longer ones are cut with "…". */
    static final int ALT_LENGTH = MediaUpdateDto.MAX_ALT_TEXT;
    /**
     * A WordPress shortcode: "[", optional "/" (group 1, a closing one), its name (group 2: a small letter, then small
     * letters, digits, "_" or "-" — as WordPress and its plugins name them), optionally a space and anything up to "]".
     * "[gallery ids=1,2]" ✓, "[/caption]" ✓, "[contact-form-7 id=5]" ✓, "[1]" ✗, "[[Name]]" ✗, and text in brackets
     * written by people ✗: "[Example Area 1]", "[Name]" (WordPress shows those as they are — found in a real export).
     */
    private static final Pattern SHORTCODE = Pattern.compile("\\[(/?)([a-z][a-z0-9_-]*)(?:\\s[^\\]]*)?]");
    /**
     * An opening block tag anywhere — then WordPress' text has its paragraphs already. "<", one of the names, then a
     * space, ">" or "/" (so "<p>" ✓, "<p class=…>" ✓, "<pre>" ✓, but "<picture>" ✗ and "<hr/>" ✓). Any case.
     */
    private static final Pattern BLOCK_TAG = Pattern.compile("<(p|h[1-6]|ul|ol|div|figure|blockquote|table|hr|pre)[\\s>/]",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> TEXT_ELEMENTS = Set.of("p", "ul", "ol", "blockquote", "pre", "address");
    /**
     * A list of posts WordPress fills in when it shows the page: the block "query" (with everything inside it, the template of one post) or
     * "latest-posts", with its settings as JSON (group 1). "<!-- wp:query {"query":{"perPage":3}} --> … <!-- /wp:query -->" ✓,
     * "<!-- wp:latest-posts {"postsToShow":5} /-->" ✓, "<!-- wp:paragraph -->" ✗. The settings are at most 2000 characters, and a list ends
     * before the next one starts (lists are not nested): a prepared file with many unclosed lists cannot keep the search busy for hours.
     */
    private static final Pattern POST_LIST = Pattern.compile(
            "<!--\\s*wp:query(\\s+\\{[^>]{0,2000}?})?\\s*-->(?:(?!<!--\\s*wp:query\\s).)*?<!--\\s*/wp:query\\s*-->|<!--\\s*wp:latest-posts(\\s+\\{[^>]{0,2000}?})?\\s*/-->",
            Pattern.DOTALL);
    /** Where the posts were — one CaYu block for all lists of a page (a gallery of three columns is one list here). */
    private static final String POSTS = "cayu-posts";
    private static final String COUNT = "data-count";
    /** What WordPress shows of "latest-posts" without a number of its own. */
    private static final int LATEST_POSTS_SHOWN = 5;
    /** A "query" without a number: one row here. */
    private static final int QUERY_POSTS_SHOWN = 3;
    /** CaYu shows 3, 6 or 9 latest posts. */
    private static final List<Integer> COUNTS = List.of(3, 6, 9);
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Set<String> DROPPED = Set.of("iframe", "video", "audio", "embed", "object", "script", "style",
            "form", "noscript", "canvas", "svg");

    /** Blocks plus what was left out (in German, shown to the person importing). */
    public record Result(ArrayNode blocks, List<ImportWarningDto> warnings) {
    }

    private final String language;
    private final String oldSiteHost;
    private final Function<String, String> imageIds;
    private final Function<URI, String> addresses;
    private final ArrayNode blocks = JsonNodeFactory.instance.arrayNode();
    private final List<ImportWarningDto> warnings = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private int counter;

    /**
     * @param language    view the texts go into
     * @param oldSiteUrl  address of the WordPress site — links to it become links within the new site
     * @param imageIds    image address → id of the imported medium, or null if it could not be taken over
     * @param addresses   a link to the old site → the address of that page or post in CaYu, or null if it has none there
     */
    private HtmlToBlocks(final String language, final String oldSiteUrl, final Function<String, String> imageIds, final Function<URI, String> addresses) {
        this.language = language;
        this.oldSiteHost = host(oldSiteUrl);
        this.imageIds = imageIds;
        this.addresses = addresses;
    }

    public static Result convert(final String html, final String language, final String oldSiteUrl,
                                 final Function<String, String> imageIds, final Function<URI, String> addresses) {
        final HtmlToBlocks converter = new HtmlToBlocks(language, oldSiteUrl, imageIds, addresses);
        // relative addresses (/wp-content/…) are read against the old site
        final String withPosts = postLists(html == null ? "" : html);
        final Document document = Jsoup.parseBodyFragment(converter.withoutShortcodes(autoParagraphs(withPosts)),
                oldSiteUrl == null ? "" : oldSiteUrl);
        // as written, without the line breaks and indentation jsoup adds for reading
        document.outputSettings().prettyPrint(false);
        converter.walk(document.body());
        converter.flushText();
        return new Result(converter.blocks, converter.warnings);
    }

    /** Every list of posts WordPress fills in out, one place for CaYu's latest posts where the first was — with as many as all lists showed. */
    static String postLists(final String html) {
        // the whole list, the settings of a query, of latest-posts
        final int whole = 0;
        final int query = 1;
        final int latest = 2;
        final Matcher list = POST_LIST.matcher(html);
        int count = 0;
        while (list.find()) {
            if (list.group(whole).contains("wp:latest-posts")) {
                count += settings(list.group(latest)).path("postsToShow").asInt(LATEST_POSTS_SHOWN);
            } else {
                count += settings(list.group(query)).path("query").path("perPage").asInt(QUERY_POSTS_SHOWN);
            }
        }
        if (count == 0) {
            return html;
        }
        final int shown = count;
        final StringBuilder result = new StringBuilder();
        list.reset();
        boolean first = true;
        while (list.find()) {
            final String replacement;
            if (first) {
                replacement = "<" + POSTS + " " + COUNT + "=\"" + countOf(shown) + "\"></" + POSTS + ">";
            } else {
                replacement = "";
            }
            list.appendReplacement(result, Matcher.quoteReplacement(replacement));
            first = false;
        }
        list.appendTail(result);
        return result.toString();
    }

    /** The count of the marker made above — or, for a {@value #POSTS} that was in the WordPress content itself, the smallest one. */
    private static int postCount(final String count) {
        try {
            return countOf(Integer.parseInt(count));
        } catch (final NumberFormatException exception) {
            // not one of ours: no count, the smallest choice
            return COUNTS.getFirst();
        }
    }

    /** 3, 6 or 9 — the next that shows them all, at most 9. */
    private static int countOf(final int count) {
        for (final int option : COUNTS) {
            if (count <= option) {
                return option;
            }
        }
        return COUNTS.getLast();
    }

    private static JsonNode settings(final String json) {
        if (json == null) {
            return JSON.createObjectNode();
        }
        try {
            return JSON.readTree(json.strip());
        } catch (final JacksonException exception) {
            // broken settings: the defaults of WordPress
            return JSON.createObjectNode();
        }
    }

    /**
     * The classic editor stores text without {@code <p>} — WordPress adds them only when showing the page: an empty
     * line starts a paragraph, a line break stays one.
     */
    static String autoParagraphs(final String html) {
        if (BLOCK_TAG.matcher(html).find()) {
            return html;
        }
        // already HTML (<strong>, <a>): nothing escaped
        return RichTextSanitizer.paragraphs(html, UnaryOperator.identity());
    }

    private String withoutShortcodes(final String html) {
        // the parts of a SHORTCODE
        // "/" of a closing shortcode, else empty
        final int closing = 1;
        // its name: gallery
        final int name = 2;
        final Matcher matcher = SHORTCODE.matcher(html);
        final StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            // reported once, at its opening
            if (matcher.group(closing).isEmpty()) {
                this.warn(ImportWarning.SHORTCODE_REMOVED.with(Map.of(ImportWarning.NAME, matcher.group(name))));
            }
            matcher.appendReplacement(result, "");
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private void walk(final Element parent) {
        for (final Node node : parent.childNodes()) {
            if (node instanceof TextNode textNode) {
                if (!textNode.isBlank()) {
                    this.text.append(paragraph(textNode.outerHtml().strip()));
                }
            } else if (node instanceof Element element) {
                this.element(element);
            }
        }
    }

    private void element(final Element element) {
        final String tag = element.normalName();
        if (DROPPED.contains(tag)) {
            this.warn(this.describeDropped(element));
        } else if (TextRules.isHeadingTag(tag)) {
            this.heading(element, Math.clamp(tag.charAt(1) - '0', 2, 4));
        } else if (POSTS.equals(tag)) {
            this.flushText();
            this.latestPosts(postCount(element.attr(COUNT)));
        } else if ("hr".equals(tag)) {
            this.flushText();
            this.block(Components.DIVIDER, JsonNodeFactory.instance.objectNode());
        } else if (IMG.equals(tag)) {
            this.image(element, null);
        } else if ("figure".equals(tag) && element.selectFirst(IMG) != null) {
            final Element caption = element.selectFirst("figcaption");
            element.select(IMG).forEach(img -> this.image(img, caption == null ? null : caption.text()));
        } else if ("table".equals(tag)) {
            this.table(element);
        } else if (TEXT_ELEMENTS.contains(tag)) {
            this.textElement(element);
        } else {
            // div, section, figure without image, span …: only their content counts
            this.walk(element);
        }
    }

    /** Paragraphs and lists stay text; images inside them become own blocks (the text around them stays). */
    private void textElement(final Element element) {
        final List<Element> images = new ArrayList<>(element.select(IMG));
        element.select(String.join(", ", DROPPED)).forEach(dropped -> {
            this.warn(this.describeDropped(dropped));
            dropped.remove();
        });
        images.forEach(Element::remove);
        // an image alone in a link to its large version: the link goes too
        element.select("a").forEach(link -> {
            if (link.text().isBlank() && link.children().isEmpty()) {
                link.remove();
            }
        });
        this.rewriteLinks(element);
        if (!element.text().isBlank()) {
            final String tag = element.normalName();
            if ("p".equals(tag) || "ul".equals(tag) || "ol".equals(tag)) {
                this.text.append(element.outerHtml());
            } else {
                // quote, preformatted, address: their paragraphs, or their text as one paragraph
                final boolean hasParagraphs = element.children().stream().anyMatch(child -> TEXT_ELEMENTS.contains(child.normalName()));
                this.text.append(hasParagraphs ? element.html() : paragraph(element.html()));
            }
            if (this.text.length() > TEXT_BLOCK_LENGTH) {
                this.flushText();
            }
        }
        images.forEach(img -> this.image(img, null));
    }

    private void heading(final Element element, final int level) {
        final String heading = element.text().strip();
        if (heading.isEmpty()) {
            return;
        }
        this.flushText();
        final ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.putObject(Components.FIELD_TEXT).put(this.language, cut(heading, HEADING_LENGTH));
        data.put(Components.FIELD_LEVEL, level);
        this.block(Components.HEADING, data);
    }

    private void image(final Element img, final String caption) {
        final String src = img.absUrl(SRC).isEmpty() ? img.attr(SRC) : img.absUrl(SRC);
        if (src.isBlank()) {
            return;
        }
        this.flushText();
        final String mediaId = this.imageIds.apply(src);
        if (mediaId == null) {
            this.warn(ImportWarning.IMAGE_NOT_TAKEN.with(Map.of(ImportWarning.ADDRESS, src)));
            return;
        }
        final ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.put(Components.FIELD_IMAGE, mediaId);
        final String alt = img.attr(ALT_ATTRIBUTE).strip();
        if (!alt.isEmpty()) {
            data.putObject(ComponentValidator.ALT).put(this.language, cut(alt, ALT_LENGTH));
        }
        if (caption != null && !caption.isBlank()) {
            data.putObject("caption").put(this.language, cut(caption.strip(), ALT_LENGTH));
        }
        this.block(Components.IMAGE, data);
    }

    /** One paragraph per row, cells separated by a dash — CaYu has no table component. */
    private void table(final Element table) {
        this.warn(ImportWarning.TABLE_AS_TEXT.with(Map.of()));
        for (final Element row : table.select("tr")) {
            final List<String> cells = row.select("th, td").stream().map(Element::text).filter(cell -> !cell.isBlank()).toList();
            if (!cells.isEmpty()) {
                this.text.append(paragraph(Entities.escape(String.join(" – ", cells))));
            }
        }
    }

    /**
     * Links to the old site: to a page or post that came along → its address in CaYu (WordPress' "/2010/09/10/gallery/" is "/blog/gallery/" here);
     * to anything else there (a file, an attachment page, a category) → plain text: the old site goes away, a link would lead nowhere.
     */
    private void rewriteLinks(final Element element) {
        if (this.oldSiteHost == null) {
            return;
        }
        for (final Element link : element.select("a[href]")) {
            final String absolute = link.absUrl(HREF);
            final URI uri;
            if (absolute.isEmpty()) {
                uri = parse(link.attr(HREF));
            } else {
                uri = parse(absolute);
            }
            if (uri == null || uri.getHost() == null || !withoutWww(this.oldSiteHost).equals(withoutWww(uri.getHost()))) {
                continue;
            }
            final String address = this.addresses.apply(uri);
            if (address == null) {
                this.warn(ImportWarning.OLD_SITE_LINK.with(Map.of(ImportWarning.TEXT, link.text().strip())));
                link.unwrap();
            } else {
                link.attr(HREF, address + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment()));
            }
        }
    }

    private static String withoutWww(final String host) {
        final String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }

    private void flushText() {
        if (this.text.isEmpty()) {
            return;
        }
        final ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.putObject(Components.FIELD_TEXT).put(this.language, this.text.toString());
        this.block(Components.TEXT, data);
        this.text.setLength(0);
    }

    /** CaYu's latest posts — WordPress' lists of posts, which it filled in when it showed the page. */
    private void latestPosts(final int count) {
        final ObjectNode data = JsonNodeFactory.instance.objectNode().put("selection", "latest");
        this.block(Components.LATEST_POSTS, data);
        ((ObjectNode) this.blocks.get(this.blocks.size() - 1)).putObject(BlockJson.OPTIONS).put("count", count);
    }

    private void block(final String type, final ObjectNode data) {
        final ObjectNode block = this.blocks.addObject();
        block.put(BlockJson.TYPE, type);
        block.put(BlockJson.ID, "wp" + (++this.counter));
        block.set(BlockJson.DATA, data);
    }

    private ImportWarningDto describeDropped(final Element element) {
        final String host = host(element.attr(SRC));
        if (host == null) {
            return ImportWarning.EMBED_REMOVED.with(Map.of(ImportWarning.ELEMENT, element.normalName()));
        }
        return ImportWarning.EMBED_REMOVED_FROM.with(Map.of(ImportWarning.ELEMENT, element.normalName(), ImportWarning.HOST, host));
    }

    private void warn(final ImportWarningDto warning) {
        if (!this.warnings.contains(warning)) {
            this.warnings.add(warning);
        }
    }

    /** The text if it fits, otherwise cut to {@code length} characters with "…" as the last one. */
    static String cut(final String text, final int length) {
        return text.length() <= length ? text : text.substring(0, length - 1).strip() + "…";
    }

    private static URI parse(final String url) {
        try {
            final String address = TextRules.strippedOrNull(url);
        if (address == null) {
            return null;
        }
        return URI.create(address);
        } catch (final IllegalArgumentException _) {
            // a broken address in the post: the link is kept as it is
            return null;
        }
    }

    private static String host(final String url) {
        final URI uri = parse(url);
        if (uri == null || uri.getHost() == null) {
            return null;
        }
        return uri.getHost().toLowerCase(Locale.ROOT);
    }

    /** The text as a paragraph: "<p>…</p>". */
    private static String paragraph(final String html) {
        return "<p>" + html + "</p>";
    }
}
