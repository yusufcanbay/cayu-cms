package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.event.entity.EventRegistrationSetup;
import de.cayu.cms.core.publish.control.RegistrationPage;

/**
 * The places of a date with registration (ticket #31), counted per day: a registration for the whole series takes its persons on every day, one for
 * some days only on these. Only confirmed registrations count; a date with a waiting list (ticket #42) takes registrations when full too — they wait and
 * move up in the order they came. Pure — the caller loads, locks and saves.
 */
public final class RegistrationPlaces {

    /** The order of the waiting list: who came first ({@code date_created}); at the same moment the id decides (time-ordered, UUID v7). */
    private static final Comparator<EventRegistration> IN_ORDER = Comparator.comparing(EventRegistration::getDateCreated).thenComparing(EventRegistration::getId);

    private RegistrationPlaces() {
    }

    /**
     * What becomes of a registration: taken with these days (empty: the whole series) — {@code waiting}: no room now, on the waiting list — or refused with
     * the page that says why.
     */
    public record Decision(RegistrationPage refused, Set<LocalDate> days, boolean waiting) {

        public boolean taken() {
            return this.refused == null;
        }

        static Decision refusedWith(final RegistrationPage page) {
            return new Decision(page, Set.of(), false);
        }
    }

    /**
     * Whether {@code persons} may sign up for {@code chosen} days (empty: the whole series) of a date on {@code days} today, beside the {@code registrations}
     * there are. A date that is not repeated or does not let people choose days takes the whole series only; every coming day chosen is the whole
     * series too.
     */
    public static Decision decide(final EventRegistrationSetup setup, final List<LocalDate> days, final LocalDate today, final Set<LocalDate> chosen,
                                  final int persons, final List<EventRegistration> registrations) {
        final List<LocalDate> coming = days.stream().filter(day -> !day.isBefore(today)).toList();
        if (!open(setup, coming, today)) {
            return Decision.refusedWith(RegistrationPage.CLOSED);
        }
        if (persons < 1 || persons > setup.personsAllowed() || !coming.containsAll(chosen)) {
            return Decision.refusedWith(RegistrationPage.FAILED);
        }
        final boolean selectable = setup.isDaysSelectable() && days.size() > 1;
        Set<LocalDate> kept = new TreeSet<>(chosen);
        if (kept.containsAll(coming)) {
            kept = Set.of();
        }
        if (!selectable && !kept.isEmpty()) {
            return Decision.refusedWith(RegistrationPage.FAILED);
        }
        final Map<LocalDate, Integer> free = free(setup, coming, registrations);
        if (fits(free, daysOf(kept, coming), persons)) {
            return new Decision(null, kept, false);
        }
        if (setup.isWaitlist()) {
            return new Decision(null, kept, true);
        }
        return Decision.refusedWith(RegistrationPage.FULL);
    }

    /**
     * Who moves up from the waiting list now: in the order they came ({@code date_created}), each that fits into what is free on all its coming days —
     * one that does not fit (more persons than free) lets the next one try, so no place stays empty that someone waiting could take.
     */
    public static List<EventRegistration> movingUp(final EventRegistrationSetup setup, final List<LocalDate> coming, final List<EventRegistration> registrations) {
        final Map<LocalDate, Integer> free = free(setup, coming, registrations);
        final List<EventRegistration> waiting = registrations.stream().filter(EventRegistration::isWaiting)
                .sorted(IN_ORDER).toList();
        final List<EventRegistration> moving = new ArrayList<>();
        for (final EventRegistration registration : waiting) {
            final List<LocalDate> days = daysOf(registration.getDays(), coming);
            if (fits(free, days, registration.getPersons())) {
                days.forEach(day -> free.merge(day, -registration.getPersons(), Integer::sum));
                moving.add(registration);
            }
        }
        return moving;
    }

    /** The place of a registration on the waiting list, counted from 1: the waiting ones that came before it, plus itself. */
    public static int waitingPlace(final EventRegistration registration, final List<EventRegistration> registrations) {
        final long before = registrations.stream()
                .filter(other -> other.isWaiting() && !other.getId().equals(registration.getId()))
                .filter(other -> IN_ORDER.compare(other, registration) < 0)
                .count();
        return Math.toIntExact(before) + 1;
    }

    /** Free places on each of {@code days}: the places minus the persons of the confirmed registrations on that day. */
    public static Map<LocalDate, Integer> free(final EventRegistrationSetup setup, final List<LocalDate> days, final List<EventRegistration> registrations) {
        final Map<LocalDate, Integer> free = new LinkedHashMap<>();
        days.forEach(day -> free.put(day, setup.getPlaces()));
        for (final EventRegistration registration : registrations) {
            if (!registration.isConfirmed()) {
                continue;
            }
            for (final LocalDate day : days) {
                if (registration.getDays().isEmpty() || registration.getDays().contains(day)) {
                    free.merge(day, -registration.getPersons(), Integer::sum);
                }
            }
        }
        return free;
    }

    /** The days a registration is for among {@code coming}: the chosen ones, or ({@code chosen} empty) all. */
    public static List<LocalDate> daysOf(final Set<LocalDate> chosen, final List<LocalDate> coming) {
        if (chosen.isEmpty()) {
            return coming;
        }
        return coming.stream().filter(chosen::contains).toList();
    }

    /** Room for {@code persons} on each of {@code days}. */
    public static boolean fits(final Map<LocalDate, Integer> free, final List<LocalDate> days, final int persons) {
        return !days.isEmpty() && days.stream().allMatch(day -> free.getOrDefault(day, 0) >= persons);
    }

    /** One can still sign up today: up to the last day set, else while the date has a day still to come. */
    public static boolean open(final EventRegistrationSetup setup, final List<LocalDate> coming, final LocalDate today) {
        if (coming.isEmpty()) {
            return false;
        }
        return withinDeadline(setup.getLastDay(), today);
    }

    /** Signing up is open up to the last day itself (null: no last day, up to the date) — the day after it is closed. Also for the page on the website. */
    public static boolean withinDeadline(final LocalDate lastDay, final LocalDate today) {
        return lastDay == null || !today.isAfter(lastDay);
    }
}
