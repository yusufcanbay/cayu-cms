package de.cayu.cms.core.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.common.SecretTokens;
import de.cayu.cms.core.event.control.RegistrationMail;
import de.cayu.cms.core.event.control.RegistrationService;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.update.control.UpdateLock;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;

/**
 * Registration for dates (ticket #31), the public side: the page of the date, sign up, confirm by the button behind the link of the mail, places per
 * day, sign off — and what is refused.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class RegistrationTest {

    private static final String ORIGIN = "http://localhost:8080";
    private static final String EVENTS = "/api/admin/events/";
    private static final String REGISTRATION = "/api/registration/";
    private static final String LOCATION = "Location";
    private static final String ADMIN = "/api/admin/registrations/";
    /** Days ahead of the first time — never past while the test runs. */
    private static final int AHEAD = 10;
    /** Weekly three times: the last time two weeks after the first. */
    private static final int WEEKS = 2;
    /** Two places a day, at most two persons per registration: one family fills a day. */
    private static final int PLACES = 2;
    private static final int PERSONS = 2;
    private static final int ONE = 1;
    /** One more sign-up than a visitor may send in a row (RateLimiter.PER_CLIENT). */
    private static final int BEYOND_LIMIT = 6;
    /** Waited two days for the click: longer than a link holds (24 hours). */
    private static final int DAYS_WAITED = 2;
    private static final String FAMILY = "familie@example.org";
    private static final String SINGLE = "einzeln@example.org";
    private static final String LATE = "spaet@example.org";
    /** How the website (German) says the places still free, the number after it. */
    private static final String FREE = "Freie Plätze: ";

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    @Inject
    RegistrationService registrationService;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @Test
    void signUpConfirmFillTheDayAndSignOff() throws IOException {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final LocalDate second = first.plusWeeks(1);
        final LocalDate last = first.plusWeeks(WEEKS);
        final String event = this.event(first, last, null);
        try {
            // the page of the date: the form with every coming day ticked, the persons, the consent
            final String page = this.registrationPage(event);
            assertThat(page).contains(FREE + PLACES);
            assertThat(page).contains("action=\"/api/registration/" + event + "\"", "value=\"" + first + "\" checked", "value=\"" + last + "\" checked",
                    "name=\"persons\"", "name=\"consent\"", "noindex");
            assertThat(this.eventsBlock()).contains("href=\"/registration/" + event + "/\"", FREE + PLACES);

            // a family for the whole series: a mail with the link, the link shows the button, the button confirms
            this.signUp(event, FAMILY, PERSONS, List.of(first, second, last)).header(LOCATION, endsWith("/registration/sent/"));
            final String family = this.token(FAMILY, RegistrationMail.CONFIRM_PATH);
            // somebody for the first day, not confirmed yet: the family's click comes first
            this.signUp(event, LATE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/sent/"));
            final String late = this.token(LATE, RegistrationMail.CONFIRM_PATH);
            given().when().get(REGISTRATION + "confirm/" + family).then().statusCode(200).header("Cache-Control", is("no-store"))
                    .body(containsString("value=\"" + family + "\""), containsString("action=\"/api/registration/confirm\""));
            this.confirm(family).header(LOCATION, endsWith("/registration/confirmed/"));
            final String cancel = this.token(FAMILY, RegistrationMail.CANCEL_PATH);
            assertThat(cancel).isEqualTo(family);
            // clicked again: still confirmed, no second mail
            this.mailbox.clear();
            this.confirm(family).header(LOCATION, endsWith("/registration/confirmed/"));
            assertThat(this.mailbox.getTotalMessagesSent()).isZero();

            // every day is full now: the website says so, and offers no form or link to sign up ...
            assertThat(this.registrationPage(event)).contains("Alle Plätze sind vergeben").doesNotContain("name=\"consent\"");
            assertThat(this.eventsBlock()).contains("ausgebucht").doesNotContain("href=\"/registration/" + event + "/\"");
            // ... refused when confirming one sent before ...
            this.confirm(late).header(LOCATION, endsWith("/registration/full/"));
            // ... and when sending
            this.signUp(event, SINGLE, ONE, List.of(second)).header(LOCATION, endsWith("/registration/full/"));
            assertThat(this.mailbox.getMailsSentTo(SINGLE)).isEmpty();

            // the family signs off behind the link of the second mail: the places are free, one day can be taken alone
            given().when().get(REGISTRATION + "cancel/" + cancel).then().statusCode(200).body(containsString("action=\"/api/registration/cancel\""));
            this.post("cancel", cancel).header(LOCATION, endsWith("/registration/cancelled/"));
            this.post("cancel", cancel).header(LOCATION, endsWith("/registration/invalid/"));
            this.signUp(event, SINGLE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/sent/"));
            this.confirm(this.token(SINGLE, RegistrationMail.CONFIRM_PATH)).header(LOCATION, endsWith("/registration/confirmed/"));
            // one place taken on the first day only: counted per day
            assertThat(this.registrationPage(event)).contains(first + "\" checked", FREE + ONE, FREE + PLACES);

            // the admin: the date with its places per day, the people, one signed off by hand
            given().when().get(ADMIN).then().statusCode(200).body("find { it.eventId == '" + event + "' }.confirmed", is(ONE))
                    .body("find { it.eventId == '" + event + "' }.days[0].taken", is(ONE)).body("find { it.eventId == '" + event + "' }.days[1].taken", is(0));
            // the one refused as full still waits (until it expires): shown as waiting, taking no place
            final String found = "registrations.find { it.email == '" + SINGLE + "' }";
            final String single = given().when().get(ADMIN + event).then().statusCode(200).body("registrations.email", contains(LATE, SINGLE))
                    .body("registrations.find { it.email == '" + LATE + "' }.status", is("PENDING"))
                    .body(found + ".days", contains(first.toString())).body(found + ".status", is("CONFIRMED")).body("event.pending", is(ONE))
                    .extract().path(found + ".id");
            given().when().delete(ADMIN + event + "/" + single).then().statusCode(204);
            given().when().delete(ADMIN + event + "/" + single).then().statusCode(404);
            // in the log once, by the date — never the name or address of the person
            given().queryParam("type", "Registration").queryParam("action", "DELETED").queryParam("q", first.toString()).when().get("/api/admin/audit").then().statusCode(200)
                    .body("findAll { it.entityId == '" + single + "' }.label", contains(startsWith(first.toString())));
            given().when().get(ADMIN + event).then().statusCode(200).body("registrations", hasSize(ONE)).body("event.days[0].taken", is(0));
            // signed off by hand: the place is free on the website again
            assertThat(this.registrationPage(event)).doesNotContain(FREE + ONE);
            given().when().get(ADMIN + UUID.randomUUID()).then().statusCode(404);
            assertThat(this.mailbox.getMailsSentTo(SINGLE).getLast().getText()).contains(RegistrationMail.CANCEL_PATH);
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    @Test
    void theLastDayToSignUpIsStillOpen() {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        // the last day is today: signing up still works — "past it" is refused in whatIsRefused
        final String event = this.event(first, first.plusWeeks(WEEKS), this.siteClock.today());
        try {
            this.signUp(event, SINGLE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/sent/"));
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    @Test
    void whatIsRefused() {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final String event = this.event(first, first.plusWeeks(WEEKS), null);
        final String closed = this.event(first, first.plusWeeks(WEEKS), this.siteClock.today().minusDays(ONE));
        try {
            // from another website, without consent, without a day ticked, a day the date does not have, too many persons
            given().redirects().follow(false).header("Origin", "https://evil.example").formParams(this.form(SINGLE, ONE)).formParam("day", first.toString())
                    .when().post(REGISTRATION + event).then().statusCode(303).header(LOCATION, endsWith("/registration/failed/"));
            final Map<String, Object> noConsent = this.form(SINGLE, ONE);
            noConsent.remove("consent");
            this.request().formParams(noConsent).formParam("day", first.toString()).when().post(REGISTRATION + event).then()
                    .header(LOCATION, endsWith("/registration/failed/"));
            this.request().formParams(this.form(SINGLE, ONE)).when().post(REGISTRATION + event).then().header(LOCATION, endsWith("/registration/failed/"));
            this.signUp(event, SINGLE, ONE, List.of(first.plusDays(ONE))).header(LOCATION, endsWith("/registration/failed/"));
            this.signUp(event, SINGLE, PERSONS + ONE, List.of(first)).header(LOCATION, endsWith("/registration/failed/"));
            // past the last day to sign up
            this.signUp(closed, SINGLE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/closed/"));
            // a bot fills the hidden field: it reads "sent", nothing is kept or mailed
            this.request().formParams(this.form(SINGLE, ONE)).formParam("day", first.toString()).formParam("website", "http://spam.example")
                    .when().post(REGISTRATION + event).then().header(LOCATION, endsWith("/registration/sent/"));
            assertThat(this.mailbox.getTotalMessagesSent()).isZero();
            // a secret that is no registration
            given().redirects().follow(false).when().get(REGISTRATION + "confirm/" + SecretTokens.newToken()).then().statusCode(303)
                    .header(LOCATION, endsWith("/registration/invalid/"));
            this.confirm("too-short").header(LOCATION, endsWith("/registration/invalid/"));
            this.post("cancel", "too-short").header(LOCATION, endsWith("/registration/invalid/"));
            // a name over two lines, an address that is none, persons that are no number, a field twice
            this.request().formParams(this.form(SINGLE, ONE)).formParam("day", first.toString()).formParam("name", "Zeile\nZwei")
                    .when().post(REGISTRATION + event).then().header(LOCATION, endsWith("/registration/failed/"));
            this.request().formParams(this.form("keine-adresse", ONE)).formParam("day", first.toString())
                    .when().post(REGISTRATION + event).then().header(LOCATION, endsWith("/registration/failed/"));
            final Map<String, Object> words = this.form(SINGLE, ONE);
            words.put("persons", "zwei");
            this.request().formParams(words).formParam("day", first.toString()).when().post(REGISTRATION + event).then()
                    .header(LOCATION, endsWith("/registration/failed/"));
            this.request().formParams(this.form(SINGLE, ONE)).formParam("day", first.toString()).formParam("email", LATE)
                    .when().post(REGISTRATION + event).then().header(LOCATION, endsWith("/registration/failed/"));
            // more than the limit per visitor (RateLimiter: five in ten minutes): refused before anything is kept
            for (int sent = 0; sent < BEYOND_LIMIT; sent++) {
                this.signUp(event, SINGLE, ONE, List.of(first));
            }
            this.signUp(event, SINGLE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/failed/"));
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
            given().when().delete(EVENTS + closed).then().statusCode(204);
        }
    }

    @Test
    void aDateOverSeveralDaysWithTimesAndALinkThatExpired() throws Throwable {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final Map<String, Object> registration = new HashMap<>(Map.of("places", PLACES, "personsMax", ONE, "daysSelectable", false));
        final String event = given().contentType(ContentType.JSON).body(Map.of("startDate", first.toString(), "endDate", first.plusDays(PERSONS).toString(),
                        "startTime", "09:00", "endTime", "16:00", "registration", registration, "titles", Map.of("de", "Projekttage"),
                        "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201).extract().path("id");
        try {
            // one form for all days: no days to tick, no persons to give; the mail names first and last day with the times — the title in German,
            // the only language the date has
            final Map<String, Object> form = this.form(SINGLE, ONE);
            form.remove("days");
            form.remove("persons");
            form.put("view", "en");
            this.request().formParams(form).when().post(REGISTRATION + event).then().statusCode(303).header(LOCATION, endsWith("/en/registration/sent/"));
            final String text = this.mailbox.getMailsSentTo(SINGLE).getLast().getText();
            assertThat(text).contains("Projekttage", " – ", "09:00", "16:00");
            final String token = this.token(SINGLE, RegistrationMail.CONFIRM_PATH);

            // never clicked for two days: the link holds no more, and the hourly clean-up deletes it
            VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session
                    .createNativeQuery("UPDATE event_registration SET date_created = now() - make_interval(days => ?1) WHERE event_id = CAST(?2 AS uuid)")
                    .setParameter(1, DAYS_WAITED).setParameter(2, event).executeUpdate())));
            this.confirm(token).header(LOCATION, endsWith("/en/registration/invalid/"));
            VertxContextSupport.subscribeAndAwait(() -> this.registrationService.forgetUnconfirmed());
            given().redirects().follow(false).when().get(REGISTRATION + "confirm/" + token).then().statusCode(303)
                    .header(LOCATION, endsWith("/registration/invalid/"));
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    @Test
    void fullWithAWaitingListTheNextMoveUpWhenPlacesBecomeFree() throws IOException {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final String event = this.eventWithWaitlist(first);
        try {
            this.signUp(event, FAMILY, PERSONS, List.of(), false).header(LOCATION, endsWith("/registration/sent/"));
            this.confirm(this.token(FAMILY, RegistrationMail.CONFIRM_PATH)).header(LOCATION, endsWith("/registration/confirmed/"));
            final String familyCancel = this.token(FAMILY, RegistrationMail.CANCEL_PATH);

            // full, but the waiting list is open: the website says so and keeps the form and the link
            assertThat(this.registrationPage(event)).contains("Warteliste").contains("name=\"consent\"");
            assertThat(this.eventsBlock()).contains("ausgebucht, Warteliste offen").contains("href=\"/registration/" + event + "/\"");

            // two more confirm: both on the waiting list, in the order they came — the place in the mail
            this.signUp(event, SINGLE, ONE, List.of(), false).header(LOCATION, endsWith("/registration/sent/"));
            this.signUp(event, LATE, ONE, List.of(), false).header(LOCATION, endsWith("/registration/sent/"));
            final String single = this.token(SINGLE, RegistrationMail.CONFIRM_PATH);
            final String late = this.token(LATE, RegistrationMail.CONFIRM_PATH);
            this.confirm(single).header(LOCATION, endsWith("/registration/waiting/"));
            this.confirm(late).header(LOCATION, endsWith("/registration/waiting/"));
            assertThat(this.mailbox.getMailsSentTo(SINGLE).getLast().getText()).contains("Platz 1");
            assertThat(this.mailbox.getMailsSentTo(LATE).getLast().getText()).contains("Platz 2");
            // clicked again: still waiting, no new mail
            this.mailbox.clear();
            this.confirm(single).header(LOCATION, endsWith("/registration/waiting/"));
            assertThat(this.mailbox.getTotalMessagesSent()).isZero();
            given().when().get(ADMIN + event).then().statusCode(200).body("event.waiting", is(PERSONS)).body("event.days[0].taken", is(PERSONS))
                    .body("registrations.find { it.email == '" + SINGLE + "' }.status", is("WAITING"));

            // the family signs off: two places free, both move up — each a mail with a new link to sign off
            this.post("cancel", familyCancel).header(LOCATION, endsWith("/registration/cancelled/"));
            final Mail movedUp = this.mailbox.getMailsSentTo(SINGLE).getLast();
            assertThat(movedUp.getText()).contains("Platz frei geworden");
            final String singleCancel = this.token(SINGLE, RegistrationMail.CANCEL_PATH);
            assertThat(singleCancel).isNotEqualTo(single);
            assertThat(this.mailbox.getMailsSentTo(LATE).getLast().getText()).contains("Platz frei geworden");
            given().when().get(ADMIN + event).then().statusCode(200).body("event.waiting", is(0)).body("event.confirmed", is(PERSONS));
            // the old link of the waiting list mail is gone, the new one signs off
            this.post("cancel", single).header(LOCATION, endsWith("/registration/invalid/"));
            this.post("cancel", singleCancel).header(LOCATION, endsWith("/registration/cancelled/"));
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    @Test
    void signedOffByHandOrMorePlacesTheWaitingMoveUp() {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final String event = this.eventWithWaitlist(first);
        try {
            this.signUp(event, FAMILY, PERSONS, List.of(), false);
            this.confirm(this.token(FAMILY, RegistrationMail.CONFIRM_PATH));
            this.signUp(event, SINGLE, ONE, List.of(), false);
            this.confirm(this.token(SINGLE, RegistrationMail.CONFIRM_PATH)).header(LOCATION, endsWith("/registration/waiting/"));
            this.signUp(event, LATE, ONE, List.of(), false);
            this.confirm(this.token(LATE, RegistrationMail.CONFIRM_PATH)).header(LOCATION, endsWith("/registration/waiting/"));

            // one more place on the date: the first waiting moves up, the next waits on
            final Map<String, Object> dto = given().when().get(EVENTS + event).then().statusCode(200).extract().as(Map.class);
            @SuppressWarnings("unchecked")
            final Map<String, Object> registration = (Map<String, Object>) dto.get("registration");
            registration.put("places", PLACES + ONE);
            given().contentType(ContentType.JSON).body(dto).when().put(EVENTS + event).then().statusCode(200);
            given().when().get(ADMIN + event).then().statusCode(200)
                    .body("registrations.find { it.email == '" + SINGLE + "' }.status", is("CONFIRMED"))
                    .body("registrations.find { it.email == '" + LATE + "' }.status", is("WAITING"));

            // the family signed off by hand: the last one moves up
            final String family = given().when().get(ADMIN + event).then().extract().path("registrations.find { it.email == '" + FAMILY + "' }.id");
            given().when().delete(ADMIN + event + "/" + family).then().statusCode(204);
            given().when().get(ADMIN + event).then().statusCode(200).body("event.waiting", is(0))
                    .body("registrations.find { it.email == '" + LATE + "' }.status", is("CONFIRMED"));
            assertThat(this.mailbox.getMailsSentTo(LATE).getLast().getText()).contains("Platz frei geworden");
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    /** Switched off, the names and addresses would stay without anybody able to see or delete them: not while somebody is signed up, not even unconfirmed. */
    @Test
    void registrationIsNotSwitchedOffWhileSomebodyIsSignedUp() {
        final String event = this.eventWithWaitlist(this.siteClock.today().plusDays(AHEAD));
        try {
            this.signUp(event, SINGLE, ONE, List.of(), false).header(LOCATION, endsWith("/registration/sent/"));
            final Map<String, Object> date = new HashMap<>(given().when().get(EVENTS + event).then().statusCode(200).extract().jsonPath().getMap(""));
            final Map<String, Object> switchedOff = new HashMap<>(date);
            switchedOff.put("registration", null);
            given().contentType(ContentType.JSON).body(switchedOff).when().put(EVENTS + event).then().statusCode(409).body("code", is("events.registrationInUse"));
            // the people are still there to see, and everything else about the date can be changed
            given().when().get(ADMIN + event).then().statusCode(200).body("registrations", hasSize(ONE));
            date.put("titles", Map.of("de", "Infoabend neu"));
            given().contentType(ContentType.JSON).body(date).when().put(EVENTS + event).then().statusCode(200).body("titles.de", is("Infoabend neu"));

            // the last one signed off: now it can go
            final String single = given().when().get(ADMIN + event).then().extract().path("registrations[0].id");
            given().when().delete(ADMIN + event + "/" + single).then().statusCode(204);
            given().contentType(ContentType.JSON).body(switchedOff).when().put(EVENTS + event).then().statusCode(200);
            given().when().get(ADMIN + event).then().statusCode(404);
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    /** The way back of a failed update would lose what is stored now: people are told that it did not work, and can try again later. */
    @Test
    void whileAnUpdateRunsNoRegistrationIsStoredConfirmedOrCancelled() throws IOException {
        final LocalDate first = this.siteClock.today().plusDays(AHEAD);
        final String event = this.event(first, first.plusWeeks(WEEKS), null);
        final Path lock = this.siteConfig.dir().toAbsolutePath().resolve(UpdateLock.FILE);
        try {
            this.signUp(event, FAMILY, ONE, List.of(first)).header(LOCATION, endsWith("/registration/sent/"));
            final String token = this.token(FAMILY, RegistrationMail.CONFIRM_PATH);
            this.mailbox.clear();

            Files.writeString(lock, String.valueOf(Instant.now().getEpochSecond()));
            this.signUp(event, SINGLE, ONE, List.of(first)).header(LOCATION, endsWith("/registration/failed/"));
            this.confirm(token).header(LOCATION, endsWith("/registration/failed/"));
            this.post("cancel", token).header(LOCATION, endsWith("/registration/failed/"));
            assertThat(this.mailbox.getTotalMessagesSent()).isZero();

            // the update is through: the link of the mail still works
            Files.delete(lock);
            this.confirm(token).header(LOCATION, endsWith("/registration/confirmed/"));
        } finally {
            Files.deleteIfExists(lock);
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    /** A date on one day online with registration and a waiting list: two places, at most two persons. */
    private String eventWithWaitlist(final LocalDate day) {
        final Map<String, Object> registration = Map.of("places", PLACES, "personsMax", PERSONS, "daysSelectable", false, "waitlist", true);
        return given().contentType(ContentType.JSON).body(Map.of("startDate", day.toString(), "registration", registration, "titles", Map.of("de", "Infoabend"),
                        "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201).extract().path("id");
    }

    /** A weekly date online with registration — {@code lastDay} null: up to the date. */
    private String event(final LocalDate first, final LocalDate last, final LocalDate lastDay) {
        final Map<String, Object> registration = new HashMap<>(Map.of("places", PLACES, "personsMax", PERSONS, "daysSelectable", true));
        registration.put("lastDay", lastDay == null ? null : lastDay.toString());
        return given().contentType(ContentType.JSON).body(Map.of("startDate", first.toString(), "repeat", Map.of("every", "WEEKLY", "until", last.toString()),
                        "registration", registration, "titles", Map.of("de", "Kurs"), "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201).extract().path("id");
    }

    private ValidatableResponse signUp(final String event, final String email, final int persons, final List<LocalDate> days) {
        return this.signUp(event, email, persons, days, true);
    }

    /** {@code choosing}: the form offers days (a repeated date that lets people choose) — a date on one day sends none. */
    private ValidatableResponse signUp(final String event, final String email, final int persons, final List<LocalDate> days, final boolean choosing) {
        final Map<String, Object> form = this.form(email, persons);
        if (!choosing) {
            form.remove("days");
        }
        final RequestSpecification request = this.request().formParams(form);
        days.forEach(day -> request.formParam("day", day.toString()));
        return request.when().post(REGISTRATION + event).then().statusCode(303);
    }

    private Map<String, Object> form(final String email, final int persons) {
        return new HashMap<>(Map.of("view", "de", "name", "Familie Muster", "email", email, "persons", String.valueOf(persons), "consent", "on",
                "days", "offered"));
    }

    private RequestSpecification request() {
        return given().redirects().follow(false).header("Origin", ORIGIN);
    }

    private ValidatableResponse confirm(final String token) {
        return this.post("confirm", token);
    }

    private ValidatableResponse post(final String action, final String token) {
        return given().redirects().follow(false).formParam("token", token).when().post(REGISTRATION + action).then().statusCode(303);
    }

    /** The secret of the link in the newest mail to {@code email} that leads to {@code path}. */
    private String token(final String email, final String path) {
        final List<Mail> mails = this.mailbox.getMailsSentTo(email);
        assertThat(mails).isNotEmpty();
        final String text = mails.getLast().getText();
        final int start = text.indexOf(path);
        assertThat(start).as("link in the mail").isNotNegative();
        final String rest = text.substring(start + path.length());
        final int end = rest.indexOf('\n');
        if (end < 0) {
            return rest.strip();
        }
        return rest.substring(0, end).strip();
    }

    /** The page to sign up for the date, as the website has it now. */
    private String registrationPage(final String event) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/registration/" + event + "/index.html"));
    }

    /** A page with the block "Termine" showing the calendar: the dates link to their registration. */
    private String eventsBlock() throws IOException {
        final String slug = "kurse-" + UUID.randomUUID();
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Kurse")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("source", "calendar"))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        try {
            return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
        } finally {
            given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
        }
    }
}
