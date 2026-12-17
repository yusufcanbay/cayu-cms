package de.cayu.cms.core.publish.control;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.event.entity.RepeatEvery;

import static org.assertj.core.api.Assertions.assertThat;

/** The iCal file of an events block: which dates are in it, their times in UTC, one event per day a date comes, text a calendar reads. */
class IcalFileTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** The file holds the dates whose last day is this one or later. */
    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final IcalFile.Calendar CALENDAR = new IcalFile.Calendar("Grundschule: Termine", "https://schule.example/termine/", "schule.example",
            BERLIN, "de", "de", FROM);
    private static final String SPORT = "sport";
    private static final Instant CHANGED = Instant.parse("2026-11-20T08:30:00Z");

    @Test
    void timesInUtcAcrossSummerTime() {
        // 18:00 in Berlin is 17:00 UTC in winter (UTC+1) and 16:00 UTC in summer (UTC+2)
        final String file = IcalFile.of(List.of(event("w", LocalDate.of(2026, 12, 15), null, LocalTime.of(18, 0), LocalTime.of(20, 30), "Elternabend"),
                event("s", LocalDate.of(2027, 6, 15), null, LocalTime.of(18, 0), null, "Sommerfest")), Set.of(), CALENDAR);
        assertThat(file).contains("DTSTART:20261215T170000Z\r\n", "DTEND:20261215T193000Z\r\n", "DTSTART:20270615T160000Z\r\n");
        // without an end time no end: the calendar shows the start
        assertThat(file.split("BEGIN:VEVENT")[2]).doesNotContain("DTEND");
    }

    @Test
    void aWholeDayEndsOnTheDayAfterItsLast() {
        final String file = IcalFile.of(List.of(event("f", LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 23), null, null, "Projektwoche")), Set.of(),
                CALENDAR);
        assertThat(file).contains("DTSTART;VALUE=DATE:20261221\r\n", "DTEND;VALUE=DATE:20261224\r\n");
    }

    @Test
    void aRepeatedDateIsAnEventForEachDayWithItsOwnId() {
        final CalendarEvents.CalendarEvent training = new CalendarEvents.CalendarEvent("t1", LocalDate.of(2026, 12, 2), null, LocalTime.of(17, 0), null,
                RepeatEvery.WEEKLY, LocalDate.of(2026, 12, 16), Map.of("de", "Training"), Map.of(), Map.of(), Set.of(SPORT), false, null, CHANGED);
        final String file = IcalFile.of(List.of(training), Set.of(), CALENDAR);
        assertThat(file).contains("UID:t1-20261202@schule.example", "UID:t1-20261209@schule.example", "UID:t1-20261216@schule.example")
                .doesNotContain("t1-20261223");
        assertThat(file).contains("DTSTAMP:20261120T083000Z");
    }

    @Test
    void onlyDatesOnlineOfTheCategoriesWhoseLastDayIsNotBeforeFrom() {
        final CalendarEvents.CalendarEvent draft = new CalendarEvents.CalendarEvent("d", LocalDate.of(2026, 12, 10), null, null, null, null, null,
                Map.of("de", "Entwurf"), Map.of(), Map.of(), Set.of(SPORT), true, null, CHANGED);
        final CalendarEvents.CalendarEvent other = new CalendarEvents.CalendarEvent("o", LocalDate.of(2026, 12, 10), null, null, null, null, null,
                Map.of("de", "Andere"), Map.of(), Map.of(), Set.of("eltern"), false, null, CHANGED);
        // the day before FROM is left out, FROM itself not; a date over FROM counts by its last day
        final String file = IcalFile.of(List.of(draft, other, event("b", FROM.minusDays(1), null, null, null, "Gestern"),
                event("a", FROM, null, null, null, "Heute"), event("o2", FROM.minusDays(2), FROM, null, null, "Fahrt")), Set.of(SPORT), CALENDAR);
        assertThat(file).contains("SUMMARY:Heute", "SUMMARY:Fahrt").doesNotContain("Gestern", "Entwurf", "Andere");
    }

    @Test
    void textsAreEscapedAndTheFileIsWhatACalendarReads() {
        final CalendarEvents.CalendarEvent fest = new CalendarEvents.CalendarEvent("f", LocalDate.of(2026, 12, 10), null, null, null, null, null,
                Map.of("de", "Basar, Kuchen; Kaffee"), Map.of("de", "Aula"), Map.of("de", "Erste Zeile\nZweite Zeile"), Set.of(SPORT), false, null, null);
        final String file = IcalFile.of(List.of(fest), Set.of(), CALENDAR);
        // every line of the head, in order: a calendar app needs each one (RFC 5545 section 3.4, 3.7)
        assertThat(file).startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//CaYu CMS//Termine//DE\r\nCALSCALE:GREGORIAN\r\nMETHOD:PUBLISH\r\n"
                        + "NAME:Grundschule: Termine\r\nX-WR-CALNAME:Grundschule: Termine\r\nREFRESH-INTERVAL;VALUE=DURATION:PT12H\r\nX-PUBLISHED-TTL:PT12H\r\n"
                        + "BEGIN:VEVENT\r\n")
                .endsWith("URL:https://schule.example/termine/\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n")
                .contains("SUMMARY:Basar\\, Kuchen\\; Kaffee\r\n", "LOCATION:Aula\r\n", "DESCRIPTION:Erste Zeile\\nZweite Zeile\r\n",
                        "URL:https://schule.example/termine/\r\n", "NAME:Grundschule: Termine\r\n")
                // no time of change (a template): the day of the date, the same every time
                .contains("DTSTAMP:20261210T000000Z");
        // no place, no note: no empty lines for them
        assertThat(IcalFile.of(List.of(event("n", FROM, null, null, null, "Ohne")), Set.of(), CALENDAR)).doesNotContain("LOCATION", "DESCRIPTION");
    }

    private static CalendarEvents.CalendarEvent event(final String id, final LocalDate start, final LocalDate end, final LocalTime from, final LocalTime to,
                                                      final String title) {
        return new CalendarEvents.CalendarEvent(id, start, end, from, to, null, null, Map.of("de", title), Map.of(), Map.of(), Set.of(SPORT), false, null,
                CHANGED);
    }
}
