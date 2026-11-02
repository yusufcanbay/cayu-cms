package de.cayu.cms.core.publish;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteStartup;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The events block: dates in order of time, written out in the page language (e.g. „Montag, 21. Dezember 2026“); past ones leave the website (made anew
 * every night), the editor still shows them, marked.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class EventsTest {

    private static final String PAGES = "/api/admin/pages";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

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
        final List<Map<String, Object>> events = List.of(
                Map.of("title", Map.of("de", "Sommerfest"), "date", today.plusDays(30).toString(),
                        "from", "15:00", "to", "18:00", "place", Map.of("de", "Schulhof")),
                Map.of("title", Map.of("de", "Elternabend"), "date", today.minusDays(1).toString(), "from", "19:00"),
                Map.of("title", Map.of("de", "Ferien"), "date", holidays.toString(), "until", holidays.plusDays(13).toString(),
                        "note", Map.of("de", "Kein Unterricht")),
                Map.of("title", Map.of("de", "Projekttag"), "date", today.minusDays(2).toString(), "until", today.toString()));
        final String slug = "termine-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Termine")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1",
                                "data", Map.of("heading", Map.of("de", "Termine"), "events", events))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);

        final String german = this.read(slug);
        final String written = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.GERMAN).format(holidays);
        // in order of time; the one that ends today is still there, the one of yesterday is gone
        assertThat(german).containsSubsequence("Projekttag", "Ferien", "Sommerfest")
                .contains("<time datetime=\"" + holidays + "\">" + written + "</time> – <time datetime=\"" + holidays.plusDays(13) + "\">")
                .contains("<time>15:00</time>–<time>18:00</time> · Schulhof", "Kein Unterricht")
                .doesNotContain("Elternabend", "cayu-events__past");

        // the editor shows the past one too, marked — at its place in the stored list
        final String preview = given().when().get(PAGES + "/" + id + "/preview?view=de").then().statusCode(200).extract().asString();
        assertThat(preview).containsSubsequence("Projekttag", "Elternabend", "Vorbei – nicht mehr auf der Website", "Ferien")
                .contains("data-cayu-item=\"events[1]\"", "data-cayu-item-add=\"events\"");

        // all past: the website says so; the nightly run makes it anew
        final Map<String, Object> past = Map.of("title", Map.of("de", "Elternabend"), "date", today.minusDays(1).toString());
        final int version = given().when().get(PAGES + "/" + id).then().extract().path("version");
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", slug, "title", "Termine")),
                        "content", Map.of("blocks", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events", List.of(past))))),
                        "version", version))
                .when().put(PAGES + "/" + id).then().statusCode(200);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        Files.writeString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"), "alt");
        VertxContextSupport.subscribeAndAwait(this.siteStartup::nightly);
        assertThat(this.read(slug)).contains("Zurzeit sind keine Termine geplant.").doesNotContain("Elternabend");

        given().when().delete(PAGES + "/" + id).then().statusCode(204);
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
