package de.cayu.cms.core.event.entity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** The last day one can sign up for a date (table event_registration_deadline, V10): a row only where the people running the website set one. */
@Entity
@Table(name = "event_registration_deadline")
public class EventRegistrationDeadline {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private EventRegistrationSetup setup;

    @Column(name = "last_day", nullable = false)
    private LocalDate lastDay;

    protected EventRegistrationDeadline() {
    }

    EventRegistrationDeadline(final EventRegistrationSetup setup, final LocalDate lastDay) {
        this.setup = setup;
        this.lastDay = lastDay;
    }

    public LocalDate getLastDay() { return this.lastDay; }
    void setLastDay(final LocalDate lastDay) { this.lastDay = lastDay; }
}
