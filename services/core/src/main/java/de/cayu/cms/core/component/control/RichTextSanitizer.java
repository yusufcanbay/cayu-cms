package de.cayu.cms.core.component.control;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Allowlist for formatted text: paragraphs, line breaks, bold, italic, lists and links (http(s), mailto, tel).
 * No headings (they are components, so the outline stays correct), no images, no styles, no scripts.
 */
public final class RichTextSanitizer {

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "em", "b", "i", "ul", "ol", "li", "a")
            .allowUrlProtocols("http", "https", "mailto", "tel")
            .allowAttributes("href").onElements("a")
            .requireRelsOnLinks("noopener")
            .toFactory();
    /** A tag this text may contain — "a < b" or "<anrufen>" in plain text is no HTML. */
    private static final Pattern TAG = Pattern.compile("</?(p|br|strong|em|b|i|ul|ol|li|a)\\b[^>]*>", Pattern.CASE_INSENSITIVE);

    private RichTextSanitizer() {
    }

    public static String sanitize(final String html) {
        return POLICY.sanitize(html);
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
        return Arrays.stream(text.strip().split("\\R\\s*\\R"))
                .filter(paragraph -> !paragraph.isBlank())
                .map(paragraph -> "<p>" + escape(paragraph.strip()).replaceAll("\\R", "<br>") + "</p>")
                .collect(Collectors.joining());
    }

    private static String escape(final String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
