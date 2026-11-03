package de.cayu.cms.core.publish;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.ai.control.AiPageContent;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.publish.control.ThemeClasses;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The classes of {@link ThemeClasses} as the real theme templates write them: the accessibility check and the AI read
 * them in the rendered page. A class renamed in a template, not in ThemeClasses, makes the check go quiet — this test
 * then fails instead.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class ThemeClassesTest {

    private static final String LONG = "Wir sind für Sie da. ".repeat(12);

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void theCheckFindsWhatItLooksForInTheRealBlocks() throws Exception {
        final String photo = given().multiPart("file", "hero.png", TestImages.png(TestImages.redBlue(800, 400)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        final String id = this.page(List.of(
                // TEXT: a bold paragraph in formatted text
                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p><strong>Unsere Zeiten</strong></p>"))),
                // HERO_COVER, HERO_LEAD: much text on the photo
                Map.of("type", "hero", "id", "h1", "options", Map.of("imageStyle", "cover"),
                        "data", Map.of("heading", Map.of("de", "Willkommen"), "image", photo, "alt", Map.of("de", "Unser Haus"),
                                "text", Map.of("de", "<p>" + LONG + "</p>"))),
                // BUTTON, BUTTON_LABEL: a button without a target
                Map.of("type", "hero", "id", "h2",
                        "data", Map.of("heading", Map.of("de", "Termine"), "buttonLabel", Map.of("de", "Termin anfragen"))),
                // HERO_HIDDEN: hidden parts are left alone
                Map.of("type", "hero", "id", "h3", "options", Map.of("imageStyle", "cover", "hideText", true, "hideButton", true),
                        "data", Map.of("heading", Map.of("de", "Ausgeblendet"), "image", photo, "alt", Map.of("de", "Unser Haus"),
                                "text", Map.of("de", "<p>Versteckt. " + LONG + "</p>"), "buttonLabel", Map.of("de", "Versteckter Knopf")))));

        final List<String> rules = given().queryParam("view", "de").when().get("/api/admin/accessibility/pages/" + id)
                .then().statusCode(200).extract().path("rule");
        final List<String> blocks = given().queryParam("view", "de").when().get("/api/admin/accessibility/pages/" + id)
                .then().extract().path("blockId");
        assertThat(rules).containsExactly("boldParagraph", "heroTextLong", "buttonWithoutTarget");
        assertThat(blocks).containsExactly("t1", "h1", "h2");

        // the AI is not told about the hidden parts either
        final String html = given().queryParam("view", "de").when().get("/api/admin/pages/" + id + "/preview")
                .then().statusCode(200).extract().asString();
        final String forAi = AiPageContent.of(html).text();
        assertThat(forAi).contains("[block h3]").contains("Ausgeblendet").doesNotContain("Versteckt").doesNotContain("Versteckter Knopf");

        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }

    private String page(final List<Map<String, Object>> blocks) {
        final String slug = "theme-klassen-" + UUID.randomUUID().toString().substring(0, 8);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Theme-Klassen")),
                        "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }
}
