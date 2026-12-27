package de.cayu.cms.core.component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class ComponentValidationTest {

    private static final String PAGES = "/api/admin/pages";

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void componentSchemasAreListed() {
        given().when().get("/api/admin/components")
                .then().statusCode(200)
                .body("type", hasItems("heading", "text"))
                .body("find { it.type == 'heading' }.fields.level.kind", is("choice"));
    }

    @Test
    void unknownTypeIsRejected() {
        this.create("cv-typ", Map.of("type", "gibt-es-nicht", "id", "b1"))
                .then().statusCode(400).body("code", is("block.unknownType")).body("details.blockId", is("b1"));
    }

    @Test
    void unknownFieldIsRejected() {
        this.create("cv-feld", Map.of("type", "heading", "id", "b1", "data", Map.of("onclick", "x")))
                .then().statusCode(400).body("code", is("block.unknownField")).body("details.field", is("onclick"));
    }

    @Test
    void invalidValuesAreRejected() {
        this.create("cv-level", this.heading(Map.of("de", "Titel"), "2 onclick=alert(1)"))
                .then().statusCode(400).body("code", is("block.invalidValue")).body("details.field", is("level"));
        this.create("cv-level-zahl", this.heading(Map.of("de", "Titel"), 7))
                .then().statusCode(400).body("code", is("block.invalidValue"));
        this.create("cv-nicht-uebersetzbar", this.heading("nur Text statt Sprachen", 2))
                .then().statusCode(400).body("code", is("block.invalidValue")).body("details.field", is("text"));
        this.create("cv-zeilenumbruch", this.heading(Map.of("de", "Zeile\nzwei"), 2))
                .then().statusCode(400).body("code", is("block.invalidValue"));
        this.create("cv-zu-lang", this.heading(Map.of("de", "x".repeat(201)), 2))
                .then().statusCode(400).body("code", is("block.invalidValue"));
    }

    @Test
    void anIbanIsCheckedAndStoredWithoutSpaces() {
        // the usual German example, no real account
        this.create("cv-iban", this.donation("de02 1203 0000 0000 2020 51"))
                .then().statusCode(201).body("content.blocks[0].data.iban", is("DE02120300000000202051"));
        // the last digit wrong
        this.create("cv-iban-falsch", this.donation("DE02 1203 0000 0000 2020 52"))
                .then().statusCode(400).body("code", is("block.invalidValue")).body("details.field", is("iban"));
    }

    private Map<String, Object> donation(final String iban) {
        return Map.of("type", "donation", "id", "b1", "data", Map.of("holder", "Förderverein Muster", "iban", iban));
    }

    @Test
    void everyKindOfFieldOnlyTakesItsKindOfValue() {
        final Map<String, Map<String, Object>> wrong = new LinkedHashMap<>();
        wrong.put("data", Map.of("type", "heading", "id", "b1", "data", "nur Text"));
        wrong.put("decorative", Map.of("type", "image", "id", "b1", "data", Map.of("decorative", "ja")));
        wrong.put("label", Map.of("type", "button", "id", "b1", "data", Map.of("label", Map.of("de", 42), "link", "/")));
        wrong.put("address", Map.of("type", "contact-box", "id", "b1", "data", Map.of("address", "keine-id")));
        wrong.put("lat", Map.of("type", "map", "id", "b1", "data", Map.of("lat", 91, "lon", 13)));
        wrong.put("lon", Map.of("type", "map", "id", "b1", "data", Map.of("lat", 52, "lon", "dreizehn")));
        wrong.put("items", Map.of("type", "cards", "id", "b1", "data", Map.of("items", "keine Liste")));
        wrong.forEach((field, block) -> this.create("cv-art-" + field.toLowerCase(), block)
                .then().statusCode(400).body("code", is("block.invalidValue")).body("details.field", is(field)));

        // a list has its limit
        final List<Map<String, Object>> questions = new ArrayList<>();
        for (int number = 1; number <= 41; number++) {
            questions.add(Map.of("question", Map.of("de", "Frage " + number), "answer", Map.of("de", "<p>Antwort</p>")));
        }
        this.create("cv-zu-viele", Map.of("type", "faq", "id", "b1", "data", Map.of("items", questions)))
                .then().statusCode(400).body("code", is("block.tooManyItems")).body("details.field", is("items"));
    }

    @Test
    void emptyValuesAreLeftOutAndAnEmptyRequiredListIsMissing() {
        final String id = this.create("cv-leere-werte", Map.of("type", "contact-box", "id", "b1",
                        "data", Map.of("heading", Map.of("de", "Kontakt"), "address", "")))
                .then().statusCode(201).body("content.blocks[0].data.address", nullValue()).extract().path("id");
        given().when().delete(PAGES + "/" + id).then().statusCode(204);

        final String cards = this.create("cv-karten-leer", Map.of("type", "cards", "id", "b1", "data", Map.of("items", List.of())))
                .then().statusCode(201).body("views.de.missing.field", hasItems("items")).extract().path("id");
        given().when().delete(PAGES + "/" + cards).then().statusCode(204);
    }

    @Test
    void imageWidthOnlyInItsSteps() {
        final Map<String, Object> text = Map.of("text", Map.of("de", "<p>Text</p>"));
        this.create("cv-breite-ok", Map.of("type", "text-image", "id", "b1", "data", text, "options", Map.of("imageWidth", 35)))
                .then().statusCode(201);
        this.create("cv-breite-schritt", Map.of("type", "text-image", "id", "b1", "data", text, "options", Map.of("imageWidth", 37)))
                .then().statusCode(400).body("code", is("block.invalidValue")).body("details.field", is("imageWidth"));
        this.create("cv-breite-gross", Map.of("type", "text-image", "id", "b1", "data", text, "options", Map.of("imageWidth", 75)))
                .then().statusCode(400).body("code", is("block.invalidValue"));
    }

    @Test
    void textInLanguageThatIsNotEnabledIsRejected() {
        this.create("cv-sprache", this.heading(Map.of("fr", "Bonjour"), 2))
                .then().statusCode(400).body("code", is("block.languageNotEnabled")).body("details.language", is("fr"));
    }

    @Test
    void formattedTextIsSanitizedOnSave() {
        this.create("cv-richtext", Map.of("type", "text", "id", "b1", "data", Map.of("text", Map.of("de",
                        "<p onclick=\"x()\">Hallo <strong>fett</strong> <a href=\"https://example.org\">Link</a>"
                                + "<script>alert(1)</script><h2>keine Überschrift</h2></p>"))))
                .then().statusCode(201)
                .body("content.blocks[0].data.text.de", not(containsString("script")))
                .body("content.blocks[0].data.text.de", not(containsString("onclick")))
                .body("content.blocks[0].data.text.de", not(containsString("<h2>")))
                .body("content.blocks[0].data.text.de", containsString("<strong>fett</strong>"))
                .body("content.blocks[0].data.text.de", containsString("href=\"https://example.org\""))
                .body("content.blocks[0].data.text.de", containsString("rel=\"noopener\""));
    }

    @Test
    void emptyTextsAreRemoved() {
        this.create("cv-leer", this.heading(Map.of("de", "Titel", "en", "   "), 2))
                .then().statusCode(201)
                .body("content.blocks[0].data.text.en", nullValue())
                .body("content.blocks[0].data.text.de", is("Titel"));
    }

    @Test
    void missingTextsArePerViewAndOnlyCompleteViewsArePublished() {
        final Map<String, Object> translations = Map.of(
                "de", this.translation("cv-teilweise", "Teilweise"),
                "en", this.translation("cv-partly", "Partly"),
                "de-x-easy", this.translation(null, "Teilweise leicht"));
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations, "content", Map.of("blocks", List.of(
                        this.heading(Map.of("de", "Nur Deutsch"), 2)))))
                .when().post(PAGES)
                .then().statusCode(201)
                .body("views.de.missing.size()", is(0))
                .body("views.en.missing[0].blockId", is("b1"))
                .body("views.en.missing[0].field", is("text"))
                // the easy-language view may use the German text
                .body("views.'de-x-easy'.missing.size()", is(0))
                .extract().path("id");

        given().when().post(PAGES + "/" + id + "/publish")
                .then().statusCode(200)
                .body("views.de.published", is(true))
                .body("views.'de-x-easy'.published", is(true))
                .body("views.en.published", is(false));
    }

    @Test
    void publishingWithoutAnyCompleteViewFails() {
        final String id = this.create("cv-unfertig", Map.of("type", "heading", "id", "b1", "data", Map.of("level", 3)))
                .then().statusCode(201).extract().path("id");

        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(400).body("code", is("page.incomplete"));
    }

    private Map<String, Object> heading(final Object text, final Object level) {
        return Map.of("type", "heading", "id", "b1", "data", Map.of("text", text, "level", level));
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private Response create(final String slug, final Map<String, Object> block) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", this.translation(slug, "Test")),
                        "content", Map.of("blocks", List.of(block))))
                .when().post(PAGES);
    }
}
