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

    @OneToOne(mappedBy = "setup", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventRegistrationDeadline deadline;

    protected EventRegistrationSetup() {
    }

    EventRegistrationSetup(final Event event) {
        this.event = event;
    }

    public int getPlaces() { return this.places; }
    public int getPersonsMax() { return this.personsMax; }
    public boolean isDaysSelectable() { return this.daysSelectable; }

    /** The last day one can sign up — null: up to the day the date begins. */
    public LocalDate getLastDay() {
        if (this.deadline == null) {
            return null;
        }
        return this.deadline.getLastDay();
    }

    void change(final int places, final int personsMax, final boolean daysSelectable, final LocalDate lastDay) {
        this.places = places;
        this.personsMax = personsMax;
        this.daysSelectable = daysSelectable;
        if (lastDay == null) {
            this.deadline = null;
        } else if (this.deadline == null) {
            this.deadline = new EventRegistrationDeadline(this, lastDay);
        } else {
            this.deadline.setLastDay(lastDay);
        }
    }
}
