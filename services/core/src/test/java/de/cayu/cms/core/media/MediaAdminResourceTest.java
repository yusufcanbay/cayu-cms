package de.cayu.cms.core.media;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.control.WebpEncoder;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MediaAdminResourceTest {

    /** Side of a square image of 64 megapixels: above the limit for whole decoding (50), below the general one (250). */
    private static final int WHOLE_DECODE_TOO_LARGE = 8000;

    private static final String MEDIA = "/api/admin/media";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void uploadedPhotoGetsVersionsAndIsListed() throws IOException {
        final String id = this.upload(TestImages.jpeg(TestImages.redBlue(1200, 800)), "Praxis Team.JPG")
                .then().statusCode(201)
                .body("fileName", is("praxis-team.jpg"))
                .body("mimeType", is("image/jpeg"))
                .body("width", is(1200))
                .body("variants", contains(480, 960))
                .extract().path("id");

        given().when().get(MEDIA).then().statusCode(200).body("id", hasItem(id));
        final byte[] small = given().queryParam("w", 480).when().get(MEDIA + "/" + id + "/file")
                .then().statusCode(200).contentType("image/jpeg").extract().asByteArray();
        assertThat(ImageIO.read(new ByteArrayInputStream(small)).getWidth()).isEqualTo(480);
    }

    @Test
    void wrongContentIsRefusedWhateverTheName() {
        this.upload("<svg onload=\"alert(1)\"/>".getBytes(), "logo.png")
                .then().statusCode(400).body("code", is("media.unsupportedType"));
        this.upload(TestImages.pngClaiming(50_000, 50_000), "riesig.png")
                .then().statusCode(400).body("code", is("media.tooManyPixels"));
        // progressive JPEGs are decoded whole: a lower limit — a baseline one of the same size is read coarser and passes it
        this.upload(TestImages.jpegClaiming(WHOLE_DECODE_TOO_LARGE, WHOLE_DECODE_TOO_LARGE, true), "progressiv.jpg")
                .then().statusCode(400).body("code", is("media.tooManyPixels"));
        this.upload(TestImages.jpegClaiming(WHOLE_DECODE_TOO_LARGE, WHOLE_DECODE_TOO_LARGE, false), "baseline.jpg")
                .then().statusCode(400).body("code", is("media.unreadable"));
    }

    @Test
    void altTextsPerLanguage() throws IOException {
        final String id = this.upload(TestImages.jpeg(TestImages.redBlue(100, 50)), "bild.jpg").then().extract().path("id");

        given().contentType(ContentType.JSON)
                .body(Map.of("fileName", "Unser Team", "altTexts", Map.of("de", " Das Team vor der Praxis ", "en", "The team")))
                .when().put(MEDIA + "/" + id)
                .then().statusCode(200)
                .body("fileName", is("unser-team.jpg"))
                .body("altTexts.de", is("Das Team vor der Praxis"))
                .body("altTexts.en", is("The team"));
        given().contentType(ContentType.JSON)
                .body(Map.of("fileName", "x", "altTexts", Map.of("fr", "Équipe")))
                .when().put(MEDIA + "/" + id)
                .then().statusCode(400).body("code", is("media.languageNotEnabled"));
    }

    @Test
    void altTextsOfALanguageSwitchedOffAreKept() throws IOException {
        final String id = this.upload(TestImages.jpeg(TestImages.redBlue(100, 50)), "aus.jpg").then().extract().path("id");
        final Map<String, Object> body = Map.of("fileName", "aus", "altTexts", Map.of("de", "Praxis", "en", "Practice"));
        given().contentType(ContentType.JSON).body(body).when().put(MEDIA + "/" + id).then().statusCode(200);
        try {
            TestSettings.put("site", """
                    {"name": "Praxis Muster", "defaultLanguage": "de", "languages": ["de"], "easyLanguages": []}""");
            given().contentType(ContentType.JSON).body(body).when().put(MEDIA + "/" + id)
                    .then().statusCode(200).body("altTexts.en", is("Practice"));
        } finally {
            TestSettings.siteWithLanguages();
        }
    }

    @Test
    void mediumInUseCannotBeDeletedAndWebsiteGetsAllVersions() throws IOException {
        final String id = this.upload(TestImages.jpeg(TestImages.redBlue(1000, 500)), "Haus.jpg").then().extract().path("id");
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", "medien-seite");
        translation.put("title", "Medien");
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", List.of(
                        Map.of("type", "image", "id", "i1", "data", Map.of("image", id, "alt", Map.of("de", "Unser Haus")))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/medien-seite/index.html"));
        assertThat(html).contains("src=\"/media/" + id + "/haus.jpg\"")
                .contains("srcset=\"/media/" + id + "/haus-480.jpg 480w, /media/" + id + "/haus-960.jpg 960w, /media/" + id + "/haus.jpg 1000w\"");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/media/" + id + "/haus-480.jpg")).exists();
        if (WebpEncoder.available()) {
            assertThat(html).contains("<picture><source type=\"image/webp\" srcset=\"/media/" + id + "/haus-480.webp 480w, /media/"
                    + id + "/haus-960.webp 960w, /media/" + id + "/haus.webp 1000w\"");
            assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/media/" + id + "/haus.webp")).exists();
        }

        given().when().delete(MEDIA + "/" + id).then().statusCode(409).body("code", is("media.inUse"));
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete(MEDIA + "/" + id).then().statusCode(204);
        given().when().get(MEDIA + "/" + id).then().statusCode(404);
    }

    @Test
    void largePhotoGetsTheVersionOf1600PixelsAsItsSourceTheOriginalOnlyInTheSet() throws IOException {
        final String id = this.upload(TestImages.jpeg(TestImages.redBlue(2000, 1000)), "Panorama.jpg").then().extract().path("id");
        final String slug = "panorama-" + id.substring(0, 8);
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Panorama")),
                        "content", Map.of("blocks", List.of(Map.of("type", "image", "id", "i1",
                                "data", Map.of("image", id, "alt", Map.of("de", "Blick über die Stadt")))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
        // a phone loads 1600 pixels at most by default; large screens choose the original from the set
        assertThat(html).contains("src=\"/media/" + id + "/panorama-1600.jpg\"").contains("/media/" + id + "/panorama.jpg 2000w");
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete(MEDIA + "/" + id).then().statusCode(204);
    }

    @Test
    void phoneVideoIsKeptButLosesPlaceAndDevice() {
        final String id = this.upload(TestVideos.phoneMp4("isom"), "Rundgang.mp4").then().statusCode(201)
                .body("mimeType", is("video/mp4")).extract().path("id");
        final byte[] stored = given().when().get("/api/admin/preview/media/" + id + "/rundgang.mp4").then().statusCode(200)
                .extract().asByteArray();
        final String text = new String(stored, StandardCharsets.ISO_8859_1);
        assertThat(text).doesNotContain(TestVideos.LOCATION).doesNotContain("iPhone").contains("mdatVIDEO-DATA");
        given().when().delete(MEDIA + "/" + id).then().statusCode(204);
    }

    private io.restassured.response.Response upload(final byte[] bytes, final String fileName) {
        return given().multiPart("file", fileName, bytes).when().post(MEDIA);
    }
}
