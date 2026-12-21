package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** Own CSS for experts (ticket #20): stored, written as assets/custom.css after the theme while switched on, served to the preview. */
@QuarkusTest
class CustomCssSiteTest {

    private static final String SETTING = "/api/admin/settings/custom-css";
    private static final String PAGES = "/api/admin/pages";
    private static final String FILE = "assets/custom.css";
    private static final String CSS = ".cayu-hero { border: 2px solid; }\n";

    @Inject
    SiteConfig siteConfig;

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void switchedOnTheWebsiteLoadsItAfterTheThemeSwitchedOffItIsKeptButNotUsed() throws IOException {
        given().when().get(SETTING).then().statusCode(200).body("css", is("")).body("active", is(false));
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "eigenes-css", "title", "CSS"))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        final String versionBefore = this.stylesheets().get(0);

        // Windows line breaks are stored as \n
        given().contentType(ContentType.JSON).body(Map.of("css", CSS.replace("\n", "\r\n"), "active", true)).when().put(SETTING)
                .then().statusCode(200).body("css", is(CSS));
        assertThat(Files.readString(this.current(FILE), StandardCharsets.UTF_8)).isEqualTo(CSS);
        final List<String> stylesheets = this.stylesheets();
        assertThat(stylesheets.getLast()).startsWith("/assets/custom.css?v=");
        assertThat(stylesheets.get(stylesheets.size() - 2)).startsWith("/assets/theme.css?v=");
        // a new address, so browsers do not keep the old file
        assertThat(stylesheets.get(0)).isNotEqualTo(versionBefore);
        given().when().get("/api/admin/preview/assets/custom.css").then().statusCode(200).body(is(CSS));

        given().contentType(ContentType.JSON).body(Map.of("css", CSS, "active", false)).when().put(SETTING).then().statusCode(200);
        assertThat(this.current(FILE)).doesNotExist();
        assertThat(this.stylesheets()).noneMatch(href -> href.contains("custom.css"));
        given().when().get(SETTING).then().statusCode(200).body("css", is(CSS)).body("active", is(false));
        given().when().get("/api/admin/preview/assets/custom.css").then().statusCode(200).body(is(""));
        given().when().delete(PAGES + "/" + id).then().statusCode(204);
        // empty and off: no setting is left for the other tests
        given().contentType(ContentType.JSON).body(Map.of("css", "", "active", false)).when().put(SETTING).then().statusCode(200);
        given().when().get(SETTING).then().statusCode(200).body("css", is(""));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aBrokenRuleIsRefusedWithItsLineAndNothingIsStored() {
        given().contentType(ContentType.JSON).body(Map.of("css", CSS + "@import 'fremd.css';", "active", true)).when().put(SETTING)
                .then().statusCode(400).body("code", is("customCss.forbidden")).body("details.line", is("2")).body("details.word", is("@import"));
        given().when().get(SETTING).then().statusCode(200).body("css", is(""));
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsMayChangeIt() {
        given().when().get(SETTING).then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("css", CSS, "active", true)).when().put(SETTING).then().statusCode(403);
    }

    private List<String> stylesheets() throws IOException {
        final String html = Files.readString(this.current("eigenes-css/index.html"), StandardCharsets.UTF_8);
        return Jsoup.parse(html).select("head > link[rel=stylesheet]").eachAttr("href");
    }

    private Path current(final String file) {
        return this.siteConfig.dir().toAbsolutePath().resolve("current").resolve(file);
    }
}
