package de.cayu.cms.core.event.control;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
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

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * The settings of the registration for dates (ticket #31, step 5): checked, shown on the form of a date (days to keep, privacy page), a mail to the
 * website on a confirmed registration, lists kept to admins, and the people deleted a while after the date.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
class RegistrationSettingsTest {

    private static final String SETTINGS = "/api/admin/registrations/settings";
    private static final String ADMIN = "/api/admin/registrations/";
    private static final String EVENTS = "/api/admin/events/";
    private static final String PAGES = "/api/admin/pages/";
    private static final String ORIGIN = "http://localhost:8080";
    private static final String LOCATION = "Location";
    /** Kept two weeks instead of the default month: the form names this number. */
    private static final int KEEP_DAYS = 14;
    /** Beyond the bounds of 1 to 365 days: refused. */
    private static final int NO_DAYS = 0;
    private static final int OVER_A_YEAR = 366;
    /** Days ahead of the date — never past while the test runs. */
    private static final int AHEAD = 10;
    /** Two places, at most two persons per registration. */
    private static final int PLACES = 2;
    private static final String NOTIFY = "buero@example.org";
    private static final String VISITOR = "besuch@example.org";
    private static final String VISITOR_NAME = "Erika Muster";
    private static final String KEEP_DAYS_KEY = "keepDays";
    private static final String NOTIFY_KEY = "notifyEmail";
    private static final String ADMINS_ONLY_KEY = "adminsOnly";
    private static final String PRIVACY_KEY = "privacyPage";
    /** The deleting at the start is not waited for: given this long, looked at this often. */
    private static final Duration DELETED_WITHIN = Duration.ofSeconds(10);
    private static final Duration POLL = Duration.ofMillis(100);

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    @Inject
    RegistrationSettings registrationSettings;

    @Inject
    RegistrationRetention registrationRetention;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @AfterEach
    void defaults() throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.registrationSettings.save(RegistrationSettings.DEFAULTS));
    }

    @Test
    void checkedShownOnTheFormAndMailedToTheWebsite() throws IOException {
        given().when().get(SETTINGS).then().statusCode(200).body(KEEP_DAYS_KEY, is(RegistrationSettings.DEFAULT_KEEP_DAYS)).body(NOTIFY_KEY, nullValue())
                .body(ADMINS_ONLY_KEY, is(false)).body(PRIVACY_KEY, nullValue());
        this.save(this.settings(NO_DAYS, null, null)).statusCode(400);
        this.save(this.settings(OVER_A_YEAR, null, null)).statusCode(400);
        this.save(this.settings(KEEP_DAYS, "keine-adresse", null)).statusCode(400);
        this.save(this.settings(KEEP_DAYS, null, UUID.randomUUID().toString())).statusCode(400);

        final String slug = "datenschutz-" + UUID.randomUUID();
        final String page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug,
                        "title", "Datenschutz")), "content", Map.of("blocks", List.of())))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + page + "/publish").then().statusCode(200);
        final String event = this.event(this.siteClock.today().plusDays(AHEAD));
        try {
            // a blank address is no mail; saved with an address the form names the days and links the privacy page
            this.save(this.settings(KEEP_DAYS, " ", page)).statusCode(200).body(NOTIFY_KEY, nullValue());
            this.save(this.settings(KEEP_DAYS, NOTIFY, page)).statusCode(200).body(NOTIFY_KEY, is(NOTIFY)).body(PRIVACY_KEY, is(page));
            assertThat(this.registrationPage(event)).contains(KEEP_DAYS + " Tage nach dem Termin", "href=\"/" + slug + "/\"");

            // confirmed: the website gets a mail with the date and how many — not who
            given().redirects().follow(false).header("Origin", ORIGIN).formParams(Map.of("view", "de", "name", VISITOR_NAME, "email", VISITOR,
                    "persons", "1", "consent", "on")).when().post("/api/registration/" + event).then().statusCode(303);
            assertThat(this.mailbox.getMailsSentTo(NOTIFY)).isEmpty();
            final String text = this.mailbox.getMailsSentTo(VISITOR).getLast().getText();
            final String token = text.substring(text.indexOf(RegistrationMail.CONFIRM_PATH) + RegistrationMail.CONFIRM_PATH.length()).lines().findFirst()
                    .orElseThrow().strip();
            given().redirects().follow(false).formParam("token", token).when().post("/api/registration/confirm").then().statusCode(303)
                    .header(LOCATION, endsWith("/registration/confirmed/"));
            final List<Mail> notices = this.mailbox.getMailsSentTo(NOTIFY);
            assertThat(notices).hasSize(1);
            assertThat(notices.getFirst().getSubject()).contains("Kurs");
            assertThat(notices.getFirst().getText()).contains("/admin/registrations").doesNotContain(VISITOR_NAME, VISITOR);
        } finally {
            given().when().delete(EVENTS + event).then().statusCode(204);
            given().when().delete(PAGES + page).then().statusCode(204);
        }
        // back to the defaults: nothing stored, the form says the default
        this.save(RegistrationSettings.DEFAULTS).statusCode(200);
        given().when().get(SETTINGS).then().statusCode(200).body(KEEP_DAYS_KEY, is(RegistrationSettings.DEFAULT_KEEP_DAYS));
    }

    @Test
    @TestSecurity(user = "editor-registrations", roles = Role.EDITOR_NAME)
    void keptToAdmins() throws Throwable {
        // the editor reads the settings (the dialog warns without a privacy page), but changes nothing
        given().when().get(SETTINGS).then().statusCode(200);
        this.save(RegistrationSettings.DEFAULTS).statusCode(403);
        VertxContextSupport.subscribeAndAwait(() -> this.registrationSettings.save(new RegistrationSettingsDto(RegistrationSettings.DEFAULT_KEEP_DAYS, null,
                true, null)));
        given().when().get(ADMIN).then().statusCode(403).body("code", is(RegistrationAdminService.ADMINS_ONLY));
        given().when().get(ADMIN + UUID.randomUUID()).then().statusCode(403);
        given().when().delete(ADMIN + UUID.randomUUID() + "/" + UUID.randomUUID()).then().statusCode(403);
    }

    @Test
    void deletedAWhileAfterTheDate() throws Throwable {
        final LocalDate today = this.siteClock.today();
        // ended just within the time to keep, and just beyond it
        final String kept = this.event(today.minusDays(RegistrationSettings.DEFAULT_KEEP_DAYS));
        final String gone = this.event(today.minusDays(RegistrationSettings.DEFAULT_KEEP_DAYS + 1));
        try {
            this.registered(kept);
            this.registered(gone);
            final int deleted = VertxContextSupport.subscribeAndAwait(() -> this.registrationRetention.deleteAfter(RegistrationSettings.DEFAULTS));
            assertThat(deleted).isEqualTo(1);
            assertThat(this.count(kept)).isEqualTo(1);
            assertThat(this.count(gone)).isZero();
            VertxContextSupport.subscribeAndAwait(() -> this.registrationRetention.deleteOld());
        } finally {
            given().when().delete(EVENTS + kept).then().statusCode(204);
            given().when().delete(EVENTS + gone).then().statusCode(204);
        }
    }

    /**
     * At the start the time zone is told on the main thread, without a Vert.x context (SiteClock.use from SiteStartup): planning must not throw —
     * that stopped the website being built at the start under Quarkus 4 — and the registrations of past dates are deleted all the same.
     */
    @Test
    void atTheStartOnTheMainThreadThePastOnesAreDeletedAndNothingIsThrown() throws Throwable {
        final String gone = this.event(this.siteClock.today().minusDays(RegistrationSettings.DEFAULT_KEEP_DAYS + 1));
        try {
            this.registered(gone);
            this.registrationRetention.plan(new SiteClock.ZoneChanged(this.siteClock.zone(), true));
            final long until = System.nanoTime() + DELETED_WITHIN.toNanos();
            while (this.count(gone) > 0 && System.nanoTime() < until) {
                Thread.sleep(POLL.toMillis());
            }
            assertThat(this.count(gone)).isZero();
        } finally {
            given().when().delete(EVENTS + gone).then().statusCode(204);
        }
    }

    private ValidatableResponse save(final Object body) {
        return given().contentType(ContentType.JSON).body(body).when().put(SETTINGS).then();
    }

    private Map<String, Object> settings(final int keepDays, final String email, final String page) {
        final Map<String, Object> settings = new HashMap<>(Map.of(KEEP_DAYS_KEY, keepDays, ADMINS_ONLY_KEY, false));
        settings.put(NOTIFY_KEY, email);
        settings.put(PRIVACY_KEY, page);
        return settings;
    }

    /** A date on one day, online with registration. */
    private String event(final LocalDate day) {
        final Map<String, Object> registration = Map.of("places", PLACES, "personsMax", PLACES, "daysSelectable", false);
        return given().contentType(ContentType.JSON).body(Map.of("startDate", day.toString(), "registration", registration, "titles", Map.of("de", "Kurs"),
                        "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201).extract().path("id");
    }

    /** A confirmed registration written straight in — the website takes none for a date that is over. */
    private void registered(final String event) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.createNativeQuery("""
                        INSERT INTO event_registration (id, event_id, name, email, persons, language, status, token_hash, date_created)
                        VALUES (gen_random_uuid(), CAST(?1 AS uuid), 'Erika', 'erika@example.org', 1, 'de', 'CONFIRMED', md5(random()::text), now())""")
                .setParameter(1, event).executeUpdate())));
    }

    private long count(final String event) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession().flatMap(session -> session
                .createNativeQuery("SELECT count(*) FROM event_registration WHERE event_id = CAST(?1 AS uuid)", Long.class).setParameter(1, event)
                .getSingleResult())));
    }

    private String registrationPage(final String event) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/registration/" + event + "/index.html"));
    }
}
