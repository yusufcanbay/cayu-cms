package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.time.Period;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.boundary.RegistrationDto;
import de.cayu.cms.core.event.boundary.RepeatDto;

/** What makes a date sensible — checked before it is saved; each rule refuses with its own code (400), the admin names it. */
public final class EventRules {

    /** How far a repetition reaches at most: the calendar shows each repeated day, so the website must not grow without end. */
    static final Period MAX_REPEAT = Period.ofYears(2);

    private EventRules() {
    }

    public static void check(final EventDto dto) {
        final LocalDate end = dto.endDate();
        if (end != null && end.isBefore(dto.startDate())) {
            throw ApiErrors.badRequest("events.endBeforeStart");
        }
        if (dto.endTime() != null && dto.startTime() == null) {
            throw ApiErrors.badRequest("events.endTimeWithoutStart");
        }
        final boolean oneDay = end == null || end.equals(dto.startDate());
        if (oneDay && dto.endTime() != null && !dto.endTime().isAfter(dto.startTime())) {
            throw ApiErrors.badRequest("events.endTimeBeforeStart");
        }
        checkRegistration(dto);
        final RepeatDto repeat = dto.repeat();
        if (repeat == null) {
            return;
        }
        if (!oneDay) {
            throw ApiErrors.badRequest("events.repeatOneDay");
        }
        if (!repeat.until().isAfter(dto.startDate())) {
            throw ApiErrors.badRequest("events.repeatUntil");
        }
        if (repeat.until().isAfter(dto.startDate().plus(MAX_REPEAT))) {
            throw ApiErrors.badRequest("events.repeatTooLong");
        }
    }

    /** The last day to sign up (ticket #31) is not after the date is over: later nobody could come any more. */
    private static void checkRegistration(final EventDto dto) {
        final RegistrationDto registration = dto.registration();
        if (registration == null || registration.lastDay() == null) {
            return;
        }
        LocalDate over = dto.startDate();
        if (dto.endDate() != null) {
            over = dto.endDate();
        }
        if (dto.repeat() != null) {
            over = dto.repeat().until();
        }
        if (registration.lastDay().isAfter(over)) {
            throw ApiErrors.badRequest("events.registrationLastDay");
        }
    }
}
