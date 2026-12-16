package de.cayu.cms.core.event.boundary;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Registration for a date (ticket #31): {@code places} per day, at most {@code personsMax} persons per registration, {@code daysSelectable}: single days
 * of a repeated date may be chosen, {@code waitlist}: all places taken, further registrations wait for one (ticket #42), {@code lastDay}: the last day one can sign up (null: up to the first day of the date).
 */
public record RegistrationDto(
        @Min(1) @Max(RegistrationDto.MAX_PLACES) Integer places,
        @Min(1) @Max(RegistrationDto.MAX_PERSONS) Integer personsMax,
        Boolean daysSelectable,
        Boolean waitlist,
        LocalDate lastDay
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public RegistrationDto {
        places = places != null ? places : 0;
        personsMax = personsMax != null ? personsMax : 0;
        daysSelectable = Boolean.TRUE.equals(daysSelectable);
        waitlist = Boolean.TRUE.equals(waitlist);
    }


    /** More places than a hall of a school or club holds — a limit against typing errors (10000 instead of 100). */
    public static final int MAX_PLACES = 5000;
    /** More persons in one registration (a family, a class) make no sense — the rest signs up on their own. */
    public static final int MAX_PERSONS = 50;
}
