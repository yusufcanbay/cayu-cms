package de.cayu.cms.core.event.control;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.boundary.RegistrationDto;
import de.cayu.cms.core.event.boundary.RepeatDto;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.event.entity.EventRegistrationSetup;
import de.cayu.cms.core.event.entity.EventStatus;
import de.cayu.cms.core.review.control.ReviewService;

/**
 * The dates of the calendar (ticket #32). Rights per category ({@link EventRights}); with the four-eyes principle on (ticket #8) the editorial team
 * makes drafts only — putting a date online and changing or deleting one that is online is for those who review.
 */
@ApplicationScoped
public class EventService {

    @Inject
    EventRepository eventRepository;

    @Inject
    EventCategoryRepository categoryRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    EventRights eventRights;

    @Inject
    ReviewService reviewService;

    @Inject
    AuditService auditService;

    /** The dates the person may change, the earliest first. */
    @WithSession
    public Uni<List<EventDto>> findAll(final SecurityIdentity identity) {
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<List<Event>> events = this.eventRepository.listByStart();
            return events.map(list -> list.stream().filter(event -> found.covers(event.getCategories())).map(EventService::toDto).toList());
        });
    }

    @WithSession
    public Uni<EventDto> find(final SecurityIdentity identity, final UUID id) {
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<Event> event = this.findEvent(id);
            return event.map(loaded -> {
                if (!found.covers(loaded.getCategories())) {
                    throw ApiErrors.forbidden(EventRights.OUTSIDE);
                }
                return toDto(loaded);
            });
        });
    }

    @WithTransaction
    public Uni<EventDto> create(final SecurityIdentity identity, final EventDto dto) {
        EventRules.check(dto);
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope
                .invoke(found -> EventRights.requireNew(found, dto.categories(), identity.getPrincipal().getName()))
                .call(_ -> this.requireCategories(dto.categories()))
                .call(_ -> this.requireMayGoLive(identity, dto.status() == EventStatus.PUBLISHED))
                .flatMap(_ -> {
                    final Event event = new Event();
                    apply(event, dto);
                    return this.eventRepository.persist(event);
                })
                .call(event -> this.auditService.record(AuditAction.CREATED, AuditEntity.EVENT, event.getId(), label(event)))
                .invoke(event -> Log.infof("event %s created (%s)", event.getId(), event.getStatus()))
                .map(EventService::toDto);
    }

    @WithTransaction
    public Uni<EventDto> update(final SecurityIdentity identity, final UUID id, final EventDto dto) {
        EventRules.check(dto);
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<Event> event = this.findEvent(id);
            return event
                    .invoke(loaded -> EventRights.requireChange(found, Set.copyOf(loaded.getCategories()), dto.categories(), identity.getPrincipal().getName()))
                    .call(_ -> this.requireCategories(dto.categories()))
                    .call(loaded -> this.requireMayGoLive(identity, loaded.isPublished() || dto.status() == EventStatus.PUBLISHED))
                    .call(loaded -> this.refuseSwitchingOffWithPeople(loaded, dto))
                    .invoke(loaded -> apply(loaded, dto));
        })
                .call(event -> this.auditService.record(AuditAction.UPDATED, AuditEntity.EVENT, id, label(event)))
                .invoke(event -> Log.infof("event %s updated (%s)", id, event.getStatus()))
                .map(EventService::toDto);
    }

    @WithTransaction
    public Uni<Void> delete(final SecurityIdentity identity, final UUID id) {
        final Uni<EventScope> scope = this.eventRights.of(identity);
        return scope.flatMap(found -> {
            final Uni<Event> event = this.findEvent(id);
            return event
                    .invoke(loaded -> EventRights.requireChange(found, Set.copyOf(loaded.getCategories()), Set.copyOf(loaded.getCategories()),
                            identity.getPrincipal().getName()))
                    .call(loaded -> this.requireMayGoLive(identity, loaded.isPublished()))
                    .call(loaded -> this.auditService.record(AuditAction.DELETED, AuditEntity.EVENT, id, label(loaded)));
        })
                .call(() -> this.eventRepository.deleteRow(id))
                .invoke(() -> Log.infof("event %s deleted", id))
                .replaceWithVoid();
    }

    /**
     * Registration is not switched off while somebody is signed up, whether confirmed, waiting or not confirmed yet: the names and addresses would stay, and
     * nobody could see, export or delete them any more. Its setup is locked, so nobody signs up in between.
     */
    private Uni<Void> refuseSwitchingOffWithPeople(final Event event, final EventDto dto) {
        if (event.getRegistration() == null || dto.registration() != null) {
            return Uni.createFrom().voidItem();
        }
        final Uni<List<EventRegistration>> signedUp = this.registrationRepository.listByEventLocked(event.getId());
        return signedUp.invoke(people -> {
            if (!people.isEmpty()) {
                throw ApiErrors.conflict("events.registrationInUse");
            }
        }).replaceWithVoid();
    }

    /** With the four-eyes principle on, what is (or goes) online is changed only by those who review. */
    private Uni<Void> requireMayGoLive(final SecurityIdentity identity, final boolean live) {
        if (!live) {
            return Uni.createFrom().voidItem();
        }
        return this.reviewService.requireMayChangeLive(identity);
    }

    private Uni<Void> requireCategories(final Set<UUID> categories) {
        if (categories.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Long> found = this.categoryRepository.countByIds(categories);
        return found.invoke(count -> {
            if (count != categories.size()) {
                throw ApiErrors.badRequest("events.categoryUnknown");
            }
        }).replaceWithVoid();
    }

    private Uni<Event> findEvent(final UUID id) {
        final Uni<Event> event = this.eventRepository.findWithParts(id);
        return event.onItem().ifNull().failWith(NotFoundException::new);
    }

    /** The values of the request onto the date — an empty place or note is no row; an end on the first day is no end. */
    public static void apply(final Event event, final EventDto dto) {
        event.setStartDate(dto.startDate());
        final boolean severalDays = dto.endDate() != null && !dto.endDate().equals(dto.startDate());
        event.setEndDate(severalDays ? dto.endDate() : null);
        event.setStartTime(dto.startTime());
        event.setEndTime(dto.endTime());
        final RepeatDto repeat = dto.repeat();
        if (repeat == null) {
            event.setRepeat(null, null);
        } else {
            event.setRepeat(repeat.every(), repeat.until());
        }
        final RegistrationDto registration = dto.registration();
        if (registration == null) {
            event.removeRegistration();
        } else {
            event.setRegistration(registration.places(), registration.personsMax(), registration.daysSelectable(), registration.waitlist(),
                    registration.lastDay());
        }
        replace(event.getTitles(), dto.titles());
        replace(event.getPlaces(), dto.places());
        replace(event.getNotes(), dto.notes());
        event.getCategories().clear();
        event.getCategories().addAll(dto.categories());
        event.setStatus(dto.status());
    }

    /** The texts of the request, stripped — the empty ones left out. */
    private static void replace(final Map<String, String> stored, final Map<String, String> given) {
        stored.clear();
        if (given == null) {
            return;
        }
        given.forEach((view, text) -> {
            final String stripped = text.strip();
            if (!stripped.isEmpty()) {
                stored.put(view, stripped);
            }
        });
    }

    public static EventDto toDto(final Event event) {
        RepeatDto repeat = null;
        if (event.getRepeat() != null) {
            repeat = new RepeatDto(event.getRepeat().getEvery(), event.getRepeat().getUntil());
        }
        final RegistrationDto registration = registrationDto(event.getRegistration());
        return new EventDto(event.getId(), event.getStartDate(), event.getEndDate(), event.getStartTime(), event.getEndTime(), repeat, registration,
                Map.copyOf(event.getTitles()), Map.copyOf(event.getPlaces()), Map.copyOf(event.getNotes()), new HashSet<>(event.getCategories()),
                event.getStatus());
    }

    private static RegistrationDto registrationDto(final EventRegistrationSetup setup) {
        if (setup == null) {
            return null;
        }
        return new RegistrationDto(setup.getPlaces(), setup.getPersonsMax(), setup.isDaysSelectable(), setup.isWaitlist(), setup.getLastDay());
    }

    /** For the log: the date and the first title. */
    /** The name of the date in the log: its first day and title. */
    static String label(final Event event) {
        final String title = event.getTitles().values().stream().sorted().findFirst().orElse("");
        return event.getStartDate() + " " + title;
    }
}
