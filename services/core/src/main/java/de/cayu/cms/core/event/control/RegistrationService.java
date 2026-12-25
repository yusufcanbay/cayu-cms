package de.cayu.cms.core.event.control;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedMap;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.SecretTokens;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.form.control.FormSubmissionService;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.publish.control.RegistrationPage;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * Registration for dates (ticket #31), the public side: sign up on the page of a date (double opt-in — a place is taken only after the click in the
 * mail), confirm, sign off. Like the forms: only from the own website, a hidden field against bots (they see "sent" and learn nothing), the same
 * limits per visitor. Nothing of what was typed goes into the log.
 */
@ApplicationScoped
public class RegistrationService {

    /** How long a registration waits for the click in the mail — the mail says "24 hours" (registrationMailConfirmText). */
    static final Duration PENDING_VALID = Duration.ofHours(24);
    /** The fields of the form on the page of a date (registration.html of the theme). */
    public static final String NAME = "name";
    public static final String EMAIL = "email";
    public static final String PERSONS = "persons";
    public static final String DAY = "day";
    public static final String CONSENT = "consent";
    /** Sent with the days to choose from (a hidden field), so "none ticked" can be told from "nothing to choose". */
    public static final String DAY_OFFERED = "days";
    /** What a ticked checkbox sends. */
    private static final String TICKED = "on";
    /** Length of the column event_registration.name. */
    private static final int MAX_NAME = 200;
    /** More fields than the form has: sent by something else. */
    private static final Set<String> FIELDS = Set.of(NAME, EMAIL, PERSONS, DAY, DAY_OFFERED, CONSENT, FormSubmissionService.HONEYPOT, FormSubmissionService.VIEW);
    /** The limits of the forms count registrations per date apart from the forms. */
    private static final String LIMIT_KEY = "registration-";

    @Inject
    EventRepository eventRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    RegistrationMail registrationMail;

    @Inject
    RegistrationWaitlist registrationWaitlist;

    @Inject
    FormSubmissionService formSubmissionService;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteClock siteClock;

    /** What was typed in, checked. {@code days}: the ticked days (none: the date has no choice). */
    record Request(String name, String email, int persons, Set<LocalDate> days) {
    }

    /** A registration kept or confirmed, with its date — for the mail after the transaction. {@code place}: on the waiting list (0: not waiting). */
    record Kept(RegistrationPage page, EventRegistration registration, Event event, List<LocalDate> days, int place) {

        Kept(final RegistrationPage page, final EventRegistration registration, final Event event, final List<LocalDate> days) {
            this(page, registration, event, days, 0);
        }

        static Kept refused(final RegistrationPage page) {
            return new Kept(page, null, null, List.of());
        }
    }

    /** What a click on a button of a mail led to: the page to show, and whether places were taken or freed (then the website shows others). */
    public record Click(RegistrationPage page, boolean placesChanged) {

        static Click unchanged(final RegistrationPage page) {
            return new Click(page, false);
        }
    }

    /** Signed off: the date it was for, and whether the registration had places there. */
    record SignedOff(UUID eventId, boolean hadPlaces) {
    }

    /** Somebody signs up on the page of a date in {@code view}: the page to show next. */
    public Uni<RegistrationPage> submit(final UUID eventId, final MultivaluedMap<String, String> params, final String client, final String origin,
                                        final String referer, final String view, final String siteName) {
        if (!this.formSubmissionService.fromOwnSite(origin, referer)) {
            Log.infof("registration for event %s refused: not sent from the website", eventId);
            return Uni.createFrom().item(RegistrationPage.FAILED);
        }
        if (!FormSubmissionService.value(params, FormSubmissionService.HONEYPOT).isEmpty()) {
            Log.infof("registration for event %s: hidden field filled, taken for a bot", eventId);
            return Uni.createFrom().item(RegistrationPage.SENT);
        }
        final Request request = read(params);
        if (request == null) {
            Log.infof("registration for event %s refused: not filled in as the form asks", eventId);
            return Uni.createFrom().item(RegistrationPage.FAILED);
        }
        final String token = SecretTokens.newToken();
        final Uni<Kept> kept = this.kept(eventId, request, view, SecretTokens.hash(token), client);
        return kept.flatMap(result -> {
            if (result.registration() == null) {
                return Uni.createFrom().item(result.page());
            }
            final Uni<Void> mailed = this.registrationMail.askToConfirm(result.registration(), result.event(), token, result.days(), siteName);
            return mailed.replaceWith(RegistrationPage.SENT)
                    .onFailure().recoverWithUni(failure -> this.mailFailed(result.registration(), failure));
        });
    }

