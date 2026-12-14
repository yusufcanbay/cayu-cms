package de.cayu.cms.core.publish;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SearchTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void everyLanguageGetsAnIndexOfItsPagesAndASearchPage() throws IOException {
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE",
                        "translations", Map.of("de", this.translation("suche-impfung", "Impfungen"),
                                "en", this.translation("search-vaccination", "Vaccinations")),
                        "content", Map.of("blocks", List.of(Map.of("type", "text", "id", "t1",
                                "data", Map.of("text", Map.of("de", "<p>Grippeschutz jeden Herbst</p>", "en", "<p>Flu shots every autumn</p>")))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);

        final JsonNode german = JsonMapper.builder().build().readTree(this.read("search/index.json"));
        final JsonNode entry = this.entry(german, "/suche-impfung/");
        assertThat(entry.path("title").asString()).isEqualTo("Impfungen");
        // the text as shown on the page, from every component
        assertThat(entry.path("text").asString()).contains("Grippeschutz jeden Herbst");
        // only pages of this language
        assertThat(this.entry(german, "/en/search-vaccination/")).isNull();
        assertThat(this.entry(JsonMapper.builder().build().readTree(this.read("en/search/index.json")), "/en/search-vaccination/")
                .path("text").asString()).contains("Flu shots");

        final String page = this.read("search/index.html");
        assertThat(page).contains("<title>Suche – Praxis Muster</title>")
                .contains("<form class=\"cayu-search__form\" role=\"search\" action=\"/search/\" method=\"get\" data-search data-index=\"/search/index.json\"")
                .contains("data-results=\"%count% Treffer für „%query%“\"")
                .contains("<script src=\"/assets/search.js?v=")
                // without JavaScript: the list of all pages
                .contains("<li><a href=\"/suche-impfung/\">Impfungen</a></li>");
        assertThat(this.read("en/search/index.html")).contains("<label for=\"cayu-search-q\">Search term</label>");
        assertThat(this.read("assets/search.js")).contains("data-search");

        // every page links to the search, but only the search page loads the script
        final String normal = this.read("suche-impfung/index.html");
        assertThat(normal).contains("<a class=\"cayu-search-link\" href=\"/search/\"><svg class=\"cayu-search-link__icon\"")
                .contains("</svg><span class=\"cayu-search-link__label\">Suche</span></a>").doesNotContain("<script")
                // no link of another program: the search keeps its word on a phone too
                .doesNotContain("cayu-header__tools--icons");
    }

    @Test
    void searchIsNoAddressForPages() {
        given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", this.translation("search", "Suche"))))
                .when().post(PAGES).then().statusCode(400);
    }

    private JsonNode entry(final JsonNode index, final String url) {
        for (final JsonNode entry : index) {
            if (url.equals(entry.path("url").asString())) {
                return entry;
            }
        }
        return null;
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private String read(final String file) throws IOException {
        final Path current = this.siteConfig.dir().toAbsolutePath().resolve("current");
        return Files.readString(current.resolve(file), StandardCharsets.UTF_8);
    }
}
