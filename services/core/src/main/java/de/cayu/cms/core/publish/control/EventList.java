package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The dates of an events block as the template shows them: in order of time, each with its date written out in the
 * page language. On the website only those not yet past — the site is made anew every night, so a date disappears
 * the day after it ends. The editor shows the past ones too, marked, so they can still be changed or removed; each keeps
 * the position it has in the stored list ({@code index}).
 * <p>
 * The times of an event that lasts several days belong to its first and its last day — written at the day they belong
 * to ("Fr., 6. November 2026, 18:00 – So., 8. November 2026, 14:00"), so nobody reads them as the hours of every day.
 * The same hours every day go into the note.
 */
final class EventList {

    static final String TYPE = "events";

    private static final String EVENTS = "events";
    /** What the template gets per event: start and end ({@code {iso, label}}), whether a time is shown, whether it is over. */
    private static final String START = "start";
    private static final String END = "end";
    private static final String CLOCK = "clock";
    private static final String PAST = "past";

    private static final Comparator<Map<String, Object>> BY_TIME = Comparator
            .comparing((final Map<String, Object> event) -> String.valueOf(event.get("date")))
            .thenComparing(event -> event.get("from") instanceof final String from ? from : "");

    private EventList() {
    }

    /**
     * The block's data with its events in order of time, dated, the past ones left out — unless {@code editing}. {@code locale}: the language of
     * the page in the country of the website (SiteModel.SiteCountry.locale).
     */
    static Map<String, Object> upcoming(final Map<String, Object> data, final LocalDate today, final Locale locale,
                                        final boolean editing) {
        final Written written = new Written(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale),
                DateTimeFormatter.ofPattern(shortWeekday(locale), locale));
        final List<?> stored = data.get(EVENTS) instanceof final List<?> list ? list : List.of();
        final List<Map<String, Object>> events = new ArrayList<>();
        for (int index = 0; index < stored.size(); index++) {
            if (stored.get(index) instanceof final Map<?, ?> entry && entry.get("date") instanceof final String start) {
                final Map<String, Object> event = dated(entry, start, written, today);
                event.put("index", index);
                if (editing || !Boolean.TRUE.equals(event.get(PAST))) {
                    events.add(event);
                }
            }
        }
        events.sort(BY_TIME);
        final Map<String, Object> prepared = new LinkedHashMap<>(data);
        prepared.put(EVENTS, events);
        return prepared;
    }

    /** How a day is written: in full on its own, with a short weekday where two days and their times share a line. */
    private record Written(DateTimeFormatter full, DateTimeFormatter shortened) {
    }

    /** The language's full date with its weekday shortened ("EEEE, d. MMMM y" → "EEE, d. MMMM y"). */
    private static String shortWeekday(final Locale locale) {
        final String full = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.FULL, null,
                IsoChronology.INSTANCE, locale);
        return full.replace("EEEE", "EEE");
    }

    /**
     * One event with {@code start} and {@code end} ({@code {iso, label}}, end only if on another day — then each with
     * its time), {@code clock} (one day with a time: shown beside the place) and {@code past}.
     */
    private static Map<String, Object> dated(final Map<?, ?> entry, final String start, final Written written,
                                             final LocalDate today) {
        final Map<String, Object> event = new LinkedHashMap<>();
        entry.forEach((key, value) -> event.put(String.valueOf(key), value));
        final LocalDate first = LocalDate.parse(start);
        final LocalDate until = entry.get("until") instanceof final String text ? LocalDate.parse(text) : first;
        final LocalDate last = until.isAfter(first) ? until : first;
        final String from = time(entry.get("from"));
        final String to = time(entry.get("to"));
        if (last.isAfter(first)) {
            event.put(START, label(first, from, written.shortened()));
            event.put(END, label(last, to, written.shortened()));
            event.put(CLOCK, false);
        } else {
            event.put(START, label(first, null, written.full()));
            event.put(END, null);
            event.put(CLOCK, from != null);
        }
        event.put(PAST, last.isBefore(today));
        return event;
    }

    private static String time(final Object value) {
        if (value instanceof final String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    /** A day ({@code iso} for the time element, {@code label} to read), with its time if it has one. */
    private static Map<String, String> label(final LocalDate date, final String time, final DateTimeFormatter written) {
        final String day = DateTimeFormatter.ISO_LOCAL_DATE.format(date);
        final String text = written.format(date);
        if (time == null) {
            return Map.of(TemplateData.ISO, day, TemplateData.LABEL, text);
        }
        final String clock = SiteTemplateExtensions.clock(time, written.getLocale().toLanguageTag());
        return Map.of(TemplateData.ISO, day + "T" + time, TemplateData.LABEL, text + ", " + clock);
    }
}
