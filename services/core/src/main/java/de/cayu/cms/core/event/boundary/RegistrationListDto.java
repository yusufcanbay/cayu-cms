package de.cayu.cms.core.event.boundary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import de.cayu.cms.core.event.entity.RegistrationStatus;

/**
 * The registrations for dates in the admin (ticket #31): per date with registration the places and how many are taken per coming day, and — for one
 * date — the people who signed up.
 */
public final class RegistrationListDto {

    private RegistrationListDto() {
    }

    /** A coming day of a date and the persons confirmed for it. */
    public record Day(LocalDate day, int taken) {
    }

    /**
     * A date with registration: its titles, first and last day, places per day, the confirmed registrations and persons, those waiting for the click
     * in the mail, those on the waiting list (ticket #42), the coming days. {@code lastDay}: the last day to sign up, null without.
     */
    public record Overview(UUID eventId, Map<String, String> titles, LocalDate startDate, LocalDate endDate, int places, int confirmed, int persons,
                           int pending, int waiting, LocalDate lastDay, List<Day> days) {
    }

    /** Somebody who signed up — {@code days} empty: every day of the date. */
    public record Entry(UUID id, String name, String email, int persons, List<LocalDate> days, RegistrationStatus status, Instant dateCreated) {
    }

    /** One date with the people, the earliest first. */
    public record Details(Overview event, List<Entry> registrations) {
    }
}
