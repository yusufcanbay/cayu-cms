package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** Design "Over the start image" (headerOnPhoto): which pages get the see-through header — all others keep the chosen colour. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class HeaderOnPhotoTest {

    private static final String DESIGN = "/api/admin/settings/design";
    private static final String PAGES = "/api/admin/pages";
    private static final String MAIN_MENU = "/api/admin/menus/MAIN";
    private static final String ON_PHOTO = "cayu-header-on-photo";
    private static final String CHOSEN_TONE = "cayu-header-tone-primary";
    private static final String STICKY = "cayu-header-sticky";
    /** Any size a browser would show. */
    private static final int PHOTO_WIDTH = 80;
    private static final int PHOTO_HEIGHT = 60;

    @Inject
    SiteConfig siteConfig;

    private String photo;

    @BeforeEach
    void designAndPhoto() throws IOException {
        TestSettings.siteWithLanguages();
        this.design("top");
        final byte[] image = TestImages.jpeg(TestImages.redBlue(PHOTO_WIDTH, PHOTO_HEIGHT));
        this.photo = given().multiPart("file", "start.jpg", image, "image/jpeg").when().post("/api/admin/media")
                .then().statusCode(201).extract().path("id");
    }

    @AfterEach
    void resetDesign() {
        TestSettings.put("design", "{}");
    }

    @Test
    void pageThatStartsWithAPhotoOverTheWholeWidthCarriesTheHeaderOnIt() throws IOException {
        for (final String size : List.of("full", "low")) {
            final String body = this.bodyOf("kopf-" + size, List.of(this.hero(Map.of("imageStyle", "cover", "coverSize", size))));
            // the header scrolls away with the photo, although the design lets it stay at the top
            assertThat(body).as(size).contains(ON_PHOTO).doesNotContain(CHOSEN_TONE).doesNotContain(STICKY);
        }
    }

    @Test
    void otherPagesKeepTheChosenColourOfTheHeader() throws IOException {
        final Map<String, Object> cover = this.hero(Map.of("imageStyle", "cover"));
        final Map<String, Object> text = Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Text</p>")));
        final Map<String, Object> withoutPhoto = Map.of("type", "hero", "id", "h1",
                "data", Map.of("heading", Map.of("de", "Willkommen")), "options", Map.of("imageStyle", "cover"));

        this.assertKeepsTheChosenColour(this.bodyOf("kopf-kachel", List.of(this.hero(Map.of("imageStyle", "cover", "coverSize", "tile")))));
        this.assertKeepsTheChosenColour(this.bodyOf("kopf-daneben", List.of(this.hero(Map.of("imageStyle", "side")))));
        this.assertKeepsTheChosenColour(this.bodyOf("kopf-ohne-bild", List.of(withoutPhoto)));
        this.assertKeepsTheChosenColour(this.bodyOf("kopf-hero-spaeter", List.of(text, cover)));
        this.assertKeepsTheChosenColour(this.bodyOf("kopf-leer", List.of()));
        this.assertKeepsTheChosenColour(this.body("404.html"));
    }

    @Test
    void withoutTheChoiceAPageWithAPhotoKeepsItsHeader() throws IOException {
        final Map<String, Object> design = Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true,
                "stickyHeader", true, "headerTone", "primary");
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200).body("headerOnPhoto", is(false));

        this.assertKeepsTheChosenColour(this.bodyOf("kopf-aus", List.of(this.hero(Map.of("imageStyle", "cover")))));
    }

    @Test
    void menuAtTheSideHasNoHeaderAboveThePhoto() throws IOException {
        this.design("side");

        assertThat(this.bodyOf("kopf-seitlich", List.of(this.hero(Map.of("imageStyle", "cover"))))).contains("cayu-nav-side").doesNotContain(ON_PHOTO);
    }

    @Test
    void tabsOfASectionStandBetweenHeaderAndPhoto() throws IOException {
        final String above = this.publish("kopf-bereich", List.of(this.hero(Map.of("imageStyle", "cover"))));
        final String below = this.publish("kopf-unterseite", List.of());
        assertThat(this.body("kopf-bereich/index.html")).contains(ON_PHOTO);
        final List<?> before = given().when().get(MAIN_MENU).then().statusCode(200).extract().path("$");
        try {
            this.saveMenu(List.of(Map.of("labels", Map.of("de", "Bereich"), "pageId", above),
                    Map.of("labels", Map.of("de", "Unterseite"), "pageId", below, "level", 1)));

            this.assertKeepsTheChosenColour(this.body("kopf-bereich/index.html"));
        } finally {
            this.saveMenu(before);
        }
    }

    private void assertKeepsTheChosenColour(final String body) {
        assertThat(body).contains(CHOSEN_TONE).contains(STICKY).doesNotContain(ON_PHOTO);
    }

    private void design(final String nav) {
        final Map<String, Object> design = Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", nav, "showName", true,
                "stickyHeader", true, "headerTone", "primary", "headerOnPhoto", true);
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200).body("headerOnPhoto", is(true));
    }

    private void saveMenu(final List<?> items) {
        given().contentType(ContentType.JSON).body(items).when().put(MAIN_MENU).then().statusCode(200);
    }

    private Map<String, Object> hero(final Map<String, String> options) {
        return Map.of("type", "hero", "id", "h1", "options", options,
                "data", Map.of("heading", Map.of("de", "Willkommen"), "image", this.photo, "alt", Map.of("de", "Empfang")));
    }

    private String bodyOf(final String slug, final List<?> blocks) throws IOException {
        this.publish(slug, blocks);
        return this.body(slug + "/index.html");
    }

    private String publish(final String slug, final List<?> blocks) {
        final Map<String, Object> page = Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)),
                "content", Map.of("blocks", blocks));
        final String id = given().contentType(ContentType.JSON).body(page).when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        return id;
    }

    /** The opening tag of body with its classes. */
    private String body(final String file) throws IOException {
        final String html = Files.readString(this.siteConfig.dir().resolve("current").resolve(file));
        final int start = html.indexOf("<body");
        return html.substring(start, html.indexOf('>', start) + 1);
    }
}
