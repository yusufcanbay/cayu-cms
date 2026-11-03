package de.cayu.cms.core.template;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class PageTemplateTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String TEMPLATES = "/api/admin/page-templates";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\[\\[[^\\]]+]]");
    private static final List<String> BUILT_IN = List.of("contact", "services", "team", "about", "faq",
            "imprint", "privacy", "accessibility");

    @BeforeEach
    @AfterEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void builtInTemplatesComeFirst() {
        final JsonPath list = given().when().get(TEMPLATES).then().statusCode(200).extract().jsonPath();

        assertThat(list.getList("id").subList(0, BUILT_IN.size())).isEqualTo(BUILT_IN);
        assertThat(list.getList("builtIn").subList(0, BUILT_IN.size())).containsOnly(true);
        assertThat(list.getList("find { it.id == 'contact' }.blockTypes", String.class))
                .containsExactly("text", "contact-box", "opening-hours", "map");
    }

    @Test
    void everyBuiltInTemplateMakesAValidPageWithSampleTexts() {
        for (final String template : BUILT_IN) {
            final String page = this.create("tpl-" + template, template).then().statusCode(201).extract().asString();
            final JsonPath json = JsonPath.from(page);
            assertThat(json.getList("content.blocks")).as(template).isNotEmpty();
            // sample texts in both languages of the website
            assertThat(page).as(template).contains("\"de\":\"").contains("\"en\":\"");
        }
    }

    @Test
    void legalTemplatesStayOfflineUntilEveryPlaceholderIsFilledIn() {
        for (final String template : List.of("imprint", "privacy", "accessibility")) {
            final JsonPath page = this.create("tpl-pflicht-" + template, template).then().statusCode(201).extract().jsonPath();
            final String id = page.getString("id");
            // [[…]] spots count as missing texts
            assertThat(page.getList("views.de.missing")).as(template).isNotEmpty();
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(400).body("code", is("page.incomplete"));

            final String filled = page.prettify();
            final Map<String, Object> body = new HashMap<>();
            body.put("translations", Map.of("de", this.translation("tpl-pflicht-" + template, "Seite")));
            body.put("content", JsonPath.from(PLACEHOLDER.matcher(filled).replaceAll("Ausgefüllt")).getMap("content"));
            body.put("version", page.getLong("version"));
            given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id).then().statusCode(200)
                    .body("views.de.missing", empty());
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        }
    }

    @Test
    void sampleTextsOnlyInTheLanguagesOfTheWebsite() {
        TestSettings.put("site", """
                {"name": "Praxis Muster", "defaultLanguage": "de", "languages": ["de"], "easyLanguages": []}""");

        final JsonPath page = this.create("tpl-nur-deutsch", "services").then().statusCode(201).extract().jsonPath();

        assertThat(page.getMap("content.blocks[1].data.heading")).containsOnlyKeys("de");
        assertThat(page.getMap("content.blocks[1].data.items[0].title")).isEqualTo(Map.of("de", "Leistung 1"));
    }

    @Test
    void ownTemplateIsSavedFromAPageAndUsedForTheNextOne() {
        final String source = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE",
                        "translations", Map.of("de", this.translation("tpl-quelle", "Quelle")),
                        "content", Map.of("blocks", List.of(Map.of("type", "heading", "id", "h1",
                                "data", Map.of("text", Map.of("de", "Unser Angebot", "en", "Our offer")))))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");

        final String id = given().contentType(ContentType.JSON).body(Map.of("name", "Angebotsseite", "pageId", source))
                .when().post(TEMPLATES).then().statusCode(201)
                .body("builtIn", is(false)).body("blockTypes", is(List.of("heading")))
                .extract().path("id");
        given().when().get(TEMPLATES).then().body("name", hasItem("Angebotsseite"));

        this.create("tpl-kopie", id).then().statusCode(201)
                .body("content.blocks[0].data.text.de", is("Unser Angebot"))
                .body("content.blocks[0].data.text.en", is("Our offer"));

        given().when().delete(TEMPLATES + "/" + id).then().statusCode(204);
        given().when().get(TEMPLATES).then().body("name", not(hasItem("Angebotsseite")));
        this.create("tpl-weg", id).then().statusCode(400).body("code", is("page.templateNotFound"));
    }

    @Test
    void unknownOrInvalidTemplatesAreRefused() {
        this.create("tpl-unbekannt", "gibt-es-nicht").then().statusCode(400).body("code", is("page.templateNotFound"));
        this.create("tpl-ungueltig", "../etc").then().statusCode(400);
        given().when().delete(TEMPLATES + "/contact").then().statusCode(404);
    }

    private io.restassured.response.Response create(final String slug, final String template) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", this.translation(slug, "Seite " + slug)),
                        "template", template))
                .when().post(PAGES);
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }
}
