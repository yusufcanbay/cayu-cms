package de.cayu.cms.core.event;

import java.time.LocalDate;
import java.time.Period;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.event.control.EventCategoryService;
import de.cayu.cms.core.review.control.ReviewSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/** The calendar (ticket #32): dates with optional parts in tables of their own, categories, rights per category, four-eyes principle. */
@QuarkusTest
class EventTest {

    /** An editor of this test: a plain id as the name, as a signed-in person has (RoleAugmentor) — fixed, an annotation needs a constant. */
    private static final String EDITOR = "00000032-0000-4000-8000-000000000001";
    /** An editor with an area (ticket #34) but no category: no dates. */
    private static final String AREA_EDITOR = "00000032-0000-4000-8000-000000000002";
    private static final String EVENTS = "/api/admin/events/";
    private static final String CATEGORIES = "/api/admin/event-categories/";
    private static final String CODE = "code";
    private static final String DRAFT = "DRAFT";
    private static final String PUBLISHED = "PUBLISHED";
    /** A day far ahead, so no test date is in the past. */
    private static final LocalDate FIRST_DAY = LocalDate.parse("2030-05-04");
    /** Three days later — a date over several days. */
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(3);
    private static final String STARTS = "18:00:00";
    private static final String ENDS = "20:30:00";
    /** Before {@link #STARTS} — refused as the end of a date on one day. */
    private static final String TOO_EARLY = "17:00:00";
    /** Registration (ticket #31): 20 places, at most 2 persons each — any sensible values; then fewer places, one person each. */
    private static final int PLACES = 20;
    private static final int PERSONS = 2;
    private static final int FEWER_PLACES = 12;
    private static final int ONE_PERSON = 1;
    /** A day past the longest repetition (two years). */
    private static final LocalDate TOO_FAR = FIRST_DAY.plus(Period.ofYears(2)).plusDays(1);

    @Inject
    UserService userService;

    @Inject
    EventCategoryService categoryService;

    @Inject
    ReviewSettings reviewSettings;

