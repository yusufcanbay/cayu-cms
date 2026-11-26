package de.cayu.cms.core.sitetemplate.control;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Dates in a template counted from the day it is opened — so its events are never past. */
class TemplateDatesTest {

    /** A Monday. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    @Test
    void daysAreCountedFromToday() {
        assertThat(TemplateContent.dayFrom("$date:+0", TODAY)).isEqualTo("2026-11-02");
        assertThat(TemplateContent.dayFrom("$date:+30", TODAY)).isEqualTo("2026-12-02");
    }

    @Test
    void aWeekdayIsTheFirstOneFromThen() {
        // 2 November + 21 = Monday 23 November → the Friday of that week
        assertThat(TemplateContent.dayFrom("$date:+21:fri", TODAY)).isEqualTo("2026-11-27");
        // already that weekday: the same day
        assertThat(TemplateContent.dayFrom("$date:+7:mon", TODAY)).isEqualTo("2026-11-09");
    }

    @Test
    void daysBeforeTodayForThePostsOfATemplate() {
        // a post of the template is always 12 days old, whenever it is applied
        assertThat(TemplateContent.dayFrom("$date:-12", TODAY)).isEqualTo("2026-10-21");
    }

    @Test
    void anythingElseStaysAsItIs() {
        assertThat(TemplateContent.dayFrom("$date:3", TODAY)).isEqualTo("$date:3");
        assertThat(TemplateContent.dayFrom("$date:+5:friday", TODAY)).isEqualTo("$date:+5:friday");
    }
}
