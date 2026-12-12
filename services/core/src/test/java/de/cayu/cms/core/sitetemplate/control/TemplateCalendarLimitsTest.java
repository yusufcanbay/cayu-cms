package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.RepeatEvery;

import static org.assertj.core.api.Assertions.assertThat;

/** Dates a template takes along, counted in days from today: exactly at the limit taken, one day beyond left out. */
class TemplateCalendarLimitsTest {

    /** Any day: the template counts from it. */
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);
    private static final String LANGUAGE = "de";

    private final TemplateCalendar calendar = new TemplateCalendar();

    TemplateCalendarLimitsTest() {
        this.calendar.objectMapper = new ObjectMapper();
    }

    @Test
    void aDateAheadUpToTheLimit() {
        assertThat(this.calendar.event(on(TODAY.plusDays(TemplateCalendar.MAX_DAYS)), LANGUAGE, Map.of(), TODAY)).isNotNull();
        assertThat(this.calendar.event(on(TODAY.plusDays(TemplateCalendar.MAX_DAYS + 1)), LANGUAGE, Map.of(), TODAY)).isNull();
    }

    @Test
    void aRepetitionStartedUpToTheLimitAgo() {
        // still running today, but started long ago: its first day must fit into the template as well
        assertThat(this.calendar.event(repeatedUntilToday(TODAY.minusDays(TemplateCalendar.MAX_DAYS)), LANGUAGE, Map.of(), TODAY)).isNotNull();
        assertThat(this.calendar.event(repeatedUntilToday(TODAY.minusDays(TemplateCalendar.MAX_DAYS + 1)), LANGUAGE, Map.of(), TODAY)).isNull();
    }

    private static Event on(final LocalDate day) {
        final Event event = new Event();
        event.setStartDate(day);
        event.getTitles().put(LANGUAGE, "Termin");
        return event;
    }

    private static Event repeatedUntilToday(final LocalDate start) {
        final Event event = on(start);
        event.setRepeat(RepeatEvery.WEEKLY, TODAY);
        return event;
    }
}
