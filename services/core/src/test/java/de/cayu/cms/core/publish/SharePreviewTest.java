package de.cayu.cms.core.publish;

import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The preview of a shared link (Open Graph, ticket #9): title, description, address and language of the page, and its first picture —
 * else the logo, never a drawing.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SharePreviewTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String DESIGN_KEY = "design";
    /** Pixel size of the stored test pictures — small enough to be used as they are (no smaller version). */
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    /** Logo size for the upload: wide like most logos, and large enough to get the versions an upload makes. */
    private static final int LOGO_WIDTH = 600;
    private static final int LOGO_HEIGHT = 200;
    /** Stand-in content of a stored medium; its length is the stored size. */
    private static final String CONTENT = "bild";
    private static final String TWITTER_CARD = "<meta name=\"twitter:card\" content=\"summary_large_image\">";

    @Inject
    SiteConfig siteConfig;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    ObjectMapper objectMapper;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void aSharedPageShowsItsTitleDescriptionAddressLanguageAndFirstPicture() throws Throwable {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String drawing = this.createMedia("zeichnung.svg", "image/svg+xml", Map.of("de", "Zeichnung", "en", "Drawing"));
        final String first = this.createMedia("wartezimmer.jpg", "image/jpeg", Map.of("de", "Ein ruhiges Wartezimmer", "en", "A quiet waiting room"));
        final String second = this.createMedia("stethoskop.jpg", "image/jpeg", Map.of("de", "Ein Stethoskop", "en", "A stethoscope"));
        // the description is the beginning of the text; a drawing first: messengers show none, so the first picture after it
        final String id = this.createPage(Map.of("de", this.translation("teilen-" + suffix, "Teilen"), "en", this.translation("share-" + suffix, "Share")), List.of(
                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Persönlich und mit Zeit</p>", "en", "<p>Personal and with time</p>"))),
                Map.of("type", "image", "id", "i0", "data", Map.of("image", drawing)),
                Map.of("type", "image", "id", "i1", "data", Map.of("image", first)),
                Map.of("type", "image", "id", "i2", "data", Map.of("image", second))));
        this.publish(id);

        final String base = this.siteConfig.baseUrl();
        final String html = this.read("teilen-" + suffix + "/index.html");
        assertThat(html).contains(
                "<meta property=\"og:site_name\" content=\"",
                "<meta property=\"og:title\" content=\"Teilen\">",
                "<meta property=\"og:description\" content=\"Persönlich und mit Zeit\">",
                "<meta property=\"og:url\" content=\"" + base + "/teilen-" + suffix + "/\">",
                "<meta property=\"og:locale\" content=\"de_DE\">",
                "<meta property=\"og:image\" content=\"" + base + "/media/" + first + "/wartezimmer.jpg\">",
                "<meta property=\"og:image:alt\" content=\"Ein ruhiges Wartezimmer\">",
                TWITTER_CARD);
        // the English page: its own language, text and alt text
        final String english = this.read("en/share-" + suffix + "/index.html");
        assertThat(english).contains("<meta property=\"og:locale\" content=\"en_DE\">", "<meta property=\"og:description\" content=\"Personal and with time\">",
                "<meta property=\"og:image:alt\" content=\"A quiet waiting room\">");
    }

    @Test
    void withoutAPictureTheLogoIsSharedButNeverADrawing() throws Throwable {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String drawing = this.createMedia("zeichnung.svg", "image/svg+xml", Map.of("de", "Zeichnung"));
        final String id = this.createPage(Map.of("de", this.translation("ohne-bild-" + suffix, "Ohne Bild")), List.of(
                Map.of("type", "image", "id", "i0", "data", Map.of("image", drawing))));
        final String saved = TestSettings.get(DESIGN_KEY);
        try {
            TestSettings.remove(DESIGN_KEY);
            this.publish(id);
            final String bare = this.read("ohne-bild-" + suffix + "/index.html");
            assertThat(bare).contains("<meta property=\"og:title\" content=\"Ohne Bild\">").doesNotContain("og:image", TWITTER_CARD);

            // a drawn logo: messengers show no SVG, so still none
            final String drawnLogo = this.createMedia("logo.svg", "image/svg+xml", Map.of("de", "Logo"));
            TestSettings.put(DESIGN_KEY, "{\"color\": \"blue\", \"logoId\": \"" + drawnLogo + "\"}");
            this.publish(id);
            assertThat(this.read("ohne-bild-" + suffix + "/index.html")).doesNotContain("og:image", TWITTER_CARD);

            final String logo = given().multiPart("file", "logo.png", TestImages.png(TestImages.redBlue(LOGO_WIDTH, LOGO_HEIGHT)))
                    .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
            TestSettings.put(DESIGN_KEY, "{\"color\": \"blue\", \"logoId\": \"" + logo + "\"}");
            this.publish(id);
            assertThat(this.read("ohne-bild-" + suffix + "/index.html"))
                    .contains("<meta property=\"og:image\" content=\"" + this.siteConfig.baseUrl() + "/media/" + logo + "/", TWITTER_CARD);
        } finally {
            if (saved == null) {
                TestSettings.remove(DESIGN_KEY);
            } else {
                TestSettings.put(DESIGN_KEY, saved);
            }
        }
    }

    private String createMedia(final String fileName, final String mimeType, final Map<String, String> altTexts) throws Throwable {
        final Media media = new Media();
        media.setFileName(fileName);
        media.setMimeType(mimeType);
        media.setSizeBytes(CONTENT.length());
        media.setWidth(WIDTH);
        media.setHeight(HEIGHT);
        media.setAltTexts(this.objectMapper.valueToTree(altTexts));
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> this.mediaRepository.persist(media)));
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(media.getId().toString()), CONTENT);
        return media.getId().toString();
    }

    private String createPage(final Map<String, ?> translations, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations, "content", Map.of("blocks", blocks)))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current").resolve(file), StandardCharsets.UTF_8);
    }
}
