package de.cayu.cms.core.publish.control;

import de.cayu.cms.core.common.Languages;
import io.quarkus.qute.TemplateExtension;

import java.util.Map;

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

    /** Link target for a phone number: {@code "+49 (0)123 / 45-67"} → {@code "tel:+4901234567"}. */
    static String telHref(final String phone) {
        return "tel:" + phone.replaceAll("[^0-9+]", "");
    }
}
