package de.cayu.cms.core.event.entity;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import de.cayu.cms.core.common.TextRules;

/**
 * Somebody signed up for a date (table event_registration, V10, ticket #31) — the first data CaYu keeps of visitors, so only what is needed: name,
 * address, how many come, the view the mails are written in. {@code days}: only the chosen days of a repeated date; empty = the whole series.
 * Never changed by the admin, deleted on sign-off and a while after the date.
 */
@Entity
@Table(name = "event_registration")
public class EventRegistration {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "email", nullable = false, length = TextRules.EMAIL_LENGTH)
    private String email;

    @Column(name = "persons", nullable = false)
    private int persons;

    @Column(name = "language", nullable = false, length = 20)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RegistrationStatus status;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "event_registration_day", joinColumns = @JoinColumn(name = "registration_id"))
    @Column(name = "day", nullable = false)
    private Set<LocalDate> days = new HashSet<>();

    protected EventRegistration() {
    }

    /** A new registration waiting for the click in the mail. */
    public static EventRegistration pending(final UUID eventId, final String name, final String email, final int persons, final String language,
                                            final Set<LocalDate> days, final String tokenHash) {
        final EventRegistration registration = new EventRegistration();
        registration.id = UuidCreator.getTimeOrderedEpoch();
        registration.eventId = eventId;
        registration.name = name;
        registration.email = email;
        registration.persons = persons;
        registration.language = language;
        registration.days = new HashSet<>(days);
        registration.tokenHash = tokenHash;
        registration.status = RegistrationStatus.PENDING;
        registration.dateCreated = Instant.now();
        return registration;
    }

    public UUID getId() { return this.id; }
    public UUID getEventId() { return this.eventId; }
    public String getName() { return this.name; }
    public String getEmail() { return this.email; }
    public int getPersons() { return this.persons; }
    public String getLanguage() { return this.language; }
    public RegistrationStatus getStatus() { return this.status; }
    public String getTokenHash() { return this.tokenHash; }
    public Instant getDateCreated() { return this.dateCreated; }
    /** The chosen days — empty: every day of the date. */
    public Set<LocalDate> getDays() { return this.days; }

    public boolean isConfirmed() { return this.status == RegistrationStatus.CONFIRMED; }
    public boolean isWaiting() { return this.status == RegistrationStatus.WAITING; }

    /** The link in the mail was clicked: the places are taken. */
    public void confirm() { this.status = RegistrationStatus.CONFIRMED; }

    /** The link in the mail was clicked, but all places are taken: on the waiting list (ticket #42). */
    public void waitForPlace() { this.status = RegistrationStatus.WAITING; }

    /** Moved up from the waiting list: a new secret for the link to sign off — only the hash is kept, so the mail needs a new one. */
    public void moveUp(final String newTokenHash) {
        this.status = RegistrationStatus.CONFIRMED;
        this.tokenHash = newTokenHash;
    }
}
