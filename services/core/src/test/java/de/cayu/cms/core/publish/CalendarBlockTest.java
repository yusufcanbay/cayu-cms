package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The events block showing the calendar (ticket #32): the dates online of the chosen categories, a repeated one once per day, as many as the block
 * shows; in the editor the drafts too, marked to open in the dialog of dates. A block without the choice keeps its own list.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CalendarBlockTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String EVENTS = "/api/admin/events";
    private static final String CATEGORIES = "/api/admin/event-categories";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Days ahead of the first date — never past while the test runs. */
    private static final int AHEAD = 10;
    /** The weekly training comes three times: its last time two weeks after the first. */
    private static final int TRAINING_WEEKS = 2;
    /** The block shows this many dates — fewer than the calendar has. */
    private static final int SHOWN = 3;
    /** A date some months back: still on the page of past dates (a year), older than the one of last week. */
    private static final int MONTHS_AGO = 5;
    /** The class and words that mark a date not released yet in the editor. */
    private static final String DRAFT_MARK = "cayu-events__item--draft";
    private static final String DRAFT_LABEL = "Entwurf – noch nicht auf der Website";
    /** Pieces of the preview split at a mark that stands there once: one before it, one after. */
    private static final int SPLIT_AT_ONE = 2;

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void theBlockShowsTheDatesOfItsCategories() throws IOException {
        final LocalDate first = LocalDate.now(ZONE).plusDays(AHEAD);
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String sport = this.category("Sport " + suffix);
        final String parents = this.category("Eltern " + suffix);
        final String training = this.event(sport, first, "Training " + suffix, "PUBLISHED",
                Map.of("repeat", Map.of("every", "WEEKLY", "until", first.plusWeeks(TRAINING_WEEKS).toString())));
        final String fest = this.event(sport, first.plusDays(1), "Sportfest " + suffix, "PUBLISHED", Map.of("startTime", "15:00"));
        final String draft = this.event(sport, first.plusDays(2), "Entwurf " + suffix, "DRAFT", Map.of());
        final String evening = this.event(parents, first, "Elternabend " + suffix, "PUBLISHED", Map.of());
        final String slug = "kalender-" + suffix;
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Kalender")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1",
                                "data", Map.of("source", "calendar", "categories", List.of(sport)))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        try {
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
            // the training three times, the fest between; the draft and the other category not
            assertThat(this.read(slug)).containsSubsequence("Training " + suffix, "Sportfest " + suffix, "Training " + suffix, "Training " + suffix)
                    .contains("<time datetime=\"" + first.plusWeeks(TRAINING_WEEKS) + "\">")
                    .doesNotContain("Entwurf " + suffix, "Elternabend " + suffix, "data-cayu-event", DRAFT_MARK, DRAFT_LABEL);

            // the editor shows the draft too, each date marked by its id, and the place to add one
            final String preview = given().when().get(PAGES + "/" + id + "/preview?view=de").then().statusCode(200).extract().asString();
            // (the footer marks its own lists: ticket #45)
            final String page = preview.substring(0, preview.indexOf("<footer"));
            assertThat(page).contains("Entwurf " + suffix, "data-cayu-event=\"" + fest + "\"", "data-cayu-event-add").doesNotContain("data-cayu-item=");
            // only the draft is marked, by frame and words: the dates online are not
            assertThat(preview.split(DRAFT_MARK, -1)).hasSize(SPLIT_AT_ONE);
            assertThat(preview.split(DRAFT_LABEL, -1)).hasSize(SPLIT_AT_ONE);
            assertThat(preview).containsSubsequence(DRAFT_MARK, "Entwurf " + suffix, DRAFT_LABEL);

            // as many as the block shows: the first three in order of time
            final int version = given().when().get(PAGES + "/" + id).then().extract().path("version");
            given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", slug, "title", "Kalender")),
                            "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1",
                                    "data", Map.of("source", "calendar", "categories", List.of(sport), "count", SHOWN)))), "version", version))
                    .when().put(PAGES + "/" + id).then().statusCode(200);
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
            final String limited = this.read(slug);
            assertThat(limited.split("cayu-events__item\"", -1)).hasSize(SHOWN + 1);

            // a changed date shows at once: the website is made anew
            given().when().delete(EVENTS + "/" + fest).then().statusCode(204);
            assertThat(this.read(slug)).doesNotContain("Sportfest " + suffix);
        } finally {
            given().when().delete(PAGES + "/" + id).then().statusCode(204);
            // the fest may be gone already (deleted above)
            for (final String event : List.of(training, fest, draft, evening)) {
                given().when().delete(EVENTS + "/" + event);
            }
            given().when().delete(CATEGORIES + "/" + sport).then().statusCode(204);
            given().when().delete(CATEGORIES + "/" + parents).then().statusCode(204);
        }
    }

    @Test
    void pastDatesOfThePastYearOnAPageOfTheirOwn() throws IOException {
        final LocalDate today = LocalDate.now(ZONE);
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String sport = this.category("Sport " + suffix);
        final String parents = this.category("Eltern " + suffix);
        final String coming = this.event(sport, today.plusDays(AHEAD), "Kommend " + suffix, "PUBLISHED", Map.of());
        final String lately = this.event(sport, today.minusDays(AHEAD), "Neulich " + suffix, "PUBLISHED", Map.of());
        final String earlier = this.event(sport, today.minusMonths(MONTHS_AGO), "Früher " + suffix, "PUBLISHED", Map.of());
        final String tooOld = this.event(sport, today.minusYears(1).minusDays(1), "Zu alt " + suffix, "PUBLISHED", Map.of());
        final String other = this.event(parents, today.minusDays(AHEAD), "Elternabend " + suffix, "PUBLISHED", Map.of());
        final String slug = "archiv-" + suffix;
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Sport")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("source", "calendar",
                                "categories", List.of(sport), "archive", true, "heading", Map.of("de", "Sporttermine")))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        try {
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
            final String archive = "/archive/" + id + "/";
            assertThat(this.read(slug)).contains("href=\"" + archive + "\"", "Vergangene Termine", "Kommend " + suffix).doesNotContain("Neulich " + suffix);

            // the past year of the block's categories, the newest first; the title names the block; no way to sign up; back to the coming ones
            final String past = this.read(archive.substring(1, archive.length() - 1));
            assertThat(past).containsSubsequence("Vergangene Termine: Sporttermine", "Neulich " + suffix, "Früher " + suffix, "href=\"/" + slug + "/\"")
                    .contains("Kommende Termine")
                    .doesNotContain("Kommend " + suffix + "<", "Zu alt " + suffix, "Elternabend " + suffix, "cayu-events__past", "cayu-events__register");
        } finally {
            given().when().delete(PAGES + "/" + id).then().statusCode(204);
            for (final String event : List.of(coming, lately, earlier, tooOld, other)) {
                given().when().delete(EVENTS + "/" + event);
            }
            given().when().delete(CATEGORIES + "/" + sport).then().statusCode(204);
            given().when().delete(CATEGORIES + "/" + parents).then().statusCode(204);
        }
    }

    private String category(final String name) {
        return given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", name))).when().post(CATEGORIES).then().statusCode(201).extract().path("id");
    }

    private String event(final String category, final LocalDate day, final String title, final String status, final Map<String, Object> more) {
        final Map<String, Object> event = new HashMap<>(more);
        event.put("startDate", day.toString());
        event.put("titles", Map.of("de", title));
        event.put("categories", List.of(category));
        event.put("status", status);
        return given().contentType(ContentType.JSON).body(event).when().post(EVENTS).then().statusCode(201).extract().path("id");
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"), StandardCharsets.UTF_8);
    }
}
