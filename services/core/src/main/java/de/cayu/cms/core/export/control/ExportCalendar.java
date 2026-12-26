package de.cayu.cms.core.export.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.event.boundary.EventCategoryDto;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.boundary.RegistrationDto;
import de.cayu.cms.core.event.control.EventCategoryRepository;
import de.cayu.cms.core.event.control.EventRepository;
import de.cayu.cms.core.event.control.EventRules;
import de.cayu.cms.core.event.control.EventService;
import de.cayu.cms.core.event.control.RegistrationRepository;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventCategory;
import de.cayu.cms.core.event.entity.EventRegistration;

/**
 * The calendar in an export ({@code "calendar": {"categories": […], "events": […]}}, from format version 6): the categories in their order with their
 * names per view, the dates as the admin sends them (EventDto: the names of its parts are part of the format — renamed → raise FORMAT_VERSION).
 * Read back, each date is checked as if it were typed in; texts of a view the website does not have are left out.
 */
@ApplicationScoped
public class ExportCalendar {

    @Inject
    EventRepository eventRepository;

    @Inject
    EventCategoryRepository categoryRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    /** The categories in their order and all dates, the earliest first. */
    public record Calendar(List<EventCategory> categories, List<Event> events) {

        /** What an export without a calendar (older than version 6) brings: none. */
        static final Calendar EMPTY = new Calendar(List.of(), List.of());
    }

    /** Not a calendar as the export writes it. */
    static final class BadCalendarException extends IllegalArgumentException {

        BadCalendarException(final String message) {
            super(message);
        }
    }

    /** One after another: they share the database session of the caller. */
    public Uni<Calendar> load() {
        final Uni<List<EventCategory>> categories = this.categoryRepository.listByPosition();
        return categories.flatMap(found -> {
            final Uni<List<Event>> events = this.eventRepository.listByStart();
            return events.map(dates -> new Calendar(found, dates));
        });
    }

    ObjectNode written(final Calendar calendar) {
        final ObjectNode node = this.objectMapper.createObjectNode();
        final ArrayNode categories = node.putArray(ExportJson.CATEGORIES);
        calendar.categories().forEach(category -> categories.addObject()
                .put(ExportJson.ID, category.getId().toString())
                .set(ExportJson.NAMES, this.objectMapper.valueToTree(category.getNames())));
        final ArrayNode events = node.putArray(ExportJson.EVENTS);
        calendar.events().forEach(event -> {
            final EventDto dto = EventService.toDto(event);
            events.add(this.objectMapper.<JsonNode>valueToTree(dto));
        });
        return node;
    }

    /** The calendar of an export, checked; {@code views}: the language views of the website it comes to. */
    Calendar read(final JsonNode node, final Set<String> views) {
        final List<EventCategory> categories = new ArrayList<>();
        final Set<UUID> categoryIds = new HashSet<>();
        int position = 0;
        for (final JsonNode given : node.path(ExportJson.CATEGORIES)) {
            final EventCategoryDto dto = this.valid(this.read(given, EventCategoryDto.class));
            if (dto.id() == null || !categoryIds.add(dto.id())) {
                throw new BadCalendarException("category without id or twice");
            }
            final EventCategory category = new EventCategory();
            category.setId(dto.id());
            category.setPosition(position);
            category.setNames(this.inViews(dto.names(), views));
            if (category.getNames().isEmpty()) {
                throw new BadCalendarException("category without a name in a view of the website");
            }
            categories.add(category);
            position++;
        }
        final List<Event> events = new ArrayList<>();
        final Set<UUID> eventIds = new HashSet<>();
        for (final JsonNode given : node.path(ExportJson.EVENTS)) {
            final EventDto dto = this.valid(this.read(given, EventDto.class));
            if (dto.id() == null || !eventIds.add(dto.id())) {
                throw new BadCalendarException("date without id or twice");
            }
            if (!categoryIds.containsAll(dto.categories())) {
                throw new BadCalendarException("date in a category the export does not have");
            }
            try {
                EventRules.check(dto);
            } catch (final BadRequestException exception) {
                // the code says which rule (events.endBeforeStart …), never what the file says
                throw new BadCalendarException("date against " + exception.getMessage());
            }
            final Event event = new Event();
            event.setId(dto.id());
            final EventDto kept = this.inViews(dto, views);
            EventService.apply(event, kept);
            if (event.getTitles().isEmpty()) {
                throw new BadCalendarException("date without a title in a view of the website");
            }
            events.add(event);
        }
        return new Calendar(categories, events);
    }