    @Inject
    PageService pageService;

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void aDateWithEveryPartAndWithout() throws Throwable {
        final String category = this.category("Sport");
        final Map<String, Object> full = this.event(category, PUBLISHED);
        full.put("endDate", LAST_DAY.toString());
        full.put("startTime", STARTS);
        full.put("endTime", ENDS);
        full.put("places", Map.of("de", "Turnhalle", "en", " "));
        full.put("notes", Map.of("de", "Bitte Turnschuhe mitbringen"));
        final String id = given().contentType(ContentType.JSON).body(full).when().post(EVENTS).then().statusCode(201)
                .body("endDate", is(LAST_DAY.toString())).body("startTime", is(STARTS)).body("places.de", is("Turnhalle"))
                .body("places.en", nullValue()).extract().path("id");
        given().when().get(EVENTS + id).then().statusCode(200).body("endTime", is(ENDS)).body("notes.de", is("Bitte Turnschuhe mitbringen"));
        given().when().get(CATEGORIES).then().statusCode(200).body("find { it.id == '" + category + "' }.events", is(1));

        // everything optional taken away again: the rows of their own go, the date stays; repeated weekly instead
        final Map<String, Object> plain = this.event(category, PUBLISHED);
        plain.put("repeat", Map.of("every", "WEEKLY", "until", LAST_DAY.plusDays(21).toString()));
        given().contentType(ContentType.JSON).body(plain).when().put(EVENTS + id).then().statusCode(200)
                .body("endDate", nullValue()).body("startTime", nullValue()).body("places.de", nullValue()).body("repeat.every", is("WEEKLY"));
        given().when().get(EVENTS + id).then().statusCode(200).body("endDate", nullValue()).body("startTime", nullValue()).body("endTime", nullValue())
                .body("notes.de", nullValue()).body("repeat.until", is(LAST_DAY.plusDays(21).toString()));
        this.assertNoRow("event_end", id);
        this.assertNoRow("event_start_time", id);
        given().when().get(EVENTS).then().statusCode(200).body("id", hasItem(id));

        // registration on, with a deadline, then changed without, then off: its rows come and go
        plain.put("registration", registration(PLACES, PERSONS, true, LAST_DAY.toString()));
        given().contentType(ContentType.JSON).body(plain).when().put(EVENTS + id).then().statusCode(200)
                .body("registration.places", is(PLACES)).body("registration.personsMax", is(PERSONS)).body("registration.daysSelectable", is(true))
                .body("registration.lastDay", is(LAST_DAY.toString()));
        plain.put("registration", registration(FEWER_PLACES, ONE_PERSON, false, null));
        given().contentType(ContentType.JSON).body(plain).when().put(EVENTS + id).then().statusCode(200)
                .body("registration.places", is(FEWER_PLACES)).body("registration.daysSelectable", is(false)).body("registration.lastDay", nullValue());
        this.assertNoRow("event_registration_deadline", id);
        plain.remove("registration");
        given().contentType(ContentType.JSON).body(plain).when().put(EVENTS + id).then().statusCode(200).body("registration", nullValue());
        this.assertNoRow("event_registration_setup", id);

        given().when().delete(CATEGORIES + category).then().statusCode(409).body(CODE, is("events.categoryInUse"));
        given().when().delete(EVENTS + id).then().statusCode(204);
        given().when().get(EVENTS + id).then().statusCode(404);
        given().when().delete(CATEGORIES + category).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void senselessDatesAreRefused() {
        this.refused(Map.of("endDate", FIRST_DAY.minusDays(1).toString()), "events.endBeforeStart");
        this.refused(Map.of("endTime", ENDS), "events.endTimeWithoutStart");
        this.refused(Map.of("startTime", STARTS, "endTime", TOO_EARLY), "events.endTimeBeforeStart");
        this.refused(Map.of("endDate", LAST_DAY.toString(), "repeat", Map.of("every", "MONTHLY", "until", TOO_FAR.minusYears(1).toString())), "events.repeatOneDay");
        this.refused(Map.of("repeat", Map.of("every", "MONTHLY", "until", FIRST_DAY.toString())), "events.repeatUntil");
        this.refused(Map.of("repeat", Map.of("every", "MONTHLY", "until", TOO_FAR.toString())), "events.repeatTooLong");
        this.refused(Map.of("categories", List.of(UUID.randomUUID().toString())), "events.categoryUnknown");
        this.refused(Map.of("registration", registration(PLACES, PERSONS, false, FIRST_DAY.plusDays(1).toString())), "events.registrationLastDay");
        // no title: refused by the validation of the request
        given().contentType(ContentType.JSON).body(Map.of("startDate", FIRST_DAY.toString(), "titles", Map.of(), "categories", List.of(), "status", DRAFT))
                .when().post(EVENTS).then().statusCode(400);
    }

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorsWithCategoriesChangeOnlyTheirDates() throws Throwable {
        this.person(EDITOR, "Termine Redaktion");
        this.person(AREA_EDITOR, "Bereich ohne Termine");
        final String mine = this.categoryAsAdmin("Klasse 5a");
        final String other = this.categoryAsAdmin("Förderverein");
        final UUID editor = UUID.fromString(EDITOR);
        // made while the editor still had every date: a date of the whole website, without a category
        final String whole = given().contentType(ContentType.JSON).body(this.event(null, DRAFT)).when().post(EVENTS).then().statusCode(201).extract().path("id");
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setEventCategories(editor, Set.of(UUID.fromString(mine)), null));
        try {
            // a date without a category is not theirs: neither taken over into their category nor deleted
            given().contentType(ContentType.JSON).body(this.event(mine, DRAFT)).when().put(EVENTS + whole).then().statusCode(403).body(CODE, is("events.outside"));
            given().when().delete(EVENTS + whole).then().statusCode(403);
            given().when().get(EVENTS + "scope").then().statusCode(200).body("all", is(false)).body("categories", hasItem(mine));
            final String own = given().contentType(ContentType.JSON).body(this.event(mine, PUBLISHED)).when().post(EVENTS).then().statusCode(201)
                    .extract().path("id");
            given().contentType(ContentType.JSON).body(this.event(other, PUBLISHED)).when().post(EVENTS).then().statusCode(403).body(CODE, is("events.outside"));
            // adding a category that is not theirs: refused, even with their own still on it
            final Map<String, Object> both = this.event(mine, PUBLISHED);
            both.put("categories", List.of(mine, other));
            given().contentType(ContentType.JSON).body(both).when().put(EVENTS + own).then().statusCode(403);
            given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", "Neu"))).when().post(CATEGORIES).then().statusCode(403)
                    .body(CODE, is("events.wholeOnly"));
            final List<String> listed = given().when().get(EVENTS).then().statusCode(200).extract().path("id");
            assertThat(listed).contains(own);
            given().when().delete(EVENTS + own).then().statusCode(204);
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setEventCategories(editor, Set.of(), null));
            given().when().delete(EVENTS + whole).then().statusCode(204);
        }
    }

    /** The only category of a person deleted (by an admin): no dates — not suddenly all of them. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorsWhoseOnlyCategoryIsDeletedDoNotGetAllDates() throws Throwable {
        this.person(EDITOR, "Termine Redaktion");
        final UUID category = UUID.fromString(this.categoryAsAdmin("Bald weg"));
        final UUID editor = UUID.fromString(EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setEventCategories(editor, Set.of(category), null));
        try {
            VertxContextSupport.subscribeAndAwait(() -> this.categoryService.delete(category));

            given().when().get(EVENTS + "scope").then().statusCode(200).body("all", is(false));
            given().contentType(ContentType.JSON).body(this.event(null, DRAFT)).when().post(EVENTS).then().statusCode(403).body(CODE, is("events.outside"));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setEventCategories(editor, Set.of(), null));
        }
    }

    @Test
    @TestSecurity(user = AREA_EDITOR, roles = Role.EDITOR_NAME)
    void editorsWithAnAreaButNoCategoryHaveNoDates() throws Throwable {
        this.person(AREA_EDITOR, "Bereich ohne Termine");
        final UUID page = this.anyPage();
        final UUID editor = UUID.fromString(AREA_EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(page), null));
        try {
            given().contentType(ContentType.JSON).body(this.event(null, DRAFT)).when().post(EVENTS).then().statusCode(403).body(CODE, is("events.outside"));
            given().when().get(EVENTS).then().statusCode(200).body("size()", is(0));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(), null));
        }
    }

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void withTheFourEyesPrincipleTheEditorialTeamMakesDraftsOnly() throws Throwable {
        this.person(EDITOR, "Termine Redaktion");
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
        try {
            given().contentType(ContentType.JSON).body(this.event(null, PUBLISHED)).when().post(EVENTS).then().statusCode(403)
                    .body(CODE, is("review.liveReviewersOnly"));
            final String draft = given().contentType(ContentType.JSON).body(this.event(null, DRAFT)).when().post(EVENTS).then().statusCode(201)
                    .body("status", is(DRAFT)).extract().path("id");
            given().contentType(ContentType.JSON).body(this.event(null, PUBLISHED)).when().put(EVENTS + draft).then().statusCode(403);
            given().when().delete(EVENTS + draft).then().statusCode(204);
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        }
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void adminsGetNoCategories() throws Throwable {
        final String category = this.category("Ferien");
        given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", "Schulferien"))).when().put(CATEGORIES + category).then().statusCode(200)
                .body("names.de", is("Schulferien"));
        given().when().get(CATEGORIES).then().statusCode(200).body("id", hasItem(category));
        given().when().put(CATEGORIES + UUID.randomUUID()).then().statusCode(not(200));
        given().when().delete(CATEGORIES + category).then().statusCode(204);
    }

    /** A date on {@link #FIRST_DAY} in this category (null: none). */
    private Map<String, Object> event(final String category, final String status) {
        final Map<String, Object> event = new HashMap<>();
        event.put("startDate", FIRST_DAY.toString());
        event.put("titles", Map.of("de", "Sportfest"));
        if (category == null) {
            event.put("categories", List.of());
        } else {
            event.put("categories", List.of(category));
        }
        event.put("status", status);
        return event;
    }

    /** A registration as the admin sends it — {@code lastDay} null: none. */
    private static Map<String, Object> registration(final int places, final int persons, final boolean daysSelectable, final String lastDay) {
        final Map<String, Object> registration = new HashMap<>(Map.of("places", places, "personsMax", persons, "daysSelectable", daysSelectable));
        registration.put("lastDay", lastDay);
        return registration;
    }

    private void refused(final Map<String, Object> parts, final String code) {
        final Map<String, Object> event = this.event(null, DRAFT);
        event.putAll(parts);
        given().contentType(ContentType.JSON).body(event).when().post(EVENTS).then().statusCode(400).body(CODE, is(code));
    }

    private String category(final String name) {
        return given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", name))).when().post(CATEGORIES).then().statusCode(201).extract().path("id");
    }

    /** A category made directly (the editor of a test may not make one). */
    private String categoryAsAdmin(final String name) throws Throwable {
        final UUID id = UUID.randomUUID();
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO event_category (id, position, date_created, date_modified, version) VALUES (?1, 0, now(), now(), 0)")
                        .setParameter(1, id).executeUpdate()
                        .flatMap(_ -> session.createNativeQuery("INSERT INTO event_category_translation (category_id, language, name) VALUES (?1, 'de', ?2)")
                                .setParameter(1, id).setParameter(2, name).executeUpdate()))));
        return id.toString();
    }

    /** The optional part is gone from its table, not only from the answer. */
    private void assertNoRow(final String table, final String event) throws Throwable {
        final Object rows = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("SELECT count(*) FROM " + table + " WHERE event_id = CAST(?1 AS uuid)").setParameter(1, event)
                        .getSingleResult())));
        assertThat(((Number) rows).longValue()).as(table).isZero();
    }

    /** A page of its own, as the area of the editor. */
    private UUID anyPage() throws Throwable {
        final String unique = "termine-bereich-" + UUID.randomUUID();
        final PageCreateDto dto = new PageCreateDto(PageType.PAGE, Map.of("de", new TranslationDto(unique, unique, null)), null, null, null);
        final PageDto page = VertxContextSupport.subscribeAndAwait(() -> this.pageService.create(dto));
        return page.id();
    }

    private void person(final String id, final String name) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO app_user (id, name) VALUES (CAST(?1 AS uuid), ?2) ON CONFLICT DO NOTHING")
                        .setParameter(1, id).setParameter(2, name).executeUpdate()
                        .flatMap(_ -> session.createNativeQuery("INSERT INTO user_role (user_id, role) VALUES (CAST(?1 AS uuid), 'EDITOR') ON CONFLICT DO NOTHING")
                                .setParameter(1, id).executeUpdate()))));
    }
}
