package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.boundary.RegistrationDto;
import de.cayu.cms.core.event.boundary.RepeatDto;
import de.cayu.cms.core.event.control.EventCategoryRepository;
import de.cayu.cms.core.event.control.EventRepository;
import de.cayu.cms.core.event.control.EventRules;
import de.cayu.cms.core.event.control.EventService;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventCategory;
import de.cayu.cms.core.event.entity.EventRegistrationSetup;
import de.cayu.cms.core.event.entity.EventStatus;
import de.cayu.cms.core.event.entity.RepeatEvery;
import de.cayu.cms.core.export.control.ExportCalendar;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * The calendar of a website template ({@code "calendar"}, see TemplateJson): written from the website in its main language, the days counted from
 * today ({@code "$date:+21"}), so a template is never full of past dates; the categories by key, a block names one as {@code $category:c1}. Applied,
 * the dates come in as drafts — and only into an empty calendar: during a new version of the website (both share the calendar) the real dates
 * stay among themselves. Going online (SiteLaunch) puts the drafts online.
 */
@ApplicationScoped
public class TemplateCalendar {

    /** The most days a template counts from today: DATE in TemplateContent lets 3 digits through. */
    static final long MAX_DAYS = 999;
    /** Start of the key of a category of dates in the template: {@code c1}, {@code c2} … ({@code $category:c1}), counted from 1 as people count. */
    private static final String CATEGORY_KEY = "c";
    /** A day counted from today, as TemplateContent reads it: {@code $date:+21}, {@code $date:-3}. */
    private static final String DAYS_FROM_TODAY = "$date:";

    @Inject
    EventRepository eventRepository;

    @Inject
    EventCategoryRepository categoryRepository;

    @Inject
    SiteClock siteClock;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    TemplateContent templateContent;

    /** A date of a template, read: as the admin would send it (without categories), and the keys of its categories. */
    record TemplateEvent(EventDto dto, List<String> categories) {
    }

    // ---- the website as a template ----

    /** The key of each category with a name in {@code language} ({@code c1}, {@code c2} … in their order) — blocks name them by it. */
    Map<UUID, String> categoryKeys(final ExportCalendar.Calendar calendar, final String language) {
        final Map<UUID, String> keys = new LinkedHashMap<>();
        for (final EventCategory category : calendar.categories()) {
            if (category.getNames().containsKey(language)) {
                keys.put(category.getId(), CATEGORY_KEY + (keys.size() + 1));
            }
        }
        return keys;
    }

    /**
     * The calendar as the template writes it — null without a date to bring. Left out: dates without a title in {@code language}, those already over
     * and those further away than a template can count.
     */
    ObjectNode written(final ExportCalendar.Calendar calendar, final String language, final Map<UUID, String> keys) {
        final LocalDate today = this.siteClock.today();
        final ArrayNode events = this.objectMapper.createArrayNode();
        for (final Event event : calendar.events()) {
            final ObjectNode written = this.event(event, language, keys, today);
            if (written != null) {
                events.add(written);
            }
        }
        if (events.isEmpty()) {
            return null;
        }
        final ObjectNode node = this.objectMapper.createObjectNode();
        final ArrayNode categories = node.putArray(TemplateJson.CATEGORIES);
        calendar.categories().stream()
                .filter(category -> keys.containsKey(category.getId()))
                .forEach(category -> categories.addObject()
                        .put(TemplateJson.KEY, keys.get(category.getId()))
                        .set(TemplateJson.NAME, this.written(category.getNames(), language)));
        node.set(TemplateJson.EVENTS, events);
        return node;
    }

