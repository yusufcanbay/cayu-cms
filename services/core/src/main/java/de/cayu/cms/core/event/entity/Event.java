package de.cayu.cms.core.event.entity;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * A date of the calendar (ticket #32). What only some dates have lies in tables of their own, each a small entity with the id of the date: a row is
 * written only when its value is set and goes when it is cleared (orphan removal) — so no column is empty. Texts per language view in maps; a view
 * without place or note has no row.
 */
@Entity
@Table(name = "event")
public class Event extends UuidEntity {

    private static final String EVENT_ID = "event_id";
    private static final String LANGUAGE = "language";
    /** The side that owns the optional rows. */
    private static final String OWNER = "event";

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private EventStatus status;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventEnd end;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventStartTime startTime;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventEndTime endTime;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventRepeat repeat;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private EventRegistrationSetup registration;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_translation", joinColumns = @JoinColumn(name = EVENT_ID))
    @MapKeyColumn(name = LANGUAGE, length = 20)
    @Column(name = "title", nullable = false, length = 200)
    private Map<String, String> titles = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_place", joinColumns = @JoinColumn(name = EVENT_ID))
    @MapKeyColumn(name = LANGUAGE, length = 20)
    @Column(name = "place", nullable = false, length = 200)
    private Map<String, String> places = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_note", joinColumns = @JoinColumn(name = EVENT_ID))
    @MapKeyColumn(name = LANGUAGE, length = 20)
    @Column(name = "note", nullable = false, length = 500)
    private Map<String, String> notes = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_in_category", joinColumns = @JoinColumn(name = EVENT_ID))
    @Column(name = "category_id", nullable = false)
    private Set<UUID> categories = new HashSet<>();

    public LocalDate getStartDate() { return this.startDate; }
    public void setStartDate(final LocalDate startDate) { this.startDate = startDate; }
    public EventStatus getStatus() { return this.status; }
    public void setStatus(final EventStatus status) { this.status = status; }

    /** Dates over several days only: the last day — null for a date on one day. */
    public LocalDate getEndDate() {
        if (this.end == null) {
            return null;
        }
        return this.end.getEndDate();
    }

    public void setEndDate(final LocalDate endDate) {
        if (endDate == null) {
            this.end = null;
        } else if (this.end == null) {
            this.end = new EventEnd(this, endDate);
        } else {
            this.end.setEndDate(endDate);
        }
    }

    public LocalTime getStartTime() {
        if (this.startTime == null) {
            return null;
        }
        return this.startTime.getStartTime();
    }

    public void setStartTime(final LocalTime time) {
        if (time == null) {
            this.startTime = null;
        } else if (this.startTime == null) {
            this.startTime = new EventStartTime(this, time);
        } else {
            this.startTime.setStartTime(time);
        }
    }

    public LocalTime getEndTime() {
        if (this.endTime == null) {
            return null;
        }
        return this.endTime.getEndTime();
    }

    public void setEndTime(final LocalTime time) {
        if (time == null) {
            this.endTime = null;
        } else if (this.endTime == null) {
            this.endTime = new EventEndTime(this, time);
        } else {
            this.endTime.setEndTime(time);
        }
    }

    /** How the date comes again — null if it does not. */
    public EventRepeat getRepeat() { return this.repeat; }

    /** Repeated every week or month up to a day — or ({@code every} null) not repeated. */
    public void setRepeat(final RepeatEvery every, final LocalDate until) {
        if (every == null) {
            this.repeat = null;
        } else if (this.repeat == null) {
            this.repeat = new EventRepeat(this, every, until);
        } else {
            this.repeat.change(every, until);
        }
    }

    /** Registration for the date (ticket #31) — null if one cannot sign up. */
    public EventRegistrationSetup getRegistration() { return this.registration; }

    /** One can sign up with these places, persons per registration, choice of days, waiting list and last day (null: up to the first day). */
    public void setRegistration(final int places, final int personsMax, final boolean daysSelectable, final boolean waitlist, final LocalDate lastDay) {
        if (this.registration == null) {
            this.registration = new EventRegistrationSetup(this);
        }
        this.registration.change(places, personsMax, daysSelectable, waitlist, lastDay);
    }

    /** One cannot sign up (any more). */
    public void removeRegistration() { this.registration = null; }

    public Map<String, String> getTitles() { return this.titles; }
    public Map<String, String> getPlaces() { return this.places; }
    public Map<String, String> getNotes() { return this.notes; }
    public Set<UUID> getCategories() { return this.categories; }

    public boolean isPublished() { return this.status == EventStatus.PUBLISHED; }
}
