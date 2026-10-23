package de.cayu.cms.core.setting;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;

import de.cayu.cms.core.TestSettings;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@QuarkusTest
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
