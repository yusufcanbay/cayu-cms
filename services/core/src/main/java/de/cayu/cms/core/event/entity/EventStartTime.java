package de.cayu.cms.core.event.entity;

import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** When a date with a time begins (table event_start_time, V9): a row only where there is one, so the column is always filled. */
@Entity
@Table(name = "event_start_time")
public class EventStartTime {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(name = "starts", nullable = false)
    private LocalTime startTime;

    protected EventStartTime() {
    }

    EventStartTime(final Event event, final LocalTime startTime) {
        this.event = event;
        this.startTime = startTime;
    }

    public LocalTime getStartTime() { return this.startTime; }
    void setStartTime(final LocalTime startTime) { this.startTime = startTime; }
}
