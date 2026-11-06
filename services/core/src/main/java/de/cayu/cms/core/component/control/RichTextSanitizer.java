package de.cayu.cms.core.component.control;

import java.util.Arrays;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

/**
 * Allowlist for formatted text: paragraphs, line breaks, bold, italic, lists and links (http(s), mailto, tel, and
 * {@code page:<id>} to a page of the website — the website puts in its address); in
 * long texts also subheadings, always kept as {@code <h3>} (the website sets their level from the block, so the
 * outline stays correct). No images, no styles, no scripts.
 */
public final class RichTextSanitizer {

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "em", "b", "i", "ul", "ol", "li", "a", "h1", "h2", "h3", "h4", "h5", "h6")
            .allowUrlProtocols("http", "https", "mailto", "tel", "page")
            .allowAttributes("href").onElements("a")
            .requireRelsOnLinks("noopener")
            .toFactory();
    /**
     * A tag this text may contain — "a < b" or "<anrufen>" in plain text is no HTML. "<", optional "/", one of the
     * allowed tag names as a whole word, anything up to ">". "<p>" ✓, "</strong>" ✓, "<a href=…>" ✓, "<anrufen>" ✗,
     * "a < b" ✗.
     */
    private static final Pattern TAG = Pattern.compile("</?(p|br|strong|em|b|i|ul|ol|li|a|h[1-6])\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    /** A heading tag as the policy writes it, without attributes; group 1 is "/" for a closing one. "<h2>" ✓, "</h4>" ✓. */
    private static final Pattern HEADING = Pattern.compile("<(/?)h[1-6]>");
    /**
     * An empty paragraph — pressed Enter for space; a screen reader says "empty" for each. "<p>", then only spaces,
     * non-breaking spaces (as character or entity) or line breaks, "</p>". "<p></p>" ✓, "<p>&nbsp;<br></p>" ✓,
     * "<p>a</p>" ✗.
     */
    private static final Pattern EMPTY_PARAGRAPH = Pattern.compile("<p>(?:\\s|&nbsp;|&#160;|\u00a0|<br\\s*/?>)*</p>");

    private RichTextSanitizer() {
    }

    /** Formatted text without subheadings: a heading becomes a paragraph. */
    public static String sanitize(final String html) {
        return sanitize(html, false);
    }

    /** Formatted text; with {@code headings} every heading level becomes {@code <h3>}, without a paragraph. */
    public static String sanitize(final String html, final boolean headings) {
        final String clean = POLICY.sanitize(html);
        final String tag = headings ? "h3" : "p";
        final String withHeadings = HEADING.matcher(clean).replaceAll("<$1" + tag + ">");
        return EMPTY_PARAGRAPH.matcher(withHeadings).replaceAll("");
    }

    /**
     * Formatted text from a value that may still be plain text (fields that were plain multi-line text before, or
     * plain text from the API): blank lines become paragraphs, single line breaks {@code <br>}. HTML stays as is.
     * Sanitize the result.
     */
    public static String fromPlain(final String text) {
        if (text == null || TAG.matcher(text).find()) {
            return text;
        }
        return paragraphs(text, RichTextSanitizer::escape);
    }

    /**
     * Text with line breaks as paragraphs, as WordPress shows it too: a blank line starts a new one, a single line break stays one ({@code <br>}).
     * {@code inside}: what happens to the text of each paragraph first — escaped when it is plain text, unchanged when it is already HTML (the
     * WordPress import, with its {@code <strong>}).
     */
    public static String paragraphs(final String text, final UnaryOperator<String> inside) {
        // \R is any line break (\n, \r\n …): a blank line (two breaks, maybe spaces between) separates paragraphs
        return Arrays.stream(text.strip().split("\\R\\s*\\R"))
                .filter(paragraph -> !paragraph.isBlank())
                .map(paragraph -> "<p>" + inside.apply(paragraph.strip()).replaceAll("\\R", "<br>") + "</p>")
                .collect(Collectors.joining());
    }

    private static String escape(final String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
