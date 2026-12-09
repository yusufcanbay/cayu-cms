package de.cayu.cms.core.event.control;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.event.entity.RegistrationStatus;

@ApplicationScoped
public class RegistrationRepository implements RowDelete<EventRegistration> {

    /** The registration of the secret in a link — null if there is none (any more). */
    public Uni<EventRegistration> findByTokenHash(final String tokenHash) {
        return this.find("tokenHash = ?1", tokenHash).firstResult();
    }

    /** All registrations of a date, the earliest first. */
    public Uni<List<EventRegistration>> listByEvent(final UUID eventId) {
        return this.find("eventId = ?1 order by dateCreated, id", eventId).list();
    }

    /** The confirmed registrations of every date — one query for the whole website (places on its pages). */
    public Uni<List<EventRegistration>> listConfirmed() {
        return this.find("status = ?1", RegistrationStatus.CONFIRMED).list();
    }

    /** Every registration, the earliest first — the overview of the admin groups them by date. */
    public Uni<List<EventRegistration>> listAllByCreation() {
        return this.find("order by dateCreated, id").list();
    }

    /** One registration of a date gone — how many (0: not of this date). */
    public Uni<Long> deleteOfEvent(final UUID registrationId, final UUID eventId) {
        return this.delete("id = ?1 and eventId = ?2", registrationId, eventId);
    }

    /** Waited longer than {@code before} for the click in the mail: gone — how many. */
    public Uni<Long> deletePendingBefore(final Instant before) {
        return this.delete("status = ?1 and dateCreated < ?2", RegistrationStatus.PENDING, before);
    }

    /**
     * The registrations of a date, the row of its registration setup locked until the transaction ends: two clicks at the same moment are counted one
     * after the other, so the last place is never given twice.
     */
    public Uni<List<EventRegistration>> listByEventLocked(final UUID eventId) {
        final Uni<Object> locked = this.getSession().flatMap(session -> session.createNativeQuery(
                "SELECT event_id FROM event_registration_setup WHERE event_id = ?1 FOR UPDATE").setParameter(1, eventId).getSingleResultOrNull());
        return locked.flatMap(_ -> this.listByEvent(eventId));
    }
}
