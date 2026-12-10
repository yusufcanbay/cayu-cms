package de.cayu.cms.core.extension.control;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.owasp.html.AttributePolicy;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

/**
 * What CaYu takes from the HTML of a block of a program next to CaYu: headings, text, lists, links, pictures in sections and figures — no scripts,
 * no styles, no forms, no frames. Classes only of CaYu ({@code cayu-…}), so the program uses the look of the theme; pictures only from the same
 * website ({@code /shop/…}), never from another server (no data goes out, leitplanke 4).
 */
public final class ExtensionHtml {

    /** The prefix of every class CaYu's themes style. */
    private static final String CLASS_PREFIX = "cayu-";
    /** Whitespace between classes and between the parts of a srcset entry. */
    private static final Pattern SPACES = Pattern.compile("\\s+");
    /** An id or a list of them as aria-labelledby names: a letter, then up to 80 letters, digits, "-", "_" (✓ {@code shop-p1}; ✗ {@code 1a}, {@code a"b}). */
    private static final Pattern ID = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,80}$");
    /** A width or height in pixels: up to 5 digits (✓ {@code 640}; ✗ {@code 50%}, {@code 1e9}). */
    private static final Pattern PIXELS = Pattern.compile("^[0-9]{1,5}$");
    /** The sizes of a picture: lengths, media conditions, commas, up to 200 characters (✓ {@code (min-width: 40em) 33vw, 100vw}; ✗ {@code url(x)}, {@code a;b}). */
    private static final Pattern SIZES = Pattern.compile("^[a-z0-9 ().,:%-]{1,200}$");
    /** The type of a source: an image type, its name up to 30 characters (✓ {@code image/webp}; ✗ {@code text/html}). */
    private static final Pattern IMAGE_TYPE = Pattern.compile("^image/[a-z0-9.+-]{1,30}$");
    private static final String LIST_ROLE = "list";
    private static final String[] HEADINGS = {"h2", "h3", "h4", "h5", "h6"};
    private static final String[] PICTURES = {"source", "img"};
    private static final String IMG = "img";

    /** Only classes of CaYu; none left → no class attribute. */
    private static final AttributePolicy CLASSES = (element, attribute, value) -> {
        final String kept = Arrays.stream(SPACES.split(value.strip())).filter(name -> name.startsWith(CLASS_PREFIX) && ID.matcher(name).matches())
                .collect(Collectors.joining(" "));
        return kept.isEmpty() ? null : kept;
    };
    private static final AttributePolicy IDS = (element, attribute, value) -> Arrays.stream(SPACES.split(value.strip())).allMatch(id -> ID.matcher(id).matches())
            ? value.strip() : null;
    private static final AttributePolicy SAME_SITE = (element, attribute, value) -> sameSite(value) ? value : null;
    /** Every picture of a srcset ("/a.webp 640w, /b.webp 1280w") from the same website. */
    private static final AttributePolicy SAME_SITE_SET = (element, attribute, value) -> Arrays.stream(value.split(","))
            .allMatch(entry -> sameSite(SPACES.split(entry.strip())[0])) ? value : null;

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements(HEADINGS).allowElements("p", "ul", "ol", "li", "a", "section", "picture", "figure", "figcaption", "div",
                    "span", "strong", "em", "br").allowElements(PICTURES)
            .allowAttributes("class").matching(CLASSES).globally()
            .allowAttributes("id").matching(IDS).onElements(HEADINGS)
            .allowAttributes("aria-labelledby").matching(IDS).onElements("section")
            .allowAttributes("role").matching((element, attribute, value) -> LIST_ROLE.equals(value) ? value : null).onElements("ul", "ol")
            .allowUrlProtocols("http", "https", "mailto", "tel")
            .allowAttributes("href", "aria-label").onElements("a")
            .requireRelsOnLinks("noopener")
            .allowAttributes("type").matching(IMAGE_TYPE).onElements("source")
            .allowAttributes("srcset").matching(SAME_SITE_SET).onElements(PICTURES)
            .allowAttributes("sizes").matching(SIZES).onElements(PICTURES)
            .allowAttributes("src").matching(SAME_SITE).onElements(IMG)
            .allowAttributes("alt").onElements(IMG)
            .allowAttributes("width", "height").matching(PIXELS).onElements(IMG)
            .allowAttributes("loading").matching(false, "lazy", "eager").onElements(IMG)
            .toFactory();

    private ExtensionHtml() {
    }

    /** The HTML as the website may show it. */
    public static String clean(final String html) {
        return POLICY.sanitize(html);
    }

    /** A path on the same website ("/shop/p1.webp"), not one to another server ("//other.example/x", "https://…"). */
    private static boolean sameSite(final String path) {
        return path.startsWith("/") && !path.startsWith("//") && !path.contains("\\");
    }
}
