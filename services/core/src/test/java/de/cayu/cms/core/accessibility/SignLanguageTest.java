package de.cayu.cms.core.accessibility;

import java.io.IOException;
import java.nio.file.Files;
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
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * The page in German Sign Language (§ 4 BITV 2.0): made from its template, offline until its video is there, then
 * linked in the header of every page and at the top of the accessibility statement.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SignLanguageTest {

    private static final String SIGN = "/api/admin/accessibility/sign-language";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void pageIsMadeOnceStaysOfflineWithoutVideoAndThenIsLinkedEverywhere() throws IOException {
        final String pageId = given().when().post(SIGN).then().statusCode(200).extract().path("pageId");
        given().when().post(SIGN).then().statusCode(200).body("pageId", is(pageId));
        given().when().get(SIGN).then().statusCode(200).body("pageId", is(pageId));

        final JsonPath page = given().when().get("/api/admin/pages/" + pageId).then().statusCode(200)
                .body("translations.de.title", is("Deutsche Gebärdensprache")).body("translations.de.slug", is("gebaerdensprache"))
                .extract().jsonPath();
        assertThat(page.getList("content.blocks.type", String.class)).containsExactly("text", "text", "video");
        // no video yet (and the note to delete): it cannot go online, so no page links it
        assertThat(page.getList("views.de.missing")).isNotEmpty();
        final String[] other = this.publishedPage();
        assertThat(this.read(other[1])).doesNotContain("cayu-sign-link");

        // with its video (here: just a text in its place) it goes online — and every page links it in the header
        final int version = page.getInt("version");
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", "gebaerdensprache",
                        "title", "Deutsche Gebärdensprache")), "content", Map.of("blocks", List.of(Map.of("type", "text", "id", "t1",
                        "data", Map.of("text", Map.of("de", "<p>Video folgt.</p>"))))), "version", version))
                .when().put("/api/admin/pages/" + pageId).then().statusCode(200);
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);
        assertThat(this.read(other[1])).contains("class=\"cayu-easy-link cayu-sign-link\" href=\"/gebaerdensprache/\"")
                .contains(">Gebärdensprache</a>");
        assertThat(this.read("gebaerdensprache")).contains("href=\"/gebaerdensprache/\" aria-current=\"page\"");

        // the accessibility statement links it at its top
        final Map<String, Object> statement = Map.of("jurisdiction", "BERLIN", "organisation", "Schule", "status", "PARTIAL",
                "school", false, "barriers", List.of());
        final String statementPage = given().contentType(ContentType.JSON).body(statement)
                .when().put("/api/admin/accessibility/statement").then().statusCode(200).extract().path("statement.pageId");
        final String content = given().when().get("/api/admin/pages/" + statementPage).then().extract().path("content").toString();
        assertThat(content).contains("<a href=\"page:" + pageId + "\"", "Diese Erklärung in Deutscher Gebärdensprache");

        given().when().delete("/api/admin/pages/" + statementPage).then().statusCode(204);
        given().when().delete("/api/admin/accessibility/statement").then().statusCode(204);
        given().when().delete("/api/admin/pages/" + other[0]).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        // gone: none any more, the next one is made anew
        given().when().get(SIGN).then().statusCode(200).body("pageId", is((Object) null));
    }

    @Test
    void anotherPageIsChosenAndTheOldOneStaysAsItIs() throws IOException {
        // one made by hand has the address already: the new one gets the next free one
        final String byHand = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "gebaerdensprache", "title", "Von Hand")),
                        "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final String made = given().when().post(SIGN).then().statusCode(200).extract().path("pageId");
        given().when().get("/api/admin/pages/" + made).then().body("translations.de.slug", is("gebaerdensprache-2"));

        // the one by hand is chosen instead — it is linked in the header, the made one stays as it is
        given().when().post("/api/admin/pages/" + byHand + "/publish").then().statusCode(200);
        given().contentType(ContentType.JSON).body(Map.of("pageId", byHand)).when().put(SIGN).then().statusCode(200)
                .body("pageId", is(byHand));
        assertThat(this.read("gebaerdensprache")).contains("class=\"cayu-easy-link cayu-sign-link\" href=\"/gebaerdensprache/\"");
        given().when().get("/api/admin/pages/" + made).then().statusCode(200);

        // none any more: no link, both pages stay
        final Map<String, Object> none = new HashMap<>();
        none.put("pageId", null);
        given().contentType(ContentType.JSON).body(none).when().put(SIGN).then().statusCode(200).body("pageId", is((Object) null));
        assertThat(this.read("gebaerdensprache")).doesNotContain("cayu-sign-link");
        given().contentType(ContentType.JSON).body(Map.of("pageId", UUID.randomUUID().toString())).when().put(SIGN).then().statusCode(404);

        given().when().delete("/api/admin/pages/" + made).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + byHand).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsMakeIt() {
        given().when().post(SIGN).then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("pageId", UUID.randomUUID().toString())).when().put(SIGN).then().statusCode(403);
    }

    /** A published page: its id and its address. */
    private String[] publishedPage() {
        final String slug = "andere-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Andere Seite")),
                        "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        return new String[]{id, slug};
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
    }
}