    /** The first mail did not go out: nobody can confirm, so nothing is kept. */
    private Uni<RegistrationPage> mailFailed(final EventRegistration registration, final Throwable failure) {
        Log.warnf("registration %s: mail to confirm not sent (%s), deleted", registration.getId(), MailSender.failureOf(failure));
        final Uni<Long> deleted = this.forget(registration.getId());
        return deleted.replaceWith(RegistrationPage.FAILED);
    }

    @WithTransaction
    Uni<Long> forget(final UUID registrationId) {
        return this.registrationRepository.deleteRow(registrationId);
    }

    /** Checked against the date and its places, kept as waiting for the click in the mail. */
    @WithTransaction
    Uni<Kept> kept(final UUID eventId, final Request request, final String view, final String tokenHash, final String client) {
        final Uni<Event> found = this.eventRepository.findWithParts(eventId);
        return found.flatMap(event -> {
            if (event == null || !event.isPublished() || event.getRegistration() == null) {
                return Uni.createFrom().item(Kept.refused(RegistrationPage.CLOSED));
            }
            final Uni<List<EventRegistration>> registrations = this.registrationRepository.listByEvent(eventId);
            return registrations.flatMap(list -> {
                final List<LocalDate> days = CalendarEvents.days(CalendarEvents.CalendarEvent.of(event));
                final RegistrationPlaces.Decision decision = RegistrationPlaces.decide(event.getRegistration(), days, this.siteClock.today(), request.days(),
                        request.persons(), list);
                if (!decision.taken()) {
                    Log.infof("registration for event %s refused: %s", eventId, decision.refused());
                    return Uni.createFrom().item(Kept.refused(decision.refused()));
                }
                // counted only for what would be kept and mailed, as for the forms: made-up dates must not use up the limit of the whole website
                if (!this.rateLimiter.allow(LIMIT_KEY + eventId, client)) {
                    Log.warnf("registration for event %s refused: too many from %s", eventId, RateLimiter.sender(client));
                    return Uni.createFrom().item(Kept.refused(RegistrationPage.FAILED));
                }
                final EventRegistration registration = EventRegistration.pending(eventId, request.name(), request.email(), request.persons(), view,
                        decision.days(), tokenHash);
                final Uni<EventRegistration> saved = this.registrationRepository.persist(registration);
                return saved
                        .invoke(stored -> Log.infof("registration %s for event %s waits for the click in the mail", stored.getId(), eventId))
                        .map(stored -> new Kept(RegistrationPage.SENT, stored, event, this.daysOf(stored, days)));
            });
        });
    }

    /** The link in the first mail, button clicked: the places are taken if there is still room — then the second mail. */
    public Uni<Click> confirm(final String token, final String siteName) {
        if (!SecretTokens.plausible(token)) {
            return Uni.createFrom().item(Click.unchanged(RegistrationPage.INVALID));
        }
        final Uni<Kept> confirmed = this.confirmed(SecretTokens.hash(token));
        return confirmed.flatMap(result -> {
            if (result.registration() == null) {
                return Uni.createFrom().item(Click.unchanged(result.page()));
            }
            if (result.registration().isWaiting()) {
                final Uni<Void> waiting = this.registrationMail.waiting(result.registration(), result.event(), token, result.days(), result.place(), siteName);
                return waiting.map(_ -> Click.unchanged(result.page()));
            }
            final Uni<Void> mailed = this.registrationMail.confirmed(result.registration(), result.event(), token, result.days(), siteName);
            return mailed
                    .call(() -> this.registrationMail.notifyNew(result.registration(), result.event(), result.days()))
                    .map(_ -> new Click(result.page(), true));
        });
    }

