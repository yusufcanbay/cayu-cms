package de.cayu.cms.core.navigation;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MenuAdminResourceTest {

    private static final String FOOTER = "/api/admin/menus/FOOTER";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void menuIsReplacedInOrderAndRebuildsTheSite() throws IOException {
        final String pageId = this.publishedPage("menu-impressum", "Impressum");

        given().contentType(ContentType.JSON)
                .body(List.of(
                        Map.of("labels", Map.of("de", "Impressum", "en", "Legal notice"), "pageId", pageId),
                        Map.of("labels", Map.of("de", "Verband"), "url", "https://example.org")))
                .when().put(FOOTER)
                .then().statusCode(200);

        given().when().get(FOOTER).then().statusCode(200)
                .body("[0].labels.en", is("Legal notice"))
                .body("[0].pageId", is(pageId))
                .body("[1].url", is("https://example.org"));
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/menu-impressum/index.html"));
        assertThat(html).contains("<nav aria-label=\"Fußzeile\">").contains(">Impressum</a>").contains(">Verband</a>");
    }

    @Test
    void invalidItemsAreRejected() {
        this.put(List.of(Map.of("labels", Map.of("de", "Beides"), "url", "https://example.org",
                "pageId", "0192f3c4-0000-7000-8000-000000000000"))).then().statusCode(400).body("code", is("menu.pageOrUrl"));
        this.put(List.of(Map.of("labels", Map.of("de", "Böse"), "url", "javascript:alert(1)")))
                .then().statusCode(400).body("code", is("menu.unsafeUrl"));
        this.put(List.of(Map.of("labels", Map.of("fr", "Français"), "url", "/x/")))
                .then().statusCode(400).body("code", is("menu.languageNotEnabled"));
        this.put(List.of(Map.of("labels", Map.of("de", "Weg"), "pageId", "0192f3c4-0000-7000-8000-000000000000")))
                .then().statusCode(400).body("code", is("menu.pageNotFound"));
        this.put(List.of(Map.of("labels", Map.of(), "url", "/x/"))).then().statusCode(400);
        given().contentType(ContentType.JSON).body(List.of()).when().put("/api/admin/menus/SIDEBAR").then().statusCode(404);
    }

    private io.restassured.response.Response put(final List<?> items) {
        return given().contentType(ContentType.JSON).body(items).when().put(FOOTER);
    }

    private String publishedPage(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        return id;
    }
}
