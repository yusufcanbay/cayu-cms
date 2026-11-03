package de.cayu.cms.core.publish.control;

import java.util.Map;

import io.quarkus.qute.TemplateExtension;

import de.cayu.cms.core.common.Languages;

/**
 * Helpers for block templates.
 */
@TemplateExtension
public class SiteTemplateExtensions {

    /**
     * Text of a translatable field ({@code {"de": "...", "en": "..."}}) in the given view, e.g.
     * {@code {data.text.or('').tr(view)}}. The easy-language view falls back to its language; a plain string is
     * returned as is; anything else becomes empty.
     */
    static Object tr(final Object value, final String view) {
        if (value instanceof final Map<?, ?> texts) {
            Object text = texts.get(view);
            if (text == null && Languages.isEasy(view)) {
                text = texts.get(Languages.base(view));
            }
            return text instanceof String ? text : "";
        }
        return value instanceof String ? value : "";
    }

    /**
     * Subheadings of a formatted text (saved as {@code <h3>}) on the level below the block's heading: {@code h3}
     * under a heading, otherwise {@code h2} right below the page title — so the outline has no gaps, e.g.
     * {@code {data.text.or('').tr(view).subheadings(heading).raw}}.
     */
    static String subheadings(final Object html, final String blockHeading) {
        final String text = html instanceof final String string ? string : "";
        if (blockHeading != null && !blockHeading.isBlank()) {
            return text;
        }
        return text.replace("<h3>", "<h2>").replace("</h3>", "</h2>");
    }

    /** Link target for a phone number: {@code "+49 (0)123 / 45-67"} → {@code "tel:+4901234567"}. */
    static String telHref(final String phone) {
        // everything but digits and "+" goes
        return "tel:" + phone.replaceAll("[^0-9+]", "");
    }
}