    /**
     * Confirmed in the transaction, the setup of the date locked: two clicks at once never take the last place twice, nor mail twice.
     * Again: nothing changes.
     */
    @WithTransaction
    Uni<Kept> confirmed(final String tokenHash) {
        final Uni<EventRegistration> found = this.registrationRepository.findByTokenHashLocked(tokenHash);
        return found.flatMap(registration -> {
            if (registration == null) {
                return Uni.createFrom().item(Kept.refused(RegistrationPage.INVALID));
            }
            if (registration.isConfirmed()) {
                return Uni.createFrom().item(Kept.refused(RegistrationPage.CONFIRMED));
            }
            if (registration.isWaiting()) {
                return Uni.createFrom().item(Kept.refused(RegistrationPage.WAITING));
            }
            if (!stillValid(registration.getDateCreated(), Instant.now())) {
                return Uni.createFrom().item(Kept.refused(RegistrationPage.INVALID));
            }
            final Uni<List<EventRegistration>> registrations = this.registrationRepository.listByEvent(registration.getEventId());
            return registrations.flatMap(list -> {
                final Uni<Event> event = this.eventRepository.findWithParts(registration.getEventId());
                return event.map(loaded -> this.confirmedOn(registration, loaded, list));
            });
        });
    }

    private Kept confirmedOn(final EventRegistration registration, final Event event, final List<EventRegistration> registrations) {
        if (event == null || !event.isPublished() || event.getRegistration() == null) {
            return Kept.refused(RegistrationPage.CLOSED);
        }
        final List<LocalDate> days = CalendarEvents.days(CalendarEvents.CalendarEvent.of(event));
        final RegistrationPlaces.Decision decision = RegistrationPlaces.decide(event.getRegistration(), days, this.siteClock.today(), registration.getDays(),
                registration.getPersons(), registrations);
        if (!decision.taken()) {
            Log.infof("registration %s not confirmed: %s", registration.getId(), decision.refused());
            return Kept.refused(decision.refused());
        }
        if (decision.waiting()) {
            final int place = RegistrationPlaces.waitingPlace(registration, registrations);
            registration.waitForPlace();
            Log.infof("registration %s for event %s confirmed onto the waiting list", registration.getId(), event.getId());
            return new Kept(RegistrationPage.WAITING, registration, event, this.daysOf(registration, days), place);
        }
        registration.confirm();
        Log.infof("registration %s for event %s confirmed", registration.getId(), event.getId());
        return new Kept(RegistrationPage.CONFIRMED, registration, event, this.daysOf(registration, days));
    }

    /** The link in the second mail (or the first), button clicked: the registration is deleted, its places are free — the waiting list moves up. */
    public Uni<Click> cancel(final String token) {
        if (!SecretTokens.plausible(token)) {
            return Uni.createFrom().item(Click.unchanged(RegistrationPage.INVALID));
        }
        final Uni<SignedOff> signedOff = this.signedOff(SecretTokens.hash(token));
        return signedOff.flatMap(gone -> {
            if (gone == null) {
                return Uni.createFrom().item(Click.unchanged(RegistrationPage.INVALID));
            }
            final Uni<Integer> moved = this.registrationWaitlist.moveUp(gone.eventId());
            return moved.map(count -> new Click(RegistrationPage.CANCELLED, gone.hadPlaces() || count > 0));
        });
    }

