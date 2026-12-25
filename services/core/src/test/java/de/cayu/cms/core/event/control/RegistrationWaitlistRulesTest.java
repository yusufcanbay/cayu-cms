package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.event.entity.EventRegistrationSetup;
import de.cayu.cms.core.publish.control.RegistrationPage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The waiting list (ticket #42) as pure rules: full with a waiting list → taken as waiting, without → refused; who moves up when places become free (in
 * the order they came, the next that fits when the first does not), and the place on the list. Each limit at the limit and one beyond.
 */
class RegistrationWaitlistRulesTest {

    private static final LocalDate TODAY = LocalDate.parse("2027-01-10");
    private static final LocalDate DAY = TODAY.plusDays(7);
    private static final LocalDate SECOND_DAY = DAY.plusWeeks(1);
    /** Three places a day, at most three persons per registration. */
    private static final int PLACES = 3;
    private static final int PERSONS_MAX = 3;
    private static final int TWO = 2;

    private static EventRegistrationSetup setup(final boolean waitlist) {
        final Event event = new Event();
        event.setRegistration(PLACES, PERSONS_MAX, true, waitlist, null);
        return event.getRegistration();
    }

    private static EventRegistration confirmed(final int persons, final Set<LocalDate> days) {
        final EventRegistration registration = pending(persons, days);
        registration.confirm();
        return registration;
    }

    private static EventRegistration waiting(final int persons, final Set<LocalDate> days) {
        final EventRegistration registration = pending(persons, days);
        registration.waitForPlace();
        return registration;
    }

    private static EventRegistration pending(final int persons, final Set<LocalDate> days) {
        return EventRegistration.pending(null, "Name", "a@example.org", persons, "de", days, "hash");
    }

    @Test
    void fullWithAWaitingListTakesAsWaitingWithoutRefuses() {
        final List<LocalDate> days = List.of(DAY);
        // two of three places taken: one more fits exactly, two more do not
        final List<EventRegistration> taken = List.of(confirmed(TWO, Set.of()));
        final RegistrationPlaces.Decision fits = RegistrationPlaces.decide(setup(true), days, TODAY, Set.of(), 1, taken);
        assertThat(fits.taken()).isTrue();
        assertThat(fits.waiting()).as("the last place, not the waiting list").isFalse();
        final RegistrationPlaces.Decision beyond = RegistrationPlaces.decide(setup(true), days, TODAY, Set.of(), TWO, taken);
        assertThat(beyond.taken()).isTrue();
        assertThat(beyond.waiting()).as("one person more than free").isTrue();
        assertThat(RegistrationPlaces.decide(setup(false), days, TODAY, Set.of(), TWO, taken).refused()).isEqualTo(RegistrationPage.FULL);
        // the waiting ones take no place: one person still fits beside them
        final List<EventRegistration> withWaiting = List.of(confirmed(TWO, Set.of()), waiting(PERSONS_MAX, Set.of()));
        assertThat(RegistrationPlaces.decide(setup(true), days, TODAY, Set.of(), 1, withWaiting).waiting()).isFalse();
    }

    @Test
    void neverMorePersonsThanPlacesWhateverTheSettingSays() {
        final Event event = new Event();
        event.setRegistration(PLACES, PLACES + TWO, true, true, null);
        final EventRegistrationSetup setup = event.getRegistration();
        final List<LocalDate> days = List.of(DAY);
        assertThat(RegistrationPlaces.decide(setup, days, TODAY, Set.of(), PLACES, List.of()).taken()).as("as many as places").isTrue();
        assertThat(RegistrationPlaces.decide(setup, days, TODAY, Set.of(), PLACES + 1, List.of()).refused()).as("one more").isEqualTo(RegistrationPage.FAILED);
        // fewer persons than places: the setting itself is the limit
        event.setRegistration(PLACES, TWO, true, true, null);
        assertThat(RegistrationPlaces.decide(setup, days, TODAY, Set.of(), TWO, List.of()).taken()).isTrue();
        assertThat(RegistrationPlaces.decide(setup, days, TODAY, Set.of(), PLACES, List.of()).refused()).isEqualTo(RegistrationPage.FAILED);
    }

    @Test
    void theFirstWhoCameMovesUpAndTheNextThatFitsWhenItDoesNot() {
        final List<LocalDate> days = List.of(DAY);
        final EventRegistration big = waiting(PERSONS_MAX, Set.of());
        final EventRegistration small = waiting(1, Set.of());
        final EventRegistration later = waiting(1, Set.of());
        // one place free: the three of the first do not fit, the next one does — the one after it waits on
        final List<EventRegistration> onePlace = List.of(confirmed(TWO, Set.of()), big, small, later);
        assertThat(RegistrationPlaces.movingUp(setup(true), days, onePlace)).containsExactly(small);
        // three places free: exactly the first fits, nobody after it
        assertThat(RegistrationPlaces.movingUp(setup(true), days, List.of(big, small, later))).containsExactly(big);
        // nothing free: nobody
        assertThat(RegistrationPlaces.movingUp(setup(true), days, List.of(confirmed(PLACES, Set.of()), small))).isEmpty();
    }

    @Test
    void aSeriesMovesUpOnlyWithRoomOnAllItsDays() {
        final List<LocalDate> days = List.of(DAY, SECOND_DAY);
        final EventRegistration both = waiting(1, Set.of());
        final EventRegistration secondOnly = waiting(1, Set.of(SECOND_DAY));
        // the first day full, the second free: the whole series waits on, the one for the second day moves up
        final List<EventRegistration> registrations = List.of(confirmed(PLACES, Set.of(DAY)), both, secondOnly);
        assertThat(RegistrationPlaces.movingUp(setup(true), days, registrations)).containsExactly(secondOnly);
    }

    @Test
    void thePlaceOnTheListCountsTheOnesBefore() {
        final EventRegistration first = waiting(1, Set.of());
        final EventRegistration second = waiting(1, Set.of());
        final EventRegistration confirming = pending(1, Set.of());
        final List<EventRegistration> registrations = List.of(confirmed(PLACES, Set.of()), first, second, confirming);
        assertThat(RegistrationPlaces.waitingPlace(first, registrations)).isEqualTo(1);
        assertThat(RegistrationPlaces.waitingPlace(second, registrations)).isEqualTo(TWO);
        // the one just confirming comes after both: place 3
        assertThat(RegistrationPlaces.waitingPlace(confirming, registrations)).isEqualTo(PLACES);
    }
}
