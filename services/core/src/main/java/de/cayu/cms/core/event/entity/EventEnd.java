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

/** The last day of a date over several days (table event_end, V9): a row only where there is one, so the column is always filled. */
@Entity
@Table(name = "event_end")
public class EventEnd {

    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    protected EventEnd() {
    }

    EventEnd(final Event event, final LocalDate endDate) {
        this.event = event;
        this.endDate = endDate;
    }

    public LocalDate getEndDate() { return this.endDate; }
    void setEndDate(final LocalDate endDate) { this.endDate = endDate; }
}