    /** Deleted — null for a secret that is no registration (any more: signed off by another click at the same moment). */
    @WithTransaction
    Uni<SignedOff> signedOff(final String tokenHash) {
        final Uni<EventRegistration> found = this.registrationRepository.findByTokenHashLocked(tokenHash);
        return found.flatMap(registration -> {
            if (registration == null) {
                return Uni.createFrom().nullItem();
            }
            final Uni<Long> deleted = this.registrationRepository.deleteRow(registration.getId());
            return deleted
                    .invoke(() -> Log.infof("registration %s for event %s signed off", registration.getId(), registration.getEventId()))
                    .map(_ -> new SignedOff(registration.getEventId(), registration.isConfirmed()));
        });
    }

    /** The view a registration was made in (its pages and mails speak it) — null for a secret that is no registration. */
    @WithSession
    public Uni<String> viewOf(final String token) {
        if (!SecretTokens.plausible(token)) {
            return Uni.createFrom().nullItem();
        }
        final Uni<EventRegistration> found = this.registrationRepository.findByTokenHash(SecretTokens.hash(token));
        return found.map(registration -> registration == null ? null : registration.getLanguage());
    }

    /** The link of a registration not confirmed yet holds up to exactly a day after it was sent, not a moment longer. */
    static boolean stillValid(final Instant created, final Instant now) {
        return !created.plus(PENDING_VALID).isBefore(now);
    }

    /** Never confirmed: gone after a day — nobody can use the link any more, and CaYu keeps no address it was not asked to keep. */
    @Scheduled(every = "1h", delayed = "5m")
    @WithTransaction
    public Uni<Void> forgetUnconfirmed() {
        final Uni<Long> deleted = this.registrationRepository.deletePendingBefore(Instant.now().minus(PENDING_VALID));
        return deleted.invoke(count -> {
            if (count > 0) {
                Log.infof("%d unconfirmed registration(s) deleted", count);
            }
        }).replaceWithVoid();
    }

    private List<LocalDate> daysOf(final EventRegistration registration, final List<LocalDate> days) {
        final LocalDate today = this.siteClock.today();
        final List<LocalDate> coming = days.stream().filter(day -> !day.isBefore(today)).toList();
        return RegistrationPlaces.daysOf(registration.getDays(), coming);
    }

    /** The form as sent, checked — null if something is missing or not as the form asks (no consent, an address that is none, a day that is none). */
    static Request read(final MultivaluedMap<String, String> params) {
        for (final String key : params.keySet()) {
            if (!FIELDS.contains(key) || (!DAY.equals(key) && params.get(key).size() > 1)) {
                return null;
            }
        }
        final String name = FormSubmissionService.value(params, NAME);
        final String email = FormSubmissionService.value(params, EMAIL);
        if (name.isEmpty() || name.length() > MAX_NAME || name.indexOf('\n') >= 0 || TextRules.CONTROL_CHARACTERS.matcher(name).find()) {
            return null;
        }
        if (email.length() > TextRules.EMAIL_LENGTH || !TextRules.EMAIL_PATTERN.matcher(email).matches()) {
            return null;
        }
        if (!TICKED.equals(FormSubmissionService.value(params, CONSENT))) {
            return null;
        }
        int persons = 1;
        final String given = FormSubmissionService.value(params, PERSONS);
        final Set<LocalDate> days = new HashSet<>();
        try {
            if (!given.isEmpty()) {
                persons = Integer.parseInt(given);
            }
            for (final String day : params.getOrDefault(DAY, List.of())) {
                days.add(LocalDate.parse(day));
            }
        } catch (final NumberFormatException | DateTimeParseException exception) {
            // not a number or not a day: not sent by the form
            return null;
        }
        // the form offers days only where one may choose: then at least one must be ticked
        final boolean choosing = params.containsKey(DAY) || params.containsKey(DAY_OFFERED);
        if (choosing && days.isEmpty()) {
            return null;
        }
        return new Request(name, email, persons, days);
    }
}
