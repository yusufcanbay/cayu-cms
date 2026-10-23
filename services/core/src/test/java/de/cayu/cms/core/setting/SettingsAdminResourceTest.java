package de.cayu.cms.core.setting;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;

import de.cayu.cms.core.TestSettings;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SettingsAdminResourceTest {

    @AfterEach
    void restoreLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void siteSettingsAreSavedAndDefaultLanguageIsAlwaysIncluded() {
        given().contentType(ContentType.JSON)
                .body(Map.of("name", " Tischlerei Holz ", "defaultLanguage", "de", "languages", List.of("en"),
                        "easyLanguages", List.of("de")))
                .when().put("/api/admin/settings/site")
                .then().statusCode(200)
                .body("name", is("Tischlerei Holz"))
                .body("languages", contains("de", "en"))
                .body("easyLanguages", contains("de"))
                .body("theme", is("klar"));

        given().when().get("/api/admin/settings/site").then().statusCode(200).body("name", is("Tischlerei Holz"));
    }

    @Test
    void invalidSiteSettingsAreRejected() {
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "X", "defaultLanguage", "de", "languages", List.of("de"), "easyLanguages", List.of("en")))
                .when().put("/api/admin/settings/site")
                .then().statusCode(400).body("code", is("settings.easyLanguageNotEnabled"));
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "X", "defaultLanguage", "Deutsch"))
                .when().put("/api/admin/settings/site")
                .then().statusCode(400);
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "X", "defaultLanguage", "de", "theme", "../etc"))
                .when().put("/api/admin/settings/site")
                .then().statusCode(400);
    }

    @Test
    void onlyLanguagesWithWebsiteTextsCanBeSwitchedOn() {
        given().when().get("/api/admin/settings/languages")
                .then().statusCode(200)
                .body("supported", contains("de", "en", "tr", "fr", "es", "it", "pl"))
                .body("easySupported", contains("de", "en"));
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "X", "defaultLanguage", "de", "languages", List.of("nl")))
                .when().put("/api/admin/settings/site")
                .then().statusCode(400).body("code", is("settings.languageNotSupported"));
        given().contentType(ContentType.JSON)
                .body(Map.of("name", "X", "defaultLanguage", "de", "languages", List.of("fr"), "easyLanguages", List.of("fr")))
                .when().put("/api/admin/settings/site")
                .then().statusCode(400).body("code", is("settings.easyLanguageNotSupported"));
    }

    @Test
    void pageKeepsTextsOfALanguageThatWasSwitchedOff() {
        final Map<String, Object> de = new HashMap<>();
        de.put("slug", "aus-geschaltet");
        de.put("title", "Ausgeschaltet");
        final Map<String, Object> en = new HashMap<>();
        en.put("slug", "switched-off");
        en.put("title", "Switched off");
        final Map<String, Object> block = Map.of("type", "heading", "id", "b1", "data", Map.of("text", Map.of("de", "Hallo", "en", "Hello")));
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", de, "en", en), "content", Map.of("blocks", List.of(block))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");

        given().contentType(ContentType.JSON)
                .body(Map.of("name", "Nur Deutsch", "defaultLanguage", "de", "languages", List.of("de")))
                .when().put("/api/admin/settings/site").then().statusCode(200);

        // still editable with its English texts
        given().contentType(ContentType.JSON)
                .body(Map.of("translations", Map.of("de", de, "en", en), "content", Map.of("blocks", List.of(block)), "version", 0))
                .when().put("/api/admin/pages/" + id)
                .then().statusCode(200).body("content.blocks[0].data.text.en", is("Hello"));
        // but no new language that is switched off
        final Map<String, Object> fr = new HashMap<>();
        fr.put("slug", "eteint");
        fr.put("title", "Éteint");
        given().contentType(ContentType.JSON)
                .body(Map.of("translations", Map.of("de", de, "en", en, "fr", fr), "content", Map.of("blocks", List.of(block)), "version", 1))
                .when().put("/api/admin/pages/" + id)
                .then().statusCode(400).body("code", is("page.languageNotEnabled"));
    }

    @Test
    void homePageMustExist() {
        given().contentType(ContentType.JSON)
                .body(Map.of("pageId", "0192f3c4-0000-7000-8000-000000000000"))
                .when().put("/api/admin/settings/home-page")
                .then().statusCode(400).body("code", is("settings.pageNotFound"));

        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", "settings-start");
        translation.put("title", "Start");
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("pageId", id))
                .when().put("/api/admin/settings/home-page")
                .then().statusCode(200).body("pageId", is(id));
        given().contentType(ContentType.JSON).body("{\"pageId\": null}")
                .when().put("/api/admin/settings/home-page")
                .then().statusCode(200);
    }
}