    ObjectNode event(final Event event, final String language, final Map<UUID, String> keys, final LocalDate today) {
        final String title = event.getTitles().get(language);
        LocalDate last = event.getStartDate();
        if (event.getEndDate() != null) {
            last = event.getEndDate();
        }
        if (event.getRepeat() != null) {
            last = event.getRepeat().getUntil();
        }
        if (title == null || last.isBefore(today) || ChronoUnit.DAYS.between(today, last) > MAX_DAYS
                || ChronoUnit.DAYS.between(event.getStartDate(), today) > MAX_DAYS) {
            return null;
        }
        final ObjectNode node = this.objectMapper.createObjectNode();
        node.put(TemplateJson.DATE, relative(event.getStartDate(), today));
        if (event.getEndDate() != null) {
            node.put(TemplateJson.UNTIL, relative(event.getEndDate(), today));
        }
        if (event.getStartTime() != null) {
            node.put(TemplateJson.FROM, event.getStartTime().toString());
        }
        if (event.getEndTime() != null) {
            node.put(TemplateJson.TO, event.getEndTime().toString());
        }
        if (event.getRepeat() != null) {
            node.putObject(TemplateJson.REPEAT)
                    .put(TemplateJson.EVERY, event.getRepeat().getEvery().name())
                    .put(TemplateJson.UNTIL, relative(event.getRepeat().getUntil(), today));
        }
        final EventRegistrationSetup registration = event.getRegistration();
        if (registration != null) {
            final ObjectNode written = node.putObject(TemplateJson.REGISTRATION)
                    .put(TemplateJson.PLACES, registration.getPlaces())
                    .put(TemplateJson.PERSONS_MAX, registration.getPersonsMax())
                    .put(TemplateJson.DAYS_SELECTABLE, registration.isDaysSelectable())
                    .put(TemplateJson.WAITLIST, registration.isWaitlist());
            if (registration.getLastDay() != null) {
                written.put(TemplateJson.LAST_DAY, relative(registration.getLastDay(), today));
            }
        }
        node.set(TemplateJson.TITLE, this.written(event.getTitles(), language));
        if (!event.getPlaces().isEmpty()) {
            node.set(TemplateJson.PLACE, this.written(event.getPlaces(), language));
        }
        if (!event.getNotes().isEmpty()) {
            node.set(TemplateJson.NOTE, this.written(event.getNotes(), language));
        }
        final ArrayNode categories = this.objectMapper.createArrayNode();
        event.getCategories().stream().filter(keys::containsKey).map(keys::get).sorted().forEach(categories::add);
        if (!categories.isEmpty()) {
            node.set(TemplateJson.CATEGORIES, categories);
        }
        return node;
    }

    /** {@code $date:+21} — the day counted from today, as TemplateContent reads it back. */
    private static String relative(final LocalDate day, final LocalDate today) {
        final long days = ChronoUnit.DAYS.between(today, day);
        if (days < 0) {
            return DAYS_FROM_TODAY + days;
        }
        return DAYS_FROM_TODAY + "+" + days;
    }

    // ---- a template applied ----

