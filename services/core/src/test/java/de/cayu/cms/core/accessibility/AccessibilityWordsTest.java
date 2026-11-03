package de.cayu.cms.core.accessibility;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/**
 * The words of the checks ("hier", "Bild"): CaYu's per language, and what a website adds or does not want to hear about.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class AccessibilityWordsTest {

    private static final String WORDS = "/api/admin/accessibility/words";

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    /** Back to CaYu's words only — other tests expect "hier" to be reported. */
    @AfterEach
    void ownWordsGone() {
        TestSettings.put("accessibilityWords", "{}");
    }

    @Test
    void everyLanguageOfTheWebsiteWithCayusWords() {
        given().when().get(WORDS).then().statusCode(200)
                .body("language", contains("de", "en"))
                .body("find { it.language == 'de' }.vagueLinks.defaults", hasItem("hier"))
                .body("find { it.language == 'de' }.vagueLinks.defaults", not(hasItem("plus")))
                .body("find { it.language == 'de' }.emptyAlts.defaults", hasItem("bild"))
                // words of every language
                .body("find { it.language == 'de' }.emptyAlts.defaults", hasItem("img"))
                .body("find { it.language == 'en' }.vagueLinks.defaults", hasItem("click here"))
                .body("find { it.language == 'de' }.vagueLinks.add", empty());
    }

    @Test
    void onlyTheWordsOfThePagesLanguageCount() {
        final String id = this.page("<p>Unser Tarif <a href=\"/plus/\">Plus</a>, Bogen <a href=\"/bogen/\">hier</a>, "
                + "<a href=\"/x/\">click here</a></p>");
        // "plus" is French for "more", "click here" English: not on a German page
        given().queryParam("view", "de").when().get("/api/admin/accessibility/pages/" + id).then().statusCode(200)
                .body("rule", contains("linkVague"))
                .body("[0].text", is("hier")).body("[0].values.word", is("hier"));
        this.delete(id);
    }

    @Test
    void websiteAddsAndIgnoresWords() {
        final String id = this.page("<p><a href=\"/a/\">Hier!</a> und <a href=\"/b/\">Zum Ding</a></p>");

        // straight from the hint — editors may do it too
        given().contentType(ContentType.JSON).body(Map.of("kind", "VAGUE_LINKS", "word", "Hier!"))
                .when().post(WORDS + "/de/ignore").then().statusCode(200)
                .body("vagueLinks.ignore", contains("hier"));
        given().queryParam("view", "de").when().get("/api/admin/accessibility/pages/" + id).then().body("rule", empty());

        // an own word; typed words are compared like the check compares them
        given().contentType(ContentType.JSON)
                .body(Map.of("language", "de",
                        "vagueLinks", Map.of("add", List.of("  Zum Ding …", "zum ding"), "ignore", List.of("hier")),
                        "emptyAlts", Map.of("add", List.of(), "ignore", List.of("Foto"))))
                .when().put(WORDS).then().statusCode(200)
                .body("vagueLinks.add", contains("zum ding"))
                .body("emptyAlts.ignore", contains("foto"))
                .body("vagueLinks.defaults", hasItem("hier"));
        given().queryParam("view", "de").when().get("/api/admin/accessibility/pages/" + id).then()
                .body("rule", contains("linkVague")).body("[0].values.word", is("zum ding"));
        // kept for the website
        given().when().get(WORDS).then().body("find { it.language == 'de' }.vagueLinks.ignore", contains("hier"));

        this.delete(id);
    }

    @Test
    void onlyLanguagesOfTheWebsite() {
        given().contentType(ContentType.JSON)
                .body(Map.of("language", "xx", "vagueLinks", Map.of("add", List.of(), "ignore", List.of()),
                        "emptyAlts", Map.of("add", List.of(), "ignore", List.of())))
                .when().put(WORDS).then().statusCode(400).body("code", is("accessibility.wordsLanguage"));
        given().contentType(ContentType.JSON).body(Map.of("kind", "EMPTY_ALTS", "word", "Bild"))
                .when().post(WORDS + "/xx/ignore").then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("kind", "EMPTY_ALTS", "word", ""))
                .when().post(WORDS + "/de/ignore").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsIgnoreAtTheHintButDoNotEditTheLists() {
        given().contentType(ContentType.JSON).body(Map.of("kind", "EMPTY_ALTS", "word", "Bild"))
                .when().post(WORDS + "/de/ignore").then().statusCode(200).body("emptyAlts.ignore", contains("bild"));
        given().contentType(ContentType.JSON)
                .body(Map.of("language", "de", "vagueLinks", Map.of("add", List.of(), "ignore", List.of()),
                        "emptyAlts", Map.of("add", List.of(), "ignore", List.of())))
                .when().put(WORDS).then().statusCode(403);
    }

    private String page(final String text) {
        final String slug = "woerter-" + UUID.randomUUID().toString().substring(0, 8);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Wörter")),
                        "content", Map.of("blocks", List.of(Map.of("type", "text", "id", "t1",
                                "data", Map.of("text", Map.of("de", text)))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private void delete(final String id) {
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }
}
