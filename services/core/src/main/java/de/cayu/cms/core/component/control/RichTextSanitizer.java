package de.cayu.cms.core.component.control;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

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

    private RichTextSanitizer() {
    }

    public static String sanitize(final String html) {
        return POLICY.sanitize(html);
    }
}