    /**
     * The categories and dates of the template, in the website's main language {@code language} (texts written in {@code from}), as drafts —
     * only into an empty calendar; {@code ids} learns which category a {@code $category:c1} stands for. In the transaction of the template.
     */
    Uni<Void> created(final JsonNode template, final String from, final String language, final Set<String> others, final Map<String, String> ids) {
        // texts in several languages move to the website's as those of the pages do (format 14)
        final JsonNode calendar = this.templateContent.inLanguage(template.path(TemplateJson.CALENDAR).deepCopy(), from, language, others);
        if (!calendar.path(TemplateJson.EVENTS).isArray() || calendar.path(TemplateJson.EVENTS).isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Long> dates = this.eventRepository.count();
        return dates.flatMap(dateCount -> {
            final Uni<Long> categories = this.categoryRepository.count();
            return categories.flatMap(categoryCount -> {
                if (dateCount > 0 || categoryCount > 0) {
                    Log.infof("calendar of the template left out: the calendar has dates already");
                    return Uni.createFrom().voidItem();
                }
                return this.persisted(calendar, language, ids);
            });
        });
    }

    private Uni<Void> persisted(final JsonNode calendar, final String language, final Map<String, String> ids) {
        final Map<String, UUID> keys = new LinkedHashMap<>();
        final List<EventCategory> categories = new ArrayList<>();
        for (final JsonNode given : calendar.path(TemplateJson.CATEGORIES)) {
            final String key = given.path(TemplateJson.KEY).asString("");
            final Map<String, String> names = texts(given.path(TemplateJson.NAME), language);
            if (key.isEmpty() || !names.containsKey(language) || keys.containsKey(key)) {
                continue;
            }
            final EventCategory category = new EventCategory();
            category.setId(UUID.randomUUID());
            category.setPosition(categories.size());
            category.setNames(names);
            categories.add(category);
            keys.put(key, category.getId());
            ids.put(TemplateJson.CATEGORY_REF + key, category.getId().toString());
        }
        final List<Event> events = new ArrayList<>();
        for (final TemplateEvent read : this.events(calendar, language, EventStatus.DRAFT)) {
            final Set<UUID> in = new HashSet<>();
            read.categories().stream().filter(keys::containsKey).map(keys::get).forEach(in::add);
            final EventDto dto = read.dto();
            final Event event = new Event();
            EventService.apply(event, new EventDto(null, dto.startDate(), dto.endDate(), dto.startTime(), dto.endTime(), dto.repeat(), dto.registration(),
                    dto.titles(), dto.places(), dto.notes(), in, dto.status()));
            events.add(event);
        }
        return Multi.createFrom().iterable(categories)
                .onItem().transformToUniAndConcatenate(category -> this.categoryRepository.persist(category))
                .collect().last()
                .chain(() -> this.categoryRepository.flush())
                .chain(() -> Multi.createFrom().iterable(events)
                        .onItem().transformToUniAndConcatenate(event -> this.eventRepository.persist(event))
                        .collect().last())
                .invoke(() -> Log.infof("calendar of the template applied: %d categories, %d dates", categories.size(), events.size()))
                .replaceWithVoid();
    }

    // ---- shown before it is applied ----

    /** The dates of the template as the preview shows them, online; a category keeps its key as its id (the blocks name it so, see SiteTemplatePreview). */
    public List<CalendarEvents.CalendarEvent> preview(final JsonNode template, final String language) {
        final List<CalendarEvents.CalendarEvent> shown = new ArrayList<>();
        int number = 0;
        for (final TemplateEvent read : this.events(template.path(TemplateJson.CALENDAR), language, EventStatus.PUBLISHED)) {
            number++;
            final EventDto dto = read.dto();
            RepeatEvery every = null;
            LocalDate until = null;
            if (dto.repeat() != null) {
                every = dto.repeat().every();
                until = dto.repeat().until();
            }
            // not a draft: a template shows its dates as the website will have them once it is chosen; no sign-up from a preview
            shown.add(new CalendarEvents.CalendarEvent("event-" + number, dto.startDate(), dto.endDate(), dto.startTime(), dto.endTime(), every, until,
                    dto.titles(), dto.places(), dto.notes(), Set.copyOf(read.categories()), false, null, null));
        }
        return shown;
    }

    /** The keys of the template's categories as the preview names them ({@code $category:c1} → {@code c1}). */
    void previewIds(final JsonNode template, final Map<String, String> ids) {
        template.path(TemplateJson.CALENDAR).path(TemplateJson.CATEGORIES)
                .forEach(category -> ids.put(TemplateJson.CATEGORY_REF + category.path(TemplateJson.KEY).asString(), category.path(TemplateJson.KEY).asString()));
    }

    /**
     * The dates of the template, each checked as if it were typed in — one that is not sensible (a template edited by hand) is left out, the rest
     * comes all the same; a single text counts for {@code language}, texts per language are taken as they are.
     */
    private List<TemplateEvent> events(final JsonNode calendar, final String language, final EventStatus status) {
        final LocalDate today = this.siteClock.today();
        final List<TemplateEvent> events = new ArrayList<>();
        for (final JsonNode given : calendar.path(TemplateJson.EVENTS)) {
            final TemplateEvent read = this.event(given, language, status, today);
            if (read != null) {
                events.add(read);
            }
        }
        return events;
    }

    TemplateEvent event(final JsonNode given, final String language, final EventStatus status, final LocalDate today) {
        try {
            final LocalDate start = this.day(given.path(TemplateJson.DATE), today);
            final LocalDate end = this.day(given.path(TemplateJson.UNTIL), today);
            final LocalTime startTime = this.time(given.path(TemplateJson.FROM));
            final LocalTime endTime = this.time(given.path(TemplateJson.TO));
            RepeatDto repeat = null;
            final JsonNode repeated = given.path(TemplateJson.REPEAT);
            if (repeated.isObject()) {
                repeat = new RepeatDto(RepeatEvery.valueOf(repeated.path(TemplateJson.EVERY).asString()), this.day(repeated.path(TemplateJson.UNTIL), today));
            }
            final RegistrationDto registration = this.registration(given.path(TemplateJson.REGISTRATION), today);
            final Map<String, String> titles = texts(given.path(TemplateJson.TITLE), language);
            final Map<String, String> places = texts(given.path(TemplateJson.PLACE), language);
            final Map<String, String> notes = texts(given.path(TemplateJson.NOTE), language);
            final EventDto dto = new EventDto(null, start, end, startTime, endTime, repeat, registration, titles, places, notes, Set.of(),
                    status);
            if (start == null || !this.validator.validate(dto).isEmpty()) {
                Log.warnf("date of a template left out: not complete");
                return null;
            }
            EventRules.check(dto);
            final List<String> categories = new ArrayList<>();
            given.path(TemplateJson.CATEGORIES).forEach(key -> categories.add(key.asString()));
            return new TemplateEvent(dto, categories);
        } catch (final BadRequestException | IllegalArgumentException | DateTimeParseException exception) {
            Log.warnf("date of a template left out: %s", exception.getClass().getSimpleName());
            return null;
        }
    }

    /** A day of the template ({@code "$date:+21"} or an ISO day); null without one. */
    private LocalDate day(final JsonNode value, final LocalDate today) {
        if (!value.isString()) {
            return null;
        }
        return LocalDate.parse(TemplateContent.dayFrom(value.asString(), today));
    }

    /** Registration of a date of the template (from version 10) — null without; checked with the rest of the date. */
    private RegistrationDto registration(final JsonNode value, final LocalDate today) {
        if (!value.isObject()) {
            return null;
        }
        return new RegistrationDto(value.path(TemplateJson.PLACES).asInt(), value.path(TemplateJson.PERSONS_MAX).asInt(),
                value.path(TemplateJson.DAYS_SELECTABLE).asBoolean(), value.path(TemplateJson.WAITLIST).asBoolean(false), this.day(value.path(TemplateJson.LAST_DAY), today));
    }

    private LocalTime time(final JsonNode value) {
        if (!value.isString()) {
            return null;
        }
        return LocalTime.parse(value.asString());
    }

    /** One text ({@code "Sportfest"}) for {@code language}, or one per language ({@code {"de": …, "en": …}}) — empty ones left out. */
    static Map<String, String> texts(final JsonNode value, final String language) {
        final Map<String, String> texts = new LinkedHashMap<>();
        if (value.isObject()) {
            value.properties().forEach(entry -> {
                final String text = entry.getValue().asString("").strip();
                if (entry.getKey().matches(Languages.KEY_PATTERN) && !text.isEmpty()) {
                    texts.put(entry.getKey(), text);
                }
            });
            return texts;
        }
        final String text = value.asString("").strip();
        if (!text.isEmpty()) {
            texts.put(language, text);
        }
        return texts;
    }

    /** Written back: one text if the date has only the main language (as before format 14), else one per language. */
    private JsonNode written(final Map<String, String> texts, final String language) {
        if (texts.size() == 1 && texts.containsKey(language)) {
            return this.objectMapper.getNodeFactory().stringNode(texts.get(language));
        }
        final ObjectNode node = this.objectMapper.createObjectNode();
        texts.forEach(node::put);
        return node;
    }
}
