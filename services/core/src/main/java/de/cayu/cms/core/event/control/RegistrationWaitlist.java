package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.SecretTokens;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * The waiting list of a date (ticket #42): when places become free — somebody signed off, was signed off in the admin, the date got more places — the
 * ones waiting move up (RegistrationPlaces.movingUp) and get the mail "you are signed up" with a new link to sign off. Its own transaction, after the
 * change that freed the places: the setup of the date is locked, so two of these never give the same place twice.
 */
@ApplicationScoped
public class RegistrationWaitlist {

    @Inject
    EventRepository eventRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    RegistrationMail registrationMail;

    @Inject
    SiteClock siteClock;

    /**
     * Moved up: the registration, its date, the new secret for the link to sign off, the hash of the one before, its coming days — for the mail after the
     * transaction.
     */
    record Moved(EventRegistration registration, Event event, String token, String hashBefore, List<LocalDate> days) {
    }

    /** Whoever fits moves up and is mailed; a mail not sent changes nothing about that (the place is theirs all the same). How many moved up. */
    public Uni<Integer> moveUp(final UUID eventId) {
        final Uni<List<Moved>> moved = this.moved(eventId);
        // one after the other: each mail reads the settings of the website, and one session takes one query at a time
        return moved.call(list -> Multi.createFrom().iterable(list).onItem().transformToUniAndConcatenate(this::mailed).collect().asList())
                .map(List::size);
    }

    private Uni<Void> mailed(final Moved moved) {
        final Uni<Void> confirmed = this.registrationMail.movedUp(moved.registration(), moved.event(), moved.token(), moved.days())
                .onFailure().recoverWithUni(failure -> this.mailFailed(moved, failure));
        return confirmed.call(() -> this.registrationMail.notifyNew(moved.registration(), moved.event(), moved.days()));
    }

    /** The new link never reached the person: the one they have, from the mail of the waiting list, signs off again. */
    private Uni<Void> mailFailed(final Moved moved, final Throwable failure) {
        final UUID registrationId = moved.registration().getId();
        Log.warnf("registration %s: mail after moving up not sent (%s), its link before stays valid", registrationId, MailSender.failureOf(failure));
        final Uni<Integer> takenBack = this.takenBack(moved);
        return takenBack
                .onFailure().invoke(error -> Log.errorf(error, "registration %s: the link before could not be made valid again", registrationId))
                .onFailure().recoverWithItem(0)
                .replaceWithVoid();
    }

    @WithTransaction
    Uni<Integer> takenBack(final Moved moved) {
        final String current = SecretTokens.hash(moved.token());
        return this.registrationRepository.takeBackTokenHash(moved.registration().getId(), current, moved.hashBefore());
    }

    @WithTransaction
    Uni<List<Moved>> moved(final UUID eventId) {
        final Uni<List<EventRegistration>> locked = this.registrationRepository.listByEventLocked(eventId);
        return locked.flatMap(registrations -> {
            if (registrations.stream().noneMatch(EventRegistration::isWaiting)) {
                return Uni.createFrom().item(List.<Moved>of());
            }
            final Uni<Event> event = this.eventRepository.findWithParts(eventId);
            return event.map(loaded -> this.movedOn(loaded, registrations));
        });
    }

    /** A date gone, unpublished or without registration lets nobody move up: there is nothing to come to. */
    private List<Moved> movedOn(final Event event, final List<EventRegistration> registrations) {
        if (event == null || !event.isPublished() || event.getRegistration() == null) {
            return List.of();
        }
        final LocalDate today = this.siteClock.today();
        final List<LocalDate> coming = CalendarEvents.days(CalendarEvents.CalendarEvent.of(event)).stream().filter(day -> !day.isBefore(today)).toList();
        final List<EventRegistration> moving = RegistrationPlaces.movingUp(event.getRegistration(), coming, registrations);
        return moving.stream().map(registration -> {
            final String token = SecretTokens.newToken();
            final String hashBefore = registration.getTokenHash();
            registration.moveUp(SecretTokens.hash(token));
            Log.infof("registration %s for event %s moved up from the waiting list", registration.getId(), event.getId());
            return new Moved(registration, event, token, hashBefore, RegistrationPlaces.daysOf(registration.getDays(), coming));
        }).toList();
    }
}
