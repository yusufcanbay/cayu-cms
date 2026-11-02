package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
 */
final class EventList {

    /** The day changes in German time, wherever the server runs. */
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    static final String TYPE = "events";

    private static final String EVENTS = "events";

    private static final Comparator<Map<String, Object>> BY_TIME = Comparator
            .comparing((final Map<String, Object> event) -> String.valueOf(event.get("date")))
            .thenComparing(event -> event.get("from") instanceof final String from ? from : "");

    private EventList() {
    }

    /** The block's data with its events in order of time, dated, the past ones left out — unless {@code editing}. */
    static Map<String, Object> upcoming(final Map<String, Object> data, final LocalDate today, final String htmlLang,
                                        final boolean editing) {
        final DateTimeFormatter written = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
                .withLocale(Locale.forLanguageTag(htmlLang));
        final List<?> stored = data.get(EVENTS) instanceof final List<?> list ? list : List.of();
        final List<Map<String, Object>> events = new ArrayList<>();
        for (int index = 0; index < stored.size(); index++) {
            if (stored.get(index) instanceof final Map<?, ?> entry && entry.get("date") instanceof final String start) {
                final Map<String, Object> event = dated(entry, start, written, today);
                event.put("index", index);
                if (editing || !Boolean.TRUE.equals(event.get("past"))) {
                    events.add(event);
                }
            }
        }
        events.sort(BY_TIME);
        final Map<String, Object> prepared = new LinkedHashMap<>(data);
        prepared.put(EVENTS, events);
        return prepared;
    }

    /** One event with {@code start} and {@code end} ({@code {iso, label}}, end only if on another day) and {@code past}. */
    private static Map<String, Object> dated(final Map<?, ?> entry, final String start, final DateTimeFormatter written,
                                             final LocalDate today) {
        final Map<String, Object> event = new LinkedHashMap<>();
        entry.forEach((key, value) -> event.put(String.valueOf(key), value));
        final LocalDate first = LocalDate.parse(start);
        final LocalDate until = entry.get("until") instanceof final String text ? LocalDate.parse(text) : first;
        final LocalDate last = until.isAfter(first) ? until : first;
        event.put("start", label(first, written));
        event.put("end", last.isAfter(first) ? label(last, written) : null);
        event.put("past", last.isBefore(today));
        return event;
    }

    private static Map<String, String> label(final LocalDate date, final DateTimeFormatter written) {
        return Map.of("iso", DateTimeFormatter.ISO_LOCAL_DATE.format(date), "label", written.format(date));
    }
}
