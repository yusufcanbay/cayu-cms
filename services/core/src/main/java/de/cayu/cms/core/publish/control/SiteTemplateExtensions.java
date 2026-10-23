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
}
