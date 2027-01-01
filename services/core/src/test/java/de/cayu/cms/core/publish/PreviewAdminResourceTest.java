package de.cayu.cms.core.publish;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.WebpEncoder;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class PreviewAdminResourceTest {

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void previewShowsDraftWithEditMarkersAndEmptyFields() {
        final String id = this.createPage("vorschau", List.of(
                Map.of("type", "hero", "id", "h1", "data", Map.of("heading", Map.of("de", "Entwurfs-Hero"))),
                Map.of("type", "cards", "id", "c1", "data", Map.of("items", List.of(
                        Map.of("title", Map.of("de", "Karte A")))))));

        final String html = given().queryParam("view", "de").when().get("/api/admin/pages/" + id + "/preview")
                .then().statusCode(200).contentType(containsString("text/html")).extract().asString();

        assertThat(html).contains("<div class=\"cayu-edit-block\" data-cayu-block=\"h1\" data-cayu-type=\"hero\">");
        assertThat(html).contains("<h1 class=\"cayu-hero__heading\" data-cayu-field=\"heading\">Entwurfs-Hero</h1>");
        // empty optional field is rendered so it can be filled in
        assertThat(html).contains("<div class=\"cayu-hero__lead cayu-text\" data-cayu-field=\"text\"></div>");
        assertThat(html).contains("data-cayu-field=\"items[0].title\">Karte A</h2>");
        assertThat(html).contains("href=\"/api/admin/preview/assets/theme.css?v=");
    }

    @Test
    void aDesignTriedOutShowsInThePreviewAndIsNotSaved() {
        final String id = this.createPage("vorschau-design", List.of());
        TestSettings.whileSet("design", "{\"color\": \"blue\", \"theme\": \"klar\"}", () -> {
            final String html = this.previewWith(id, design("teal", "solide")).then().statusCode(200).contentType(containsString("text/html"))
                    .extract().asString();
            assertThat(html).contains("cayu-nav-side").contains("cayu-corners-square").doesNotContain("data-cayu-field");
            // the stylesheets as the page links them are those of the design tried out
            given().when().get(stylesheet(html, "design.css")).then().statusCode(200).body(containsString("palette \"teal\""));
            given().when().get(stylesheet(html, "theme.css")).then().statusCode(200).body(containsString("Theme \"Solide\""));

            // everywhere else the saved one stays
            given().when().get("/api/admin/settings/design").then().statusCode(200).body("color", is("blue")).body("theme", is("klar"));
            final String saved = given().queryParam("view", "de").when().get("/api/admin/pages/" + id + "/preview/website")
                    .then().statusCode(200).extract().asString();
            assertThat(saved).contains("cayu-nav-top");
            given().when().get(stylesheet(saved, "design.css")).then().statusCode(200).body(containsString("palette \"blue\""));
        });
    }

    @Test
    void aDesignTriedOutIsCheckedLikeASavedOne() {
        final String id = this.createPage("vorschau-design-falsch", List.of());
        this.previewWith(id, design("nocolour", "klar")).then().statusCode(400).body("code", is("design.unknownColor"));
        this.previewWith(id, design("teal", "nostyle")).then().statusCode(400).body("code", is("design.unknownTheme"));
        this.previewWith("0192f3c4-0000-7000-8000-000000000000", design("teal", "klar")).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsTryOutDesigns() {
        this.previewWith("0192f3c4-0000-7000-8000-000000000000", design("teal", "klar")).then().statusCode(403);
    }

    private static Map<String, Object> design(final String color, final String theme) {
        return Map.of("color", color, "theme", theme, "corners", "square", "font", "roboto", "nav", "side", "showName", true);
    }

    private Response previewWith(final String pageId, final Map<String, Object> design) {
        return given().contentType(ContentType.JSON).body(design).queryParam("view", "de").when().post("/api/admin/pages/" + pageId + "/preview/website");
    }

    /** The address of a stylesheet as the page links it, with its version. */
    private static String stylesheet(final String html, final String name) {
        // the link up to the closing quote: "/api/admin/preview/assets/design.css?v=00d9ea542bb6" ✓, without a version ✗
        final Matcher link = Pattern.compile("/api/admin/preview/assets/" + Pattern.quote(name) + "\\?v=[0-9a-f]+").matcher(html);
        assertThat(link.find()).as(name).isTrue();
        return link.group();
    }

    @Test
    void publicWebsiteHasNoEditMarkers() throws Exception {
        final String id = this.createPage("ohne-marker", List.of(
                Map.of("type", "hero", "id", "h1", "data", Map.of("heading", Map.of("de", "Öffentlich")))));
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/ohne-marker/index.html"));
        assertThat(html).doesNotContain("data-cayu").doesNotContain("cayu-edit-block").doesNotContain("cayu-hero__lead");
    }

    @Test
    void previewServesMediaOriginalAndVersions() throws Exception {
        final String id = given().multiPart("file", "bild.png", TestImages.png(TestImages.redBlue(1000, 500)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");

        given().when().get("/api/admin/preview/media/" + id + "/bild.jpg")
                .then().statusCode(200).contentType("image/jpeg");
        given().when().get("/api/admin/preview/media/" + id + "/bild-480.jpg")
                .then().statusCode(200).contentType("image/jpeg");
        given().when().get("/api/admin/preview/media/" + UUID.randomUUID() + "/bild.jpg").then().statusCode(404);
    }

    @Test
    void previewMakesTheSectionChosenInTheEditor() throws Exception {
        final String id = given().multiPart("file", "portrait.png", TestImages.png(TestImages.redBlue(400, 200)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");

        // a square from the right half, made when first asked for
        final byte[] section = given().when().get("/api/admin/preview/media/" + id + "/portrait-crop-100-50-100.jpg")
                .then().statusCode(200).contentType("image/jpeg").extract().asByteArray();
        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(section));
        assertThat(image.getWidth()).isEqualTo(image.getHeight());
        if (WebpEncoder.available()) {
            given().when().get("/api/admin/preview/media/" + id + "/portrait-crop-100-50-100.webp")
                    .then().statusCode(200).contentType("image/webp");
        }
        given().when().get("/api/admin/preview/media/" + UUID.randomUUID() + "/portrait-crop-100-50-100.jpg").then().statusCode(404);
        given().when().delete("/api/admin/media/" + id).then().statusCode(204);
    }

    @Test
    void unknownBlockGetsPlaceholderInPreview() throws Throwable {
        final String id = this.createPage("vorschau-unbekannt", List.of());
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(Page.class, UUID.fromString(id)))
                .invoke(page -> ((tools.jackson.databind.node.ArrayNode) page.getContent().get("blocks"))
                        .addObject().put("type", "alt-theme-extra").put("id", "x9"))));

        given().queryParam("view", "de").when().get("/api/admin/pages/" + id + "/preview")
                .then().statusCode(200)
                .body(containsString("data-cayu-block=\"x9\" data-cayu-type=\"alt-theme-extra\" data-cayu-unknown"));
    }

    @Test
    void viewMustBelongToThePage() {
        final String id = this.createPage("vorschau-sprache", List.of());
        given().queryParam("view", "en").when().get("/api/admin/pages/" + id + "/preview")
                .then().statusCode(400).body("code", is("preview.invalidView"));
        given().queryParam("view", "<script>").when().get("/api/admin/pages/" + id + "/preview").then().statusCode(400);
        given().queryParam("view", "de").when().get("/api/admin/pages/0192f3c4-0000-7000-8000-000000000000/preview")
                .then().statusCode(404);
    }

    @Test
    void previewAssetsAreServedButNothingElse() {
        given().when().get("/api/admin/preview/assets/theme.css")
                .then().statusCode(200).contentType(containsString("text/css")).body(containsString(".cayu-hero"));
        given().when().get("/api/admin/preview/assets/design-system/css/tokens.css")
                .then().statusCode(200).body(containsString("--md-sys-color-primary"));
        given().when().get("/api/admin/preview/assets/design-system/fonts/roboto-latin-wght-normal.woff2").then().statusCode(200);
        given().when().get("/api/admin/preview/assets/../application.properties").then().statusCode(404);
        given().when().get("/api/admin/preview/assets/design-system/js/sitePalette.js").then().statusCode(404);
        given().when().get("/api/admin/preview/assets/themes/klar/theme.css").then().statusCode(404);
    }

    private String createPage(final String slug, final List<?> blocks) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", "Vorschau " + slug);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages")
                .then().statusCode(201).extract().path("id");
    }
}
