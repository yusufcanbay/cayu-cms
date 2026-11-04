package de.cayu.cms.core.publish.control;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.Locale;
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

    /**
     * Link target for a phone number: {@code "+49 (0)30 / 123-45"} → {@code "tel:+493012345"} — the "(0)" is only dialled
     * within the country, from abroad it makes a wrong number; {@code "030 123"} → {@code "tel:030123"},
     * {@code "555.123.4567"} → {@code "tel:5551234567"}.
     */
    static String telHref(final String phone) {
        final String trimmed = phone.strip();
        final String dialled = trimmed.startsWith("+") ? trimmed.replace("(0)", "") : trimmed;
        // everything but digits and "+" goes
        return "tel:" + dialled.replaceAll("[^0-9+]", "");
    }

    /**
     * A stored time ({@code "08:30"}) as people of the view's language write it: "08:30" in German, "8:30 AM" in
     * English, "18:00" in British English ({@code en-GB}) — e.g. {@code <time datetime="{entry.from}">{entry.from.clock(lang)}</time>}.
     * Anything that is no time is shown as it is.
     */
    static String clock(final Object value, final String lang) {
        final String text = value instanceof final String string ? string : "";
        try {
            final LocalTime time = LocalTime.parse(text);
            final Locale locale = Locale.forLanguageTag(lang);
            return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time);
        } catch (final DateTimeParseException _) {
            // no time (empty while editing): shown as it is
            return text;
        }
    }
}
