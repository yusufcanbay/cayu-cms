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

/** When a date with a time ends (table event_end_time, V9): a row only where there is one, so the column is always filled. */
@Entity
@Table(name = "event_end_time")
public class EventEndTime {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(name = "ends", nullable = false)
    private LocalTime endTime;

    protected EventEndTime() {
    }

    EventEndTime(final Event event, final LocalTime endTime) {
        this.event = event;
        this.endTime = endTime;
    }

    public LocalTime getEndTime() { return this.endTime; }
    void setEndTime(final LocalTime endTime) { this.endTime = endTime; }
}
