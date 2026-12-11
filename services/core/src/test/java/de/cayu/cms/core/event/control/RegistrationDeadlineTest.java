package de.cayu.cms.core.event.control;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** One rule for taking a registration and for the page on the website: open up to the last day itself, closed the day after. */
class RegistrationDeadlineTest {

    private static final LocalDate LAST_DAY = LocalDate.parse("2026-12-20");

    @Test
    void openUpToTheLastDayItself() {
        assertThat(RegistrationPlaces.withinDeadline(LAST_DAY, LAST_DAY.minusDays(1))).as("the day before").isTrue();
        assertThat(RegistrationPlaces.withinDeadline(LAST_DAY, LAST_DAY)).as("the last day").isTrue();
        assertThat(RegistrationPlaces.withinDeadline(LAST_DAY, LAST_DAY.plusDays(1))).as("the day after").isFalse();
        assertThat(RegistrationPlaces.withinDeadline(null, LAST_DAY)).as("no last day").isTrue();
    }
}