    /**
     * The calendar of the export instead of the one there — in the caller's transaction. A category or date the export has again keeps its row, and with
     * a date the people signed up for it: they are no part of an export. The others go, a date with its registrations.
     */
    Uni<Void> replaced(final Calendar calendar) {
        // the categories first: one that goes takes itself off its dates in the database, so the dates are loaded afterwards
        return this.categoriesReplaced(calendar.categories())
                .chain(() -> this.eventsReplaced(calendar.events()))
                .invoke(() -> Log.infof("calendar imported: %d categories, %d dates", calendar.categories().size(), calendar.events().size()));
    }

    private Uni<Void> categoriesReplaced(final List<EventCategory> categories) {
        final Set<UUID> given = categories.stream().map(EventCategory::getId).collect(Collectors.toSet());
        final Uni<List<EventCategory>> existing = this.categoryRepository.listByPosition();
        return existing.flatMap(found -> {
            final Map<UUID, EventCategory> stored = found.stream().collect(Collectors.toMap(EventCategory::getId, Function.identity()));
            return Multi.createFrom().iterable(found)
                    .filter(category -> !given.contains(category.getId()))
                    .onItem().transformToUniAndConcatenate(category -> this.categoryRepository.deleteRow(category.getId()))
                    .collect().last()
                    .chain(() -> Multi.createFrom().iterable(categories)
                            .onItem().transformToUniAndConcatenate(category -> this.categorySaved(category, stored.get(category.getId())))
                            .collect().last());
        }).chain(() -> this.categoryRepository.flush());
    }

    private Uni<Void> eventsReplaced(final List<Event> events) {
        final Set<UUID> given = events.stream().map(Event::getId).collect(Collectors.toSet());
        final Uni<List<Event>> existing = this.eventRepository.listByStart();
        return existing.flatMap(found -> {
            final Map<UUID, Event> stored = found.stream().collect(Collectors.toMap(Event::getId, Function.identity()));
            return Multi.createFrom().iterable(found)
                    .filter(event -> !given.contains(event.getId()))
                    .onItem().transformToUniAndConcatenate(event -> this.eventRepository.deleteRow(event.getId()))
                    .collect().last()
                    .chain(() -> Multi.createFrom().iterable(events)
                            .onItem().transformToUniAndConcatenate(event -> this.eventSaved(event, stored.get(event.getId())))
                            .collect().last());
        }).chain(() -> this.eventRepository.flush());
    }

    /** A new date as it is, one there with everything the export says. */
    private Uni<Event> eventSaved(final Event given, final Event stored) {
        if (stored == null) {
            return this.eventRepository.persist(given);
        }
        final EventDto values = EventService.toDto(given);
        final RegistrationDto registration = EventService.toDto(stored).registration();
        if (values.registration() != null || registration == null) {
            EventService.apply(stored, values);
            return Uni.createFrom().item(stored);
        }
        // the export has no registration for the date: people signed up since keep it, else nobody could see, export or delete them any more
        final Uni<List<EventRegistration>> signedUp = this.registrationRepository.listByEvent(stored.getId());
        return signedUp.map(people -> {
            if (people.isEmpty()) {
                EventService.apply(stored, values);
            } else {
                EventService.apply(stored, values.withRegistration(registration));
            }
            return stored;
        });
    }

    /** A new category as it is, one there with the names and place of the export. */
    private Uni<EventCategory> categorySaved(final EventCategory given, final EventCategory stored) {
        if (stored == null) {
            return this.categoryRepository.persist(given);
        }
        stored.setNames(given.getNames());
        stored.setPosition(given.getPosition());
        return Uni.createFrom().item(stored);
    }

    /** The texts of a date in the views of the website only. */
    private EventDto inViews(final EventDto dto, final Set<String> views) {
        return new EventDto(dto.id(), dto.startDate(), dto.endDate(), dto.startTime(), dto.endTime(), dto.repeat(), dto.registration(),
                this.inViews(dto.titles(), views), this.inViews(dto.places(), views), this.inViews(dto.notes(), views), dto.categories(), dto.status());
    }

    private Map<String, String> inViews(final Map<String, String> texts, final Set<String> views) {
        final Map<String, String> kept = new HashMap<>();
        if (texts != null) {
            texts.forEach((view, text) -> {
                if (views.contains(view)) {
                    kept.put(view, text);
                }
            });
        }
        return kept;
    }

    private <T> T read(final JsonNode value, final Class<T> type) {
        try {
            return this.objectMapper.treeToValue(value, type);
        } catch (final JacksonException exception) {
            // not of the form written by the export (the message would quote the file)
            throw new BadCalendarException("part of the calendar not readable");
        }
    }

    private <T> T valid(final T value) {
        if (value == null || !this.validator.validate(value).isEmpty()) {
            throw new BadCalendarException("part of the calendar not valid");
        }
        return value;
    }
}
