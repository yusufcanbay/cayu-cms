package de.cayu.cms.core.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.event.control.RegistrationMail;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;

/**
 * Registration for dates when something is sent more than once or goes wrong halfway: made-up dates, the button to confirm clicked again or twice at
 * once, more persons allowed than there are places, a mail that does not go out.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class RegistrationRepeatTest {

    private static final String ORIGIN = "http://localhost:8080";
    private static final String EVENTS = "/api/admin/events/";
    private static final String REGISTRATION = "/api/registration/";
    private static final String CONFIRM = "confirm";
    private static final String CANCEL = "cancel";
    private static final String LOCATION = "Location";
    private static final String SENT = "/registration/sent/";
    private static final String CONFIRMED = "/registration/confirmed/";
    private static final String FAILED = "/registration/failed/";
    /** Days ahead of the date — never past while the test runs. */
    private static final int AHEAD = 10;
    private static final int PLACES = 2;
    /** More persons per registration than the date has places: a typing error in the admin. */
    private static final int PERSONS_BEYOND_PLACES = 5;
    /** As many registrations as the whole website takes in an hour (RateLimiter.PER_SITE). */
    private static final int WHOLE_SITE = 100;
    /** Long enough for both clicks to arrive at the locked date before it is released. */
    private static final Duration BOTH_ARRIVED = Duration.ofSeconds(2);
    private static final String FIRST = "erste@example.org";
    private static final String SECOND = "zweite@example.org";

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @Test
    void madeUpDatesDoNotUseUpTheLimitOfTheWebsite() {
        final String event = this.event(PLACES, 1, false);
        try {
            for (int sent = 0; sent < WHOLE_SITE; sent++) {
                this.signUp(UUID.randomUUID().toString(), FIRST, 1).header(LOCATION, endsWith("/registration/closed/"));
            }
            this.signUp(event, FIRST, 1).header(LOCATION, endsWith(SENT));
        } finally {
            this.delete(event);
        }
    }

    @Test
    void onlyAPlaceTakenOrFreedMakesTheWebsiteAnew() throws IOException {
        final String event = this.event(PLACES, 1, false);
        try {
            final String token = this.signedUp(event, FIRST, 1);
            final Path before = this.website();
            this.post(CONFIRM, token).header(LOCATION, endsWith(CONFIRMED));
            final Path taken = this.website();
            assertThat(taken).as("a place taken: the free places on the website change").isNotEqualTo(before);

            this.post(CONFIRM, token).header(LOCATION, endsWith(CONFIRMED));
            assertThat(this.website()).as("confirmed already: nothing changed").isEqualTo(taken);

            // never confirmed, so it had no place: signing it off frees none
            this.post(CANCEL, this.signedUp(event, SECOND, 1)).header(LOCATION, endsWith("/registration/cancelled/"));
            assertThat(this.website()).as("no place freed").isEqualTo(taken);

            this.post(CANCEL, token).header(LOCATION, endsWith("/registration/cancelled/"));
            assertThat(this.website()).as("a place freed").isNotEqualTo(taken);
        } finally {
            this.delete(event);
        }
    }

    @Test
    void neverMorePersonsThanPlaces() throws IOException {
        // with a waiting list: somebody who can never fit would wait for ever
        final String event = this.event(PLACES, PERSONS_BEYOND_PLACES, true);
        try {
            final String page = Files.readString(this.website().resolve("registration/" + event + "/index.html"));
            assertThat(page).contains("max=\"" + PLACES + "\"");
            this.signUp(event, FIRST, PLACES + 1).header(LOCATION, endsWith(FAILED));
            this.post(CONFIRM, this.signedUp(event, FIRST, PLACES)).header(LOCATION, endsWith(CONFIRMED));
        } finally {
            this.delete(event);
        }
    }

    @Test
    void confirmedTwiceAtOnceIsMailedOnce() throws Exception {
        final String event = this.event(PLACES, 1, false);
        try {
            final String token = this.signedUp(event, FIRST, 1);
            this.mailbox.clear();
            this.twiceAtOnce(event, () -> this.post(CONFIRM, token).header(LOCATION, endsWith(CONFIRMED)));
            assertThat(this.mailbox.getMailsSentTo(FIRST)).hasSize(1);
        } finally {
            this.delete(event);
        }
    }

    @Test
    void movedUpWithoutAMailTheLinkOfTheWaitingListStillSignsOff() {
        final String event = this.event(1, 1, true);
        try {
            final String first = this.signedUp(event, FIRST, 1);
            this.post(CONFIRM, first).header(LOCATION, endsWith(CONFIRMED));
            final String waiting = this.signedUp(event, SECOND, 1);
            this.post(CONFIRM, waiting).header(LOCATION, endsWith("/registration/waiting/"));

            QuarkusMock.installMockForType(new BrokenMailServer(), MailSender.class);
            this.post(CANCEL, first).header(LOCATION, endsWith("/registration/cancelled/"));
            final String status = given().when().get("/api/admin/registrations/" + event).then().statusCode(200).extract().path("registrations[0].status");
            assertThat(status).as("the place is theirs all the same").isEqualTo("CONFIRMED");
            // the mail with the new link never came: the only link the person has must still work
            this.post(CANCEL, waiting).header(LOCATION, endsWith("/registration/cancelled/"));
        } finally {
            this.delete(event);
        }
    }

    /** A mail server that takes nothing. */
    static class BrokenMailServer extends MailSender {

        @Override
        public Uni<Void> send(final Mail mail) {
            return Uni.createFrom().failure(new IllegalStateException("connection closed"));
        }
    }

    /** Two clicks that both arrive while the places of the date are locked, as if a third one were just being counted. */
    private void twiceAtOnce(final String event, final Runnable click) throws SQLException, InterruptedException {
        final List<CompletableFuture<Void>> clicks;
        try (Connection connection = this.dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement lock = connection.prepareStatement("SELECT event_id FROM event_registration_setup WHERE event_id = CAST(? AS uuid) FOR UPDATE")) {
                lock.setString(1, event);
                lock.executeQuery();
                clicks = List.of(CompletableFuture.runAsync(click), CompletableFuture.runAsync(click));
                Thread.sleep(BOTH_ARRIVED.toMillis());
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
        clicks.forEach(CompletableFuture::join);
    }

    /** The website online now: every new one has its own directory. */
    private Path website() throws IOException {
        return this.siteConfig.dir().toAbsolutePath().resolve("current").toRealPath();
    }

    /** A date on one day, online with registration. */
    private String event(final int places, final int personsMax, final boolean waitlist) {
        final LocalDate day = this.siteClock.today().plusDays(AHEAD);
        final Map<String, Object> registration = Map.of("places", places, "personsMax", personsMax, "daysSelectable", false, "waitlist", waitlist);
        return given().contentType(ContentType.JSON).body(Map.of("startDate", day.toString(), "registration", registration, "titles", Map.of("de", "Infoabend"),
                        "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201).extract().path("id");
    }

    private void delete(final String event) {
        given().when().delete(EVENTS + event).then().statusCode(204);
    }

    /** Signed up: the secret of the link in the mail. */
    private String signedUp(final String event, final String email, final int persons) {
        this.signUp(event, email, persons).header(LOCATION, endsWith(SENT));
        final String text = this.mailbox.getMailsSentTo(email).getLast().getText();
        final int start = text.indexOf(RegistrationMail.CONFIRM_PATH) + RegistrationMail.CONFIRM_PATH.length();
        return text.substring(start).lines().findFirst().orElseThrow().strip();
    }

    private ValidatableResponse signUp(final String event, final String email, final int persons) {
        return given().redirects().follow(false).header("Origin", ORIGIN)
                .formParams(Map.of("view", "de", "name", "Familie Muster", "email", email, "persons", String.valueOf(persons), "consent", "on"))
                .when().post(REGISTRATION + event).then().statusCode(303);
    }

    private ValidatableResponse post(final String action, final String token) {
        return given().redirects().follow(false).formParam("token", token).when().post(REGISTRATION + action).then().statusCode(303);
    }
}
