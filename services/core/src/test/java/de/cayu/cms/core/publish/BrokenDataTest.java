package de.cayu.cms.core.publish;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Something that is gone or unknown never takes the website down: that part is left out, the rest is there. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class BrokenDataTest {

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @AfterEach
    void design() {
        TestSettings.put("design", "{}");
    }

    @Test
    void formThatIsGoneIsLeftOutAndAnUnknownStyleFallsBackToTheDefault() throws IOException {
        TestSettings.put("design", "{\"theme\": \"gibt-es-nicht\"}");
        final String slug = "kaputt-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Mit altem Formular")),
                        "content", Map.of("blocks", List.of(
                                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Text bleibt.</p>"))),
                                Map.of("type", "form", "id", "f1", "data", Map.of("form", UUID.randomUUID().toString()))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
        assertThat(html).contains("Text bleibt.").doesNotContain("<form").contains("/assets/theme.css");
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }

    /** Stored by hand: the editor takes no such day. The day goes without a mark for search engines, the others keep theirs. */
    @Test
    void anUnknownDayOfTheOpeningHoursLeavesTheWebsiteStanding() throws Throwable {
        final String slug = "tag-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = this.published(slug, List.of(Map.of("type", "opening-hours", "id", "h1", "data", Map.of("days", List.of(
                Map.of("day", "mon", "from", "08:00", "to", "12:00"), Map.of("day", "tue", "from", "09:00", "to", "13:00"))))));
        try {
            TestSettings.put("homePage", "{\"pageId\": \"" + id + "\"}");
            this.changeOnline(id, block -> ((ObjectNode) block.path("data").path("days").get(0)).put("day", "feiertag"));

            given().when().post("/api/admin/site/generate").then().statusCode(204);

            assertThat(this.read("index.html")).contains("https://schema.org/Tuesday").doesNotContain("https://schema.org/Monday");
        } finally {
            TestSettings.put("homePage", "{}");
            given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
        }
    }

    /** Stored by hand: a day that is none. The block is left out, on the page and for search engines, the text beside it stays. */
    @Test
    void aBrokenDateOfAnEventsBlockLeavesTheWebsiteStanding() throws Throwable {
        final String slug = "termin-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = this.published(slug, List.of(
                Map.of("type", "events", "id", "e1", "data", Map.of("events", List.of(Map.of("date", "2099-05-04", "title", Map.of("de", "Sommerfest"))))),
                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Text bleibt.</p>")))));
        try {
            assertThat(this.read(slug + "/index.html")).contains("Sommerfest");
            this.changeOnline(id, block -> ((ObjectNode) block.path("data").path("events").get(0)).put("date", "morgen"));

            given().when().post("/api/admin/site/generate").then().statusCode(204);

            assertThat(this.read(slug + "/index.html")).contains("Text bleibt.").doesNotContain("Sommerfest");
        } finally {
            given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
        }
    }

    private String published(final String slug, final List<?> blocks) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Seite")), "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        return id;
    }

    /** Changes the first block of the page as it is online, past every check — as someone with access to the database could. */
    private void changeOnline(final String id, final Consumer<JsonNode> change) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(Page.class, UUID.fromString(id)))
                .invoke(page -> {
                    final JsonNode content = page.getPublishedContent().deepCopy();
                    change.accept(content.path("blocks").get(0));
                    page.setPublishedContent(content);
                })));
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current").resolve(file));
    }
}
