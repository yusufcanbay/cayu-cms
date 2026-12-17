package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteStartup;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The events block: dates in order of time, written out in the page language (e.g. „Montag, 21. Dezember 2026“); past ones leave the website (made anew
 * every night), the editor still shows them, marked.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class EventsTest {

    private static final String PAGES = "/api/admin/pages";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** The block shows this many dates, the rest behind "show all" (blocks/events.html). */
    private static final int SHOWN = 6;
    /** Two more than shown: two go behind the button. */
    private static final int MANY = SHOWN + 2;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteStartup siteStartup;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void upcomingDatesInOrderPastOnesOnlyInTheEditor() throws Throwable {
        final LocalDate today = LocalDate.now(ZONE);
        final LocalDate holidays = today.plusDays(10);
        final LocalDate trip = today.plusDays(40);
        final List<Map<String, Object>> events = List.of(
                Map.of("title", Map.of("de", "Sommerfest"), "date", today.plusDays(30).toString(),
                        "from", "15:00", "to", "18:00", "place", Map.of("de", "Schulhof")),
                Map.of("title", Map.of("de", "Elternabend"), "date", today.minusDays(1).toString(), "from", "19:00"),
                Map.of("title", Map.of("de", "Ferien"), "date", holidays.toString(), "until", holidays.plusDays(13).toString(),
                        "note", Map.of("de", "Kein Unterricht")),
                Map.of("title", Map.of("de", "Projekttag"), "date", today.minusDays(2).toString(), "until", today.toString()),
                Map.of("title", Map.of("de", "Klassenfahrt"), "date", trip.toString(), "until", trip.plusDays(2).toString(),
                        "from", "18:00", "to", "14:00", "place", Map.of("de", "Jugendherberge")));
        final String slug = "termine-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Termine")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1",
                                "data", Map.of("heading", Map.of("de", "Termine"), "events", events))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);

        final String german = this.read(slug);
        final String written = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.GERMAN).format(today.plusDays(30));
        final DateTimeFormatter shortened = DateTimeFormatter.ofPattern("EEE, d. MMMM y", Locale.GERMAN);
        // in order of time; the one that ends today is still there, the one of yesterday is gone
        assertThat(german).containsSubsequence("Projekttag", "Ferien", "Sommerfest", "Klassenfahrt")
                .contains("<time datetime=\"" + holidays + "\">" + shortened.format(holidays) + "</time> – <time datetime=\""
                        + holidays.plusDays(13) + "\">" + shortened.format(holidays.plusDays(13)) + "</time>")
                .contains("<time datetime=\"" + today.plusDays(30) + "\">" + written + "</time>")
                .contains("<time datetime=\"" + today.plusDays(30) + "T15:00\">15:00</time>–<time datetime=\"" + today.plusDays(30)
                        + "T18:00\">18:00</time> · Schulhof", "Kein Unterricht")
                .doesNotContain("Elternabend", "cayu-events__past");
        // several days: each time at its own day, so nobody reads "18:00–14:00" as the hours of every day
        assertThat(german).contains("<time datetime=\"" + trip + "T18:00\">" + shortened.format(trip) + ", 18:00</time> – <time datetime=\""
                        + trip.plusDays(2) + "T14:00\">" + shortened.format(trip.plusDays(2)) + ", 14:00</time>")
                .contains("<p class=\"cayu-events__meta\">Jugendherberge</p>")
                .doesNotContain("18:00</time>–<time");

        // the editor shows the past one too, marked — at its place in the stored list
        final String preview = given().when().get(PAGES + "/" + id + "/preview?view=de").then().statusCode(200).extract().asString();
        assertThat(preview).containsSubsequence("Projekttag", "Elternabend", "Vorbei – nicht mehr auf der Website", "Ferien")
                .contains("data-cayu-item=\"events[1]\"", "data-cayu-item-add=\"events\"");

        // all past: the website says so; the run for the new day makes it anew
        final Map<String, Object> past = Map.of("title", Map.of("de", "Elternabend"), "date", today.minusDays(1).toString());
        final int version = given().when().get(PAGES + "/" + id).then().extract().path("version");
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", slug, "title", "Termine")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events", List.of(past))))),
                        "version", version))
                .when().put(PAGES + "/" + id).then().statusCode(200);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        Files.writeString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"), "alt");
        VertxContextSupport.subscribeAndAwait(() -> this.siteStartup.builtForDay(today));
        assertThat(this.read(slug)).contains("Zurzeit sind keine Termine geplant.").doesNotContain("Elternabend");

        given().when().delete(PAGES + "/" + id).then().statusCode(204);
    }

    @Test
    void manyDatesTheRestBehindShowAll() throws IOException {
        final LocalDate today = LocalDate.now(ZONE);
        final List<Map<String, Object>> events = new ArrayList<>();
        for (int number = 1; number <= MANY; number++) {
            events.add(Map.of("title", Map.of("de", "Kurs " + number), "date", today.plusDays(number).toString()));
        }
        final String slug = "viele-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Viele")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events", events))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        try {
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
            // what visitors see (the head names every date for search engines, schema.org)
            final String page = this.read(slug);
            final String html = page.substring(page.indexOf("<body"));
            final int more = html.indexOf("<details class=\"cayu-gallery-more cayu-events-more\">");
            assertThat(more).as("show all").isPositive();
            assertThat(html.substring(0, more)).contains("Kurs " + SHOWN).doesNotContain("Kurs " + (SHOWN + 1));
            assertThat(html.substring(more)).contains("Alle " + MANY + " Termine zeigen", "Kurs " + (SHOWN + 1), "Kurs " + MANY);
        } finally {
            given().when().delete(PAGES + "/" + id).then().statusCode(204);
        }
    }

    @Test
    void aFailedBuildForTheNewDayLeavesTheWebsiteOnline() throws Throwable {
        final Path site = this.siteConfig.dir().toAbsolutePath();
        final Path current = site.resolve("current");
        final Path online = current.toRealPath();
        // the folder of the website not writable: the build for the new day fails
        Files.setPosixFilePermissions(site, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            VertxContextSupport.subscribeAndAwait(() -> this.siteStartup.builtForDay(LocalDate.now(ZONE).plusDays(1)));
        } finally {
            Files.setPosixFilePermissions(site, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        // no error out of it, the website of the day before still there
        assertThat(current.toRealPath()).isEqualTo(online);
    }

    @Test
    void dateMustBeADay() {
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "termin-falsch", "title", "Falsch")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events",
                                List.of(Map.of("title", Map.of("de", "Fest"), "date", "2026-13-01"))))))))
                .when().post(PAGES).then().statusCode(400);
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"),
                StandardCharsets.UTF_8);
    }
}
