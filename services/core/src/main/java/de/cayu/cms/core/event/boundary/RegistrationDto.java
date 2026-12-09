package de.cayu.cms.core.event.boundary;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Registration for a date (ticket #31): {@code places} per day, at most {@code personsMax} persons per registration, {@code daysSelectable}: single days
 * of a repeated date may be chosen, {@code lastDay}: the last day one can sign up (null: up to the first day of the date).
 */
public record RegistrationDto(
        @Min(1) @Max(RegistrationDto.MAX_PLACES) int places,
        @Min(1) @Max(RegistrationDto.MAX_PERSONS) int personsMax,
        boolean daysSelectable,
        LocalDate lastDay
) {

    /** More places than a hall of a school or club holds — a limit against typing errors (10000 instead of 100). */
    public static final int MAX_PLACES = 5000;
    /** More persons in one registration (a family, a class) make no sense — the rest signs up on their own. */
    public static final int MAX_PERSONS = 50;
}
