package de.cayu.cms.core.event.entity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Registration for a date (table event_registration_setup, V10, ticket #31): a row only for dates one can sign up for. Places count per day of a
 * repeated date; {@code daysSelectable}: people may leave out single days of a repeated date.
 */
@Entity
@Table(name = "event_registration_setup")
public class EventRegistrationSetup {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(name = "places", nullable = false)
    private int places;

    @Column(name = "persons_max", nullable = false)
    private int personsMax;

    @Column(name = "days_selectable", nullable = false)
    private boolean daysSelectable;

    /** All places taken: further registrations go on the waiting list (ticket #42) instead of being refused. */
    @Column(name = "waitlist", nullable = false)
    private boolean waitlist;

    @OneToOne(mappedBy = "setup", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventRegistrationDeadline deadline;

    protected EventRegistrationSetup() {
    }

    EventRegistrationSetup(final Event event) {
        this.event = event;
    }

    public int getPlaces() { return this.places; }
    public int getPersonsMax() { return this.personsMax; }

    /** How many persons one registration may really have: never more than there are places — they would find the empty date full, or wait for ever. */
    public int personsAllowed() { return Math.min(this.personsMax, this.places); }

    public boolean isDaysSelectable() { return this.daysSelectable; }
    public boolean isWaitlist() { return this.waitlist; }

    /** The last day one can sign up — null: up to the day the date begins. */
    public LocalDate getLastDay() {
        if (this.deadline == null) {
            return null;
        }
        return this.deadline.getLastDay();
    }

    void change(final int places, final int personsMax, final boolean daysSelectable, final boolean waitlist, final LocalDate lastDay) {
        this.places = places;
        this.personsMax = personsMax;
        this.daysSelectable = daysSelectable;
        this.waitlist = waitlist;
        if (lastDay == null) {
            this.deadline = null;
        } else if (this.deadline == null) {
            this.deadline = new EventRegistrationDeadline(this, lastDay);
        } else {
            this.deadline.setLastDay(lastDay);
        }
    }
}
