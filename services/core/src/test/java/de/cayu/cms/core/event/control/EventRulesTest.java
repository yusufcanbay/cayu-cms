package de.cayu.cms.core.event.control;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Period;
import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.boundary.RegistrationDto;
import de.cayu.cms.core.event.boundary.RepeatDto;
import de.cayu.cms.core.event.entity.EventStatus;
import de.cayu.cms.core.event.entity.RepeatEvery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The limits of a date — end, end time, repetition, last day to sign up: each exactly at its limit taken, one day or minute beyond refused. */
class EventRulesTest {

    /** Any day: the rules only compare days with each other. */
    private static final LocalDate START = LocalDate.of(2027, 3, 1);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final Period ONE_DAY = Period.ofDays(1);
    private static final Duration ONE_MINUTE = Duration.ofMinutes(1);
    /** Places and persons of a registration: any allowed values, only the last day matters here. */
    private static final int PLACES = 10;
    private static final int PERSONS = 1;

    @Test
    void endOnTheFirstDayAtTheEarliest() {
        assertThatCode(() -> EventRules.check(event(START, null, null, null))).doesNotThrowAnyException();
        assertThat(refusal(event(START.minus(ONE_DAY), null, null, null))).isEqualTo("events.endBeforeStart");
    }

    @Test
    void endTimeOfOneDayAfterTheStartTime() {
        assertThatCode(() -> EventRules.check(event(null, TEN.plus(ONE_MINUTE), null, null))).doesNotThrowAnyException();
        assertThat(refusal(event(null, TEN, null, null))).isEqualTo("events.endTimeBeforeStart");
    }

    @Test
    void endTimeOnlyWithAStartTime() {
        final EventDto noStart = new EventDto(null, START, null, null, TEN, null, null, Map.of("de", "Termin"), Map.of(), Map.of(), Set.of(), EventStatus.DRAFT);
        assertThat(refusal(noStart)).isEqualTo("events.endTimeWithoutStart");
    }

    @Test
    void endTimeBeforeTheStartTimeOnlyOverSeveralDays() {
        // ending on the first day counts as one day: the end time must come after the start time; a day later it may be earlier
        assertThat(refusal(event(START, TEN, null, null))).isEqualTo("events.endTimeBeforeStart");
        assertThatCode(() -> EventRules.check(event(START.plus(ONE_DAY), TEN.minus(ONE_MINUTE), null, null))).doesNotThrowAnyException();
    }

    @Test
    void repetitionFromTheNextDayToTheLimit() {
        final LocalDate furthest = START.plus(EventRules.MAX_REPEAT);
        assertThatCode(() -> EventRules.check(event(null, null, START.plus(ONE_DAY), null))).doesNotThrowAnyException();
        assertThatCode(() -> EventRules.check(event(null, null, furthest, null))).doesNotThrowAnyException();
        assertThat(refusal(event(null, null, START, null))).isEqualTo("events.repeatUntil");
        assertThat(refusal(event(null, null, furthest.plus(ONE_DAY), null))).isEqualTo("events.repeatTooLong");
    }

    @Test
    void lastDayToSignUpUpToTheLastDayOfTheDate() {
        // a single day, several days, repeated: the date is over after its last day
        final LocalDate end = START.plus(ONE_DAY);
        final LocalDate until = START.plus(ONE_DAY).plus(ONE_DAY);
        assertThatCode(() -> EventRules.check(event(null, null, null, START))).doesNotThrowAnyException();
        assertThat(refusal(event(null, null, null, START.plus(ONE_DAY)))).isEqualTo("events.registrationLastDay");
        assertThatCode(() -> EventRules.check(event(end, null, null, end))).doesNotThrowAnyException();
        assertThat(refusal(event(end, null, null, end.plus(ONE_DAY)))).isEqualTo("events.registrationLastDay");
        assertThatCode(() -> EventRules.check(event(null, null, until, until))).doesNotThrowAnyException();
        assertThat(refusal(event(null, null, until, until.plus(ONE_DAY)))).isEqualTo("events.registrationLastDay");
    }

    private static String refusal(final EventDto event) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> EventRules.check(event));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    /** A date from START at ten o'clock. */
    private static EventDto event(final LocalDate end, final LocalTime endTime, final LocalDate repeatUntil, final LocalDate lastDay) {
        RepeatDto repeat = null;
        if (repeatUntil != null) {
            repeat = new RepeatDto(RepeatEvery.WEEKLY, repeatUntil);
        }
        RegistrationDto registration = null;
        if (lastDay != null) {
            registration = new RegistrationDto(PLACES, PERSONS, false, false, lastDay);
        }
        return new EventDto(null, START, end, TEN, endTime, repeat, registration, Map.of("de", "Termin"), Map.of(), Map.of(), Set.of(), EventStatus.DRAFT);
    }
}
