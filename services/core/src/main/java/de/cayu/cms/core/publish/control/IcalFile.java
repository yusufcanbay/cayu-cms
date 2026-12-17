package de.cayu.cms.core.publish.control;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * The dates of an events block as an iCalendar file to subscribe to (RFC 5545; ticket #32): each day a repeated date comes again as an event of its
 * own, its times in UTC — a calendar on a phone shows them in its own zone, across summer time too. Only dates online, of the block's categories,
 * from {@code from} on. The same dates give the same file: nothing in it depends on when it is made, so a website made anew stays the same.
 */
final class IcalFile {

    /** Times in UTC ("20261215T170000Z", RFC 5545 section 3.3.5 form 2) and days ("20261215", section 3.3.4). */
    private static final DateTimeFormatter UTC_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    /** How often a calendar should fetch the file again: twice a day (RFC 7986 section 5.7; X-PUBLISHED-TTL for Outlook) — dates change rarely. */
    private static final String REFRESH = "PT12H";

    /**
     * What the file is about: its name in the calendar, the page the dates are on (each event links to it), the host (in the id of each event), the
     * zone of the website, the view and main language for the texts.
     */
    record Calendar(String name, String pageUrl, String host, ZoneId zone, String view, String mainLanguage, LocalDate from) {
    }

    private IcalFile() {
    }

    static String of(final List<CalendarEvents.CalendarEvent> events, final Set<String> categories, final Calendar calendar) {
        final StringBuilder file = new StringBuilder();
        line(file, "BEGIN:VCALENDAR");
        line(file, "VERSION:2.0");
        line(file, "PRODID:-//CaYu CMS//Termine//DE");
        line(file, "CALSCALE:GREGORIAN");
        line(file, "METHOD:PUBLISH");
        line(file, "NAME:" + VCard.escape(calendar.name()));
        line(file, "X-WR-CALNAME:" + VCard.escape(calendar.name()));
        line(file, "REFRESH-INTERVAL;VALUE=DURATION:" + REFRESH);
        line(file, "X-PUBLISHED-TTL:" + REFRESH);
        for (final CalendarEvents.CalendarEvent event : events) {
            if (event.draft() || (!categories.isEmpty() && event.categories().stream().noneMatch(categories::contains))) {
                continue;
            }
            // a date over several days keeps its length each time it comes again
            final long length = lengthInDays(event);
            for (final LocalDate day : CalendarEvents.days(event)) {
                final LocalDate last = day.plusDays(length);
                if (!last.isBefore(calendar.from())) {
                    event(file, event, day, last, calendar);
                }
            }
        }
        line(file, "END:VCALENDAR");
        return file.toString();
    }

    private static void event(final StringBuilder file, final CalendarEvents.CalendarEvent event, final LocalDate day, final LocalDate last,
                              final Calendar calendar) {
        line(file, "BEGIN:VEVENT");
        // one id per day it comes: the calendar replaces an event of the same id when the file changes
        line(file, "UID:" + event.id() + "-" + DAY.format(day) + "@" + calendar.host());
        line(file, "DTSTAMP:" + stamp(event, day));
        if (event.from() == null) {
            // a whole day (or days): the end is the day after the last one (RFC 5545 section 3.6.1)
            line(file, "DTSTART;VALUE=DATE:" + DAY.format(day));
            line(file, "DTEND;VALUE=DATE:" + DAY.format(last.plusDays(1)));
        } else {
            line(file, "DTSTART:" + utc(day, event.from(), calendar.zone()));
            if (event.to() != null) {
                line(file, "DTEND:" + utc(last, event.to(), calendar.zone()));
            }
        }
        line(file, "SUMMARY:" + VCard.escape(CalendarEvents.text(event.titles(), calendar.view(), calendar.mainLanguage())));
        optional(file, "LOCATION:", CalendarEvents.text(event.places(), calendar.view(), calendar.mainLanguage()));
        optional(file, "DESCRIPTION:", CalendarEvents.text(event.notes(), calendar.view(), calendar.mainLanguage()));
        line(file, "URL:" + calendar.pageUrl());
        line(file, "END:VEVENT");
    }

    /** Days from the first day of a date to its last: 0 for one day. */
    private static long lengthInDays(final CalendarEvents.CalendarEvent event) {
        if (event.end() == null) {
            return 0;
        }
        return ChronoUnit.DAYS.between(event.start(), event.end());
    }

    /** When the date was changed last; a date without (of a website template) takes its day — the same each time the file is made. */
    private static String stamp(final CalendarEvents.CalendarEvent event, final LocalDate day) {
        Instant stamp = event.modified();
        if (stamp == null) {
            stamp = day.atStartOfDay(ZoneOffset.UTC).toInstant();
        }
        return UTC_TIME.format(stamp);
    }

    /** A time of the website's zone in UTC. */
    private static String utc(final LocalDate day, final LocalTime time, final ZoneId zone) {
        final Instant instant = LocalDateTime.of(day, time).atZone(zone).toInstant();
        return UTC_TIME.format(instant);
    }

    /** A line only when there is a text for it. */
    private static void optional(final StringBuilder file, final String name, final String text) {
        if (!text.isBlank()) {
            line(file, name + VCard.escape(text));
        }
    }

    private static void line(final StringBuilder file, final String line) {
        file.append(VCard.fold(line)).append(VCard.CRLF);
    }
}
