package de.cayu.cms.core.event.control;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.event.boundary.EventCategoryDto;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventCategory;

/** The categories of dates ("Ferien", "Eltern"): new ones at the end; one that still has dates is not deleted. */
@ApplicationScoped
public class EventCategoryService {

    @Inject
    EventCategoryRepository categoryRepository;

    @Inject
    EventRepository eventRepository;

    @Inject
    AuditService auditService;

    /** All categories in their order, each with how many dates are in it. */
    @WithSession
    public Uni<List<EventCategoryDto>> findAll() {
        final Uni<List<EventCategory>> categories = this.categoryRepository.listByPosition();
        return categories.flatMap(list -> {
            // one query for all dates, counted here: a session runs one query at a time, and a small website has few dates
            final Uni<List<Event>> events = this.eventRepository.listByStart();
            return events.map(all -> list.stream().map(category -> toDto(category, inCategory(all, category))).toList());
        });
    }

    @WithTransaction
    public Uni<EventCategoryDto> create(final EventCategoryDto dto) {
        final Uni<Long> count = this.categoryRepository.count();
        return count.flatMap(existing -> {
            final EventCategory category = new EventCategory();
            category.setPosition(existing.intValue());
            category.setNames(stripped(dto.names()));
            return this.categoryRepository.persist(category);
        })
                .call(category -> this.auditService.record(AuditAction.CREATED, AuditEntity.EVENT_CATEGORY, category.getId(), label(category)))
                .invoke(category -> Log.infof("event category %s created", category.getId()))
                .map(category -> toDto(category, 0));
    }

    @WithTransaction
    public Uni<EventCategoryDto> update(final UUID id, final EventCategoryDto dto) {
        final Uni<EventCategory> category = this.findCategory(id);
        return category
                .invoke(found -> found.setNames(stripped(dto.names())))
                .call(found -> this.auditService.record(AuditAction.UPDATED, AuditEntity.EVENT_CATEGORY, id, label(found)))
                .invoke(() -> Log.infof("event category %s updated", id))
                .flatMap(this::counted);
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        final Uni<EventCategory> category = this.findCategory(id);
        return category
                .call(() -> this.requireUnused(id))
                .call(found -> this.auditService.record(AuditAction.DELETED, AuditEntity.EVENT_CATEGORY, id, label(found)))
                .call(() -> this.categoryRepository.deleteRow(id))
                .invoke(() -> Log.infof("event category %s deleted", id))
                .replaceWithVoid();
    }

    private Uni<Void> requireUnused(final UUID id) {
        final Uni<Long> used = this.eventRepository.countInCategory(id);
        return used.invoke(count -> {
            if (count > 0) {
                throw ApiErrors.conflict("events.categoryInUse");
            }
        }).replaceWithVoid();
    }

    private Uni<EventCategoryDto> counted(final EventCategory category) {
        final Uni<Long> events = this.eventRepository.countInCategory(category.getId());
        return events.map(count -> toDto(category, count));
    }

    private Uni<EventCategory> findCategory(final UUID id) {
        final Uni<EventCategory> category = this.categoryRepository.findById(id);
        return category.onItem().ifNull().failWith(NotFoundException::new);
    }

    private static long inCategory(final List<Event> events, final EventCategory category) {
        return events.stream().filter(event -> event.getCategories().contains(category.getId())).count();
    }

    private static Map<String, String> stripped(final Map<String, String> names) {
        final Map<String, String> result = new HashMap<>();
        names.forEach((view, name) -> result.put(view, name.strip()));
        return result;
    }

    private static EventCategoryDto toDto(final EventCategory category, final long events) {
        return new EventCategoryDto(category.getId(), Map.copyOf(category.getNames()), events);
    }

    private static String label(final EventCategory category) {
        return category.getNames().values().stream().sorted().findFirst().orElse("");
    }
}
