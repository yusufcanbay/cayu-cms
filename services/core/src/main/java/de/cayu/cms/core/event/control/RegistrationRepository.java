package de.cayu.cms.core.event.control;

import java.time.Instant;
import java.time.LocalDate;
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

    /**
     * The registration of the secret in a link, the setup of its date locked until the transaction ends (as in {@link #listByEventLocked}) — locked first,
     * read after: of two clicks at once the second one sees what the first one did. Null if there is none (any more).
     */
    public Uni<EventRegistration> findByTokenHashLocked(final String tokenHash) {
        final Uni<Object> locked = this.getSession().flatMap(session -> session.createNativeQuery("""
                SELECT setup.event_id FROM event_registration_setup setup
                JOIN event_registration registration ON registration.event_id = setup.event_id
                WHERE registration.token_hash = ?1 FOR UPDATE OF setup""").setParameter(1, tokenHash).getSingleResultOrNull());
        return locked.flatMap(_ -> this.findByTokenHash(tokenHash));
    }

    /** The link with the secret of {@code current} leads nowhere: the one of {@code before} is valid again — how many (0: gone or changed since). */
    public Uni<Integer> takeBackTokenHash(final UUID registrationId, final String current, final String before) {
        return this.update("tokenHash = ?1 where id = ?2 and tokenHash = ?3", before, registrationId, current);
    }

    /** All registrations of a date, the earliest first. */
    public Uni<List<EventRegistration>> listByEvent(final UUID eventId) {
        return this.find("eventId = ?1 order by dateCreated, id", eventId).list();
    }

    /** The confirmed registrations of every date — one query for the whole website (places on its pages). */
    public Uni<List<EventRegistration>> listConfirmed() {
        // any order: counted per date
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

    /**
     * The people of every date whose last day (start, end or end of the series — GREATEST skips what a date does not have) lies before {@code limit}:
     * gone — how many. One statement for the whole website.
     */
    public Uni<Integer> deleteOfDatesEndedBefore(final LocalDate limit) {
        return this.getSession().flatMap(session -> session.createNativeQuery("""
                DELETE FROM event_registration WHERE event_id IN (
                    SELECT e.id FROM event e
                    LEFT JOIN event_end en ON en.event_id = e.id
                    LEFT JOIN event_repeat rp ON rp.event_id = e.id
                    WHERE GREATEST(e.start_date, en.end_date, rp.until_date) < ?1)""").setParameter(1, limit).executeUpdate());
    }
}
