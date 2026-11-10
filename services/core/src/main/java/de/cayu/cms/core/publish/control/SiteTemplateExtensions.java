package de.cayu.cms.core.publish.control;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Map;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateExtension;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.SiteIcons;

/**
 * Helpers for block templates.
 */
@TemplateExtension
public class SiteTemplateExtensions {

    private static final String TEL = "tel:";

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

    /** One of the website icons as SVG (decoration, hidden from screen readers), e.g. {@code {'phone'.siteIcon}}; empty for an unknown one. */
    static RawString siteIcon(final String name) {
        return new RawString(SiteIcons.svg(name));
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
     * Link target for a phone number that works from abroad too, e.g. {@code {data.phone.or('').telHref(country)}}: in
     * Germany ({@code +49}, trunk prefix {@code 0}) "030 123-45" → {@code tel:+493012345}, "+49 (0)30 123" →
     * {@code tel:+4930123} (the "(0)" is only dialled within the country), "0043 1 234" → {@code tel:+431234}; in the
     * USA ({@code +1}, none) "555.123.4567" → {@code tel:+15551234567}.
     */
    static String telHref(final String phone, final SiteModel.SiteCountry country) {
        final String trimmed = phone.strip();
        final String trunk = country.trunkPrefix();
        String dialled = trimmed.replace("(" + trunk + ")", "");
        // everything but digits and "+" goes
        dialled = dialled.replaceAll("[^0-9+]", "");
        if (dialled.isEmpty() || dialled.startsWith("+")) {
            return TEL + dialled;
        }
        if (dialled.startsWith("00")) {
            return TEL + "+" + dialled.substring(2);
        }
        if (!trunk.isEmpty() && !dialled.startsWith(trunk)) {
            // no trunk prefix where the country has one: a short number (110, 112) — dialled as it is
            return TEL + dialled;
        }
        return TEL + country.countryCode() + dialled.substring(trunk.length());
    }

    /**
     * A stored time ({@code "08:30"}) as written in the language of the page and the country ({@code locale}, e.g.
     * {@code de-DE}, {@code en-US}): "08:30", "8:30 AM", "08:30" in {@code en-DE} — e.g.
     * {@code <time datetime="{entry.from}">{entry.from.clock(locale)}</time>}.
     * Anything that is no time is shown as it is.
     */
    static String clock(final Object value, final String locale) {
        final String text = value instanceof final String string ? string : "";
        try {
            final LocalTime time = LocalTime.parse(text);
            return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.forLanguageTag(locale)).format(time);
        } catch (final DateTimeParseException _) {
            // no time (empty while editing): shown as it is
            return text;
        }
    }
}
