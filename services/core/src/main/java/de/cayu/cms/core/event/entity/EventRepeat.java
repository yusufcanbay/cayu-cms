package de.cayu.cms.core.event.entity;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** How a repeated date comes again (table event_repeat, V9): a row only for repeated dates. */
@Entity
@Table(name = "event_repeat")
public class EventRepeat {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @Enumerated(EnumType.STRING)
    @Column(name = "every", nullable = false, length = 10)
    private RepeatEvery every;

    @Column(name = "until_date", nullable = false)
    private LocalDate until;

    protected EventRepeat() {
    }

    EventRepeat(final Event event, final RepeatEvery every, final LocalDate until) {
        this.event = event;
        this.every = every;
        this.until = until;
    }

    public RepeatEvery getEvery() { return this.every; }
    public LocalDate getUntil() { return this.until; }

    void change(final RepeatEvery every, final LocalDate until) {
        this.every = every;
        this.until = until;
    }
}
