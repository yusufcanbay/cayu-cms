package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.event.boundary.RegistrationListDto;
import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * The registrations for dates in the admin (ticket #31): who signed up, places per day, sign somebody off (the CSV is made in the admin from the list). Only for the dates the person
 * may change (rights per category, EventRights) — the people of other dates stay hidden. Names and addresses never go into the log.
 */
@ApplicationScoped
public class RegistrationAdminService {

    /** The lists are kept to admins (RegistrationSettings). */
    static final String ADMINS_ONLY = "registrations.adminsOnly";

    @Inject
    EventRepository eventRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    RegistrationWaitlist registrationWaitlist;

    @Inject
    EventRights eventRights;

    @Inject
    RegistrationSettings registrationSettings;

    @Inject
    SiteClock siteClock;

    @Inject
    AuditService auditService;

    /** Every date with registration the person may change, the earliest first, with its places — one query for the dates, one for the people. */
    @WithSession
    public Uni<List<RegistrationListDto.Overview>> overview(final SecurityIdentity identity) {
        final Uni<Boolean> shown = this.maySee(identity);
        return shown.flatMap(may -> {
            if (!may) {
                throw ApiErrors.forbidden(ADMINS_ONLY);
            }
            return this.overviewOf(identity);
        });
    }

    private Uni<List<RegistrationListDto.Overview>> overviewOf(final SecurityIdentity identity) {
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<List<Event>> events = this.eventRepository.listByStart();
            return events.flatMap(dates -> {
                final Uni<List<EventRegistration>> registrations = this.registrationRepository.listAllByCreation();
                return registrations.map(list -> {
                    final Map<UUID, List<EventRegistration>> byEvent = list.stream().collect(Collectors.groupingBy(EventRegistration::getEventId));
                    return dates.stream()
                            .filter(event -> event.getRegistration() != null && found.covers(event.getCategories()))
                            .map(event -> this.overviewOf(event, byEvent.getOrDefault(event.getId(), List.of())))
                            .toList();
                });
            });
        });
    }

    /** One date with the people who signed up. */
    @WithSession
    public Uni<RegistrationListDto.Details> details(final SecurityIdentity identity, final UUID eventId) {
        final Uni<Event> event = this.allowed(identity, eventId);
        return event.flatMap(found -> {
            final Uni<List<EventRegistration>> registrations = this.registrationRepository.listByEvent(eventId);
            return registrations.map(list -> new RegistrationListDto.Details(this.overviewOf(found, list), list.stream().map(RegistrationAdminService::entry).toList()));
        });
    }

    /** Somebody signed off by the people running the website (a call, a mail): the places are free, the waiting list moves up. No mail to the one removed. */
    public Uni<Void> remove(final SecurityIdentity identity, final UUID eventId, final UUID registrationId) {
        final Uni<Void> removed = this.removed(identity, eventId, registrationId);
        return removed.call(() -> this.registrationWaitlist.moveUp(eventId));
    }

    @WithTransaction
    Uni<Void> removed(final SecurityIdentity identity, final UUID eventId, final UUID registrationId) {
        final Uni<Event> event = this.allowed(identity, eventId);
        return event
                .call(() -> this.deleted(registrationId, eventId))
                // the date, never the person: the log is kept longer than the registrations
                .call(found -> this.auditService.record(AuditAction.DELETED, AuditEntity.REGISTRATION, registrationId, EventService.label(found)))
                .invoke(() -> Log.infof("registration %s for event %s removed by %s", registrationId, eventId, identity.getPrincipal().getName()))
                .replaceWithVoid();
    }

    private Uni<Void> deleted(final UUID registrationId, final UUID eventId) {
        final Uni<Long> rows = this.registrationRepository.deleteOfEvent(registrationId, eventId);
        return rows.invoke(count -> {
            if (count == 0) {
                throw new NotFoundException();
            }
        }).replaceWithVoid();
    }

    /** Whether the person may see people at all: admins always, the others unless the setting keeps the lists to admins. */
    Uni<Boolean> maySee(final SecurityIdentity identity) {
        if (identity.hasRole(Role.ADMIN_NAME)) {
            return Uni.createFrom().item(true);
        }
        final Uni<RegistrationSettingsDto> settings = this.registrationSettings.get();
        return settings.map(found -> !found.adminsOnly());
    }

    /** The date if it has registration and is the person's — otherwise not found or forbidden. */
    private Uni<Event> allowed(final SecurityIdentity identity, final UUID eventId) {
        final Uni<Boolean> shown = this.maySee(identity);
        return shown.flatMap(may -> {
            if (!may) {
                throw ApiErrors.forbidden(ADMINS_ONLY);
            }
            return this.ownDate(identity, eventId);
        });
    }

    private Uni<Event> ownDate(final SecurityIdentity identity, final UUID eventId) {
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<Event> event = this.eventRepository.findWithParts(eventId);
            return event.map(loaded -> {
                if (loaded == null || loaded.getRegistration() == null) {
                    throw new NotFoundException();
                }
                if (!found.covers(loaded.getCategories())) {
                    throw ApiErrors.forbidden(EventRights.OUTSIDE);
                }
                return loaded;
            });
        });
    }

    private RegistrationListDto.Overview overviewOf(final Event event, final List<EventRegistration> registrations) {
        final LocalDate today = this.siteClock.today();
        final List<LocalDate> days = CalendarEvents.days(CalendarEvents.CalendarEvent.of(event));
        final List<LocalDate> coming = days.stream().filter(day -> !day.isBefore(today)).toList();
        final Map<LocalDate, Integer> free = RegistrationPlaces.free(event.getRegistration(), coming, registrations);
        final List<RegistrationListDto.Day> taken = new ArrayList<>();
        coming.forEach(day -> taken.add(new RegistrationListDto.Day(day, event.getRegistration().getPlaces() - free.get(day))));
        int confirmed = 0;
        int persons = 0;
        int pending = 0;
        int waiting = 0;
        for (final EventRegistration registration : registrations) {
            switch (registration.getStatus()) {
                case CONFIRMED -> {
                    confirmed++;
                    persons += registration.getPersons();
                }
                case PENDING -> pending++;
                case WAITING -> waiting++;
            }
        }
        LocalDate last = days.getLast();
        if (event.getEndDate() != null) {
            last = event.getEndDate();
        }
        return new RegistrationListDto.Overview(event.getId(), new HashMap<>(event.getTitles()), event.getStartDate(), last,
                event.getRegistration().getPlaces(), confirmed, persons, pending, waiting, event.getRegistration().getLastDay(), taken);
    }

    private static RegistrationListDto.Entry entry(final EventRegistration registration) {
        return new RegistrationListDto.Entry(registration.getId(), registration.getName(), registration.getEmail(), registration.getPersons(),
                registration.getDays().stream().sorted().toList(), registration.getStatus(), registration.getDateCreated());
    }
}
