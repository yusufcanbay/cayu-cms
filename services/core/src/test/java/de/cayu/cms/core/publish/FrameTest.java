package de.cayu.cms.core.publish;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** The frame for pages made elsewhere under the same domain (assets/frame-<lang>.json): header and footer as on every page. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FrameTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String HEADER = "header";
    private static final String GERMAN_PATH = "/rahmen-test/";
    private static final String ENGLISH_PATH = "/en/frame-test/";
    private static final String SWITCH = "/api/admin/settings/frame";
    private static final String GERMAN_FRAME = "current/assets/frame-de.json";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void everyLanguageGetsTheFrameOfItsPages() throws IOException {
        // off by default: a website without another program gets no frame
        given().when().get(SWITCH).then().statusCode(200).body("enabled", is(false));
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE",
                        "translations", Map.of("de", Map.of("slug", "rahmen-test", "title", "Rahmen"), "en", Map.of("slug", "frame-test", "title", "Frame"))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        // the same page for all three legal texts — only to see each kind written
        given().contentType(ContentType.JSON).body(Map.of("enabled", true, "terms", id, "withdrawal", id, "privacy", id))
                .when().put(SWITCH).then().statusCode(200).body("enabled", is(true)).body("terms", is(id));
        given().when().get(SWITCH).then().statusCode(200).body("privacy", is(id));

        final JsonNode legal = JsonMapper.builder().build().readTree(this.read("assets/legal-en.json"));
        assertThat(legal.path("lang").asString()).isEqualTo("en");
        assertThat(legal.path("terms").path("href").asString()).isEqualTo(ENGLISH_PATH);
        assertThat(legal.path("withdrawal").path("title").asString()).isEqualTo("Frame");
        assertThat(legal.path("terms").has("text")).isTrue();
        // privacy: only linked, the customer reads it on the website
        assertThat(legal.path("privacy").has("text")).isFalse();

        final JsonNode frame = JsonMapper.builder().build().readTree(this.read("assets/frame-de.json"));
        final Document page = Jsoup.parse(this.read("rahmen-test/index.html"));
        assertThat(frame.path("format").asInt()).isEqualTo(1);
        assertThat(frame.path("lang").asString()).isEqualTo("de");
        assertThat(frame.path("siteName").asString()).isEqualTo("Praxis Muster");
        assertThat(frame.path("bodyClasses").asString()).isEqualTo(page.body().attr("class"));
        assertThat(frame.path("htmlClasses").asString()).isEqualTo(page.child(0).attr("class"));
        final List<String> stylesheets = page.select("head > link[rel=stylesheet]").eachAttr("href");
        assertThat(frame.path("stylesheets").valueStream().map(JsonNode::asString).toList()).isEqualTo(stylesheets).isNotEmpty();
        assertThat(frame.path("scripts").isEmpty()).isTrue();

        // the same header as the page, the addresses of the languages as placeholders
        final String header = frame.path(HEADER).asString();
        assertThat(header).contains("href=\"{{lang-href:en}}\"").contains("href=\"{{lang-href:de}}\"").contains("cayu-skip-link");
        final String filled = header.replace("{{lang-href:de}}", GERMAN_PATH).replace("{{lang-href:en}}", ENGLISH_PATH);
        final String pageHeader = page.selectFirst("body > .cayu-skip-link").outerHtml() + page.selectFirst("body > header").outerHtml();
        assertThat(filled).isEqualTo(pageHeader);
        assertThat(frame.path("footer").asString()).isEqualTo(page.selectFirst("body > footer").outerHtml());

        // the English frame marks English as its language; the easy-language variant has none
        assertThat(JsonMapper.builder().build().readTree(this.read("assets/frame-en.json")).path(HEADER).asString())
                .contains("href=\"{{lang-href:en}}\" lang=\"en\" hreflang=\"en\" aria-current=\"true\"");
        assertThat(this.siteConfig.dir().resolve("current/assets/frame-de-x-easy.json")).doesNotExist();

        // switched off: the website is made again without the frame
        given().contentType(ContentType.JSON).body(Map.of("enabled", false)).when().put(SWITCH).then().statusCode(200).body("enabled", is(false));
        assertThat(this.siteConfig.dir().resolve(GERMAN_FRAME)).doesNotExist();
        assertThat(this.siteConfig.dir().resolve("current/assets/legal-de.json")).doesNotExist();
        given().when().delete(PAGES + "/" + id).then().statusCode(204);
    }

    @Test
    void unknownPageIsRejected() {
        final Map<String, Object> unknown = Map.of("enabled", true, "terms", "00000000-0000-0000-0000-000000000000");
        given().contentType(ContentType.JSON).body(unknown).when().put(SWITCH).then().statusCode(400);
    }

    private String read(final String file) throws IOException {
        final Path current = this.siteConfig.dir().toAbsolutePath().resolve("current");
        return Files.readString(current.resolve(file), StandardCharsets.UTF_8);
    }
}
