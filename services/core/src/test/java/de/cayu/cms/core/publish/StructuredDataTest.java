package de.cayu.cms.core.publish;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.address.TestAddresses;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What search engines read without guessing (schema.org as JSON-LD, ticket #9): the website on its home page — a place with opening hours — and
 * each post; other pages none.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class StructuredDataTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String HOME_PAGE = "homePage";
    private static final String SCRIPT_START = "<script type=\"application/ld+json\">";
    private static final String SCRIPT_END = "</script>";
    private static final String TYPE = "@type";
    /** Monday 8–12 and 14–18 (two times of one day), Saturday 9–12: three opening times. */
    private static final int OPENING_TIMES = 3;
    /** Days from today to the dates of the test: one ahead, a stay over several days, and one already over (not on the page). */
    private static final int SOON = 10;
    private static final int TRIP = 20;
    private static final int TRIP_DAYS = 2;
    private static final int OVER = -5;

    @Inject
    SiteConfig siteConfig;

    @Inject
    ObjectMapper objectMapper;

    @Test
    void theHomePageNamesThePlaceWithAddressPhoneMailAndOpeningHours() throws IOException {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final TestAddresses addresses = TestAddresses.main(Map.of("name", "Praxis Muster", "street", "Lindenstraße 12", "postalCode", "10115",
                "city", "Berlin", "phone", "030 123 456 0", "email", "praxis@example.org"));
        final List<Map<String, Object>> days = List.of(
                Map.of("day", "mon", "from", "08:00", "to", "12:00", "from2", "14:00", "to2", "18:00"),
                Map.of("day", "sat", "from", "09:00", "to", "12:00"));
        final String id = this.create("PAGE", "start-" + suffix, "Willkommen",
                List.of(Map.of("type", "opening-hours", "id", "h1", "data", Map.of("days", days))));
        try {
            TestSettings.put(HOME_PAGE, "{\"pageId\": \"" + id + "\"}");
            this.publish(id);

            final JsonNode site = this.jsonLd("index.html");
            assertThat(site.path(TYPE).asString()).isEqualTo("LocalBusiness");
            assertThat(site.path("url").asString()).isEqualTo(this.siteConfig.baseUrl() + "/");
            final JsonNode address = site.path("address");
            assertThat(address.path("streetAddress").asString()).isEqualTo("Lindenstraße 12");
            assertThat(address.path("postalCode").asString()).isEqualTo("10115");
            assertThat(address.path("addressLocality").asString()).isEqualTo("Berlin");
            assertThat(address.path("addressCountry").asString()).isEqualTo("DE");
            // with the country code, as a phone abroad dials it
            assertThat(site.path("telephone").asString()).isEqualTo("+49301234560");
            assertThat(site.path("email").asString()).isEqualTo("praxis@example.org");
            final JsonNode hours = site.path("openingHoursSpecification");
            assertThat(hours.size()).isEqualTo(OPENING_TIMES);
            assertThat(hours.get(0).path("dayOfWeek").asString()).isEqualTo("https://schema.org/Monday");
            assertThat(hours.get(1).path("opens").asString()).isEqualTo("14:00");
            assertThat(hours.get(1).path("closes").asString()).isEqualTo("18:00");
            assertThat(hours.get(2).path("dayOfWeek").asString()).isEqualTo("https://schema.org/Saturday");
        } finally {
            TestSettings.put(HOME_PAGE, "{}");
            addresses.restore();
        }
    }

    @Test
    void onlyTheHomePageNamesTheWebsiteOtherPagesSayNothing() throws IOException {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String home = this.create("PAGE", "start-" + suffix, "Willkommen", List.of());
        final String other = this.create("PAGE", "seite-" + suffix, "Über uns", List.of());
        try {
            TestSettings.put(HOME_PAGE, "{\"pageId\": \"" + home + "\"}");
            this.publish(home);
            this.publish(other);

            // LocalBusiness or Organization: the hours of the website come from any page (as in the footer), and other tests publish some
            assertThat(this.jsonLd("index.html").path("name").asString()).isNotEmpty();
            assertThat(this.read("seite-" + suffix + "/index.html")).doesNotContain(SCRIPT_START);
        } finally {
            TestSettings.put(HOME_PAGE, "{}");
        }
    }

    @Test
    void aPostIsABlogPostingAndItsTextCannotEndTheScript() throws IOException {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        // a title that would close the script if it stood there as it is
        final String title = "Neu </script> da";
        final String id = this.create("POST", "post-" + suffix, title, List.of());
        this.publish(id);

        final String html = this.read("blog/post-" + suffix + "/index.html");
        final String script = html.substring(html.indexOf(SCRIPT_START) + SCRIPT_START.length(), html.indexOf(SCRIPT_END, html.indexOf(SCRIPT_START)));
        assertThat(script).doesNotContain("</");
        final JsonNode post = this.objectMapper.readTree(script);
        assertThat(post.path(TYPE).asString()).isEqualTo("BlogPosting");
        assertThat(post.path("headline").asString()).isEqualTo(title);
        assertThat(post.path("inLanguage").asString()).isEqualTo("de");
        assertThat(post.path("datePublished").asString()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(post.path("publisher").path(TYPE).asString()).isEqualTo("Organization");
    }

    @Test
    void theDatesAPageShowsAreEventsWithTimesAndPlaceThePastOnesNot() throws IOException {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final LocalDate today = LocalDate.now();
        final LocalDate soon = today.plusDays(SOON);
        final LocalDate trip = today.plusDays(TRIP);
        final List<Map<String, Object>> dates = List.of(
                Map.of("date", soon.toString(), "from", "15:00", "to", "18:00", "title", Map.of("de", "Sommerfest"), "place", Map.of("de", "Schulhof")),
                Map.of("date", trip.toString(), "until", trip.plusDays(TRIP_DAYS).toString(), "title", Map.of("de", "Klassenfahrt")),
                Map.of("date", today.plusDays(OVER).toString(), "title", Map.of("de", "Vorbei")));
        final String id = this.create("PAGE", "termine-" + suffix, "Termine", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events", dates))));
        this.publish(id);

        final JsonNode data = this.jsonLd("termine-" + suffix + "/index.html");
        // two dates: one graph, the vocabulary named once at the top
        assertThat(data.path("@context").asString()).isEqualTo("https://schema.org");
        final JsonNode events = data.path("@graph");
        assertThat(events.size()).isEqualTo(2);
        final JsonNode fest = events.get(0);
        assertThat(fest.path(TYPE).asString()).isEqualTo("Event");
        assertThat(fest.path("name").asString()).isEqualTo("Sommerfest");
        assertThat(fest.path("startDate").asString()).isEqualTo(soon + "T15:00");
        assertThat(fest.path("endDate").asString()).isEqualTo(soon + "T18:00");
        assertThat(fest.path("location").path("name").asString()).isEqualTo("Schulhof");
        assertThat(fest.has("@context")).isFalse();
        final JsonNode stay = events.get(1);
        assertThat(stay.path("startDate").asString()).isEqualTo(trip.toString());
        assertThat(stay.path("endDate").asString()).isEqualTo(trip.plusDays(TRIP_DAYS).toString());
        assertThat(stay.has("location")).isFalse();
        assertThat(this.read("termine-" + suffix + "/index.html")).doesNotContain("Vorbei\"");
    }

    /** An "until" before the first day does not count — on the page neither: the date lasts one day. */
    @Test
    void aDateNeverEndsBeforeItBegins() throws IOException {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final LocalDate day = LocalDate.now().plusDays(SOON);
        final List<Map<String, Object>> dates = List.of(Map.of("date", day.toString(), "until", day.minusDays(1).toString(), "from", "15:00", "to", "18:00",
                "title", Map.of("de", "Sommerfest")));
        final String id = this.create("PAGE", "ende-" + suffix, "Termine", List.of(Map.of("type", "events", "id", "e1", "data", Map.of("events", dates))));
        this.publish(id);

        final JsonNode event = this.jsonLd("ende-" + suffix + "/index.html");
        assertThat(event.path("startDate").asString()).isEqualTo(day + "T15:00");
        assertThat(event.path("endDate").asString()).isEqualTo(day + "T18:00");
    }

    private JsonNode jsonLd(final String file) throws IOException {
        final String html = this.read(file);
        final int start = html.indexOf(SCRIPT_START);
        assertThat(start).as("JSON-LD in " + file).isNotNegative();
        final String json = html.substring(start + SCRIPT_START.length(), html.indexOf(SCRIPT_END, start));
        return this.objectMapper.readTree(json);
    }

    private String create(final String type, final String slug, final String title, final List<?> blocks) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", type, "translations", Map.of("de", translation), "content", Map.of("blocks", blocks)))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current").resolve(file), StandardCharsets.UTF_8);
    }
}
