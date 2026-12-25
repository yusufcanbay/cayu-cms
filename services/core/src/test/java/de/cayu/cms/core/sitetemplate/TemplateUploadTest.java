package de.cayu.cms.core.sitetemplate;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/**
 * An uploaded template ZIP comes from anybody: every part of it is checked before anything is saved. Each case
 * changes one thing in a real template (the practice), so a refusal really comes from that one thing.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class TemplateUploadTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final String BAD = "siteTemplate.badZip";
    private static final String TOO_LARGE = "siteTemplate.tooLarge";

    private Map<String, byte[]> practice;

    @BeforeEach
    void download() throws IOException {
        final byte[] zip = given().queryParam("name", "Praxis zum Prüfen").when().get("/api/admin/site-templates/praxis/download")
                .then().statusCode(200).extract().asByteArray();
        this.practice = this.unzipped(zip);
    }

    @Test
    void theRealTemplateComesInAndAMissingTilePhotoIsJustLeftOut() throws IOException {
        final String key = this.uploaded(this.withSite(site -> site.put("photo", "fehlt.jpg"))).statusCode(200)
                .body("name", is("Praxis zum Prüfen")).extract().path("key");
        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
    }

    @Test
    void theZipItselfIsChecked() throws IOException {
        this.refused(this.zipped(Map.of("LIZENZEN.md", "nur ein Hinweis".getBytes(StandardCharsets.UTF_8))), BAD);
        this.refused(this.zipped(Map.of("site.json", "{kaputt".getBytes(StandardCharsets.UTF_8))), BAD);
        this.refused(this.zipped(Map.of("bilder/foto.jpg", new byte[]{1})), BAD);

        final Map<String, byte[]> many = new LinkedHashMap<>(this.practice);
        for (int number = 1; number <= 100; number++) {
            many.put("hinweis-" + number + ".md", new byte[]{'x'});
        }
        this.refused(this.zipped(many), TOO_LARGE);

        // what the entry says about its size is not trusted: 6 MB of spaces pack into a few kilobytes
        final Map<String, byte[]> big = new LinkedHashMap<>(this.practice);
        final String padded = new String(this.practice.get("site.json"), StandardCharsets.UTF_8) + " ".repeat(6 * 1024 * 1024);
        big.put("site.json", padded.getBytes(StandardCharsets.UTF_8));
        this.refused(this.zipped(big), TOO_LARGE);
    }

    @Test
    void photosMustBeNamedAndInTheZip() throws IOException {
        this.refused(this.withSite(site -> this.first(site, "media").put("key", "../foto")), BAD);
        this.refused(this.withSite(site -> this.first(site, "media").put("file", "fehlt.jpg")), BAD);
    }

    @Test
    void namesAndTextsAreCheckedLikeWhenTheyAreTyped() throws IOException {
        this.refused(this.withSite(site -> site.put("name", "<script>alert(1)</script>")), BAD);
        this.refused(this.withSite(site -> site.put("description", "x".repeat(301))), BAD);
        this.refused(this.withSite(site -> ((ObjectNode) site.get("example")).put("Name", "<b>Praxis</b>")), BAD);
        this.refused(this.withSite(site -> this.first(site, "forms").put("key", "Kontakt Formular")), BAD);
    }

    @Test
    void transparentPhotoStaysPngAndThePreviewShowsItAsSuch() throws IOException {
        final BufferedImage logo = new BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB);
        logo.setRGB(5, 5, 0x80FF0000);
        final ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(logo, "png", png);
        final ObjectNode site = (ObjectNode) JSON.readTree(this.practice.get("site.json"));
        final String mediaKey = this.first(site, "media").path("key").asString();
        this.first(site, "media").put("file", "logo.png");
        final Map<String, byte[]> entries = new LinkedHashMap<>(this.practice);
        entries.put("site.json", JSON.writeValueAsBytes(site));
        entries.put("logo.png", png.toByteArray());

        final String key = this.uploaded(this.zipped(entries)).statusCode(200).extract().path("key");
        given().when().get("/api/admin/site-templates/" + key + "/preview/media/" + mediaKey + "/logo.png")
                .then().statusCode(200).contentType("image/png");
        given().when().get("/api/admin/site-templates/" + key + "/preview/media/gibt-es-nicht/x.jpg").then().statusCode(404);
        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
    }

    @Test
    void aCheckboxLinksOnlyAPageOfTheTemplate() throws IOException {
        this.refused(this.withSite(site -> this.link(site, "agb", "gibt-es-nicht")), BAD);
        final String page = JsonMapper.builder().build().readTree(this.practice.get("site.json")).at("/pages/0/key").asString();
        // only a checkbox links a page — and only one that is there
        this.refused(this.withSite(site -> this.link(site, "name", page)), BAD);
        this.refused(this.withSite(site -> this.link(site, "kein-feld", page)), BAD);

        // a checkbox and a page of the template: fine
        final String key = this.uploaded(this.withSite(site -> this.link(site, "agb", page))).statusCode(200).extract().path("key");
        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
    }

    /** A link of the first form's field to a page of the template; "agb" is added as a checkbox. */
    private void link(final ObjectNode site, final String field, final String page) {
        final ObjectNode form = this.first(site, "forms");
        final ArrayNode fields = (ArrayNode) form.at("/definition/fields");
        fields.addObject().put("id", "agb").put("type", "checkbox").putObject("label").put("de", "Ich akzeptiere die");
        form.putArray("links").addObject().put("field", field).put("page", page).put("label", "Bedingungen");
    }

    @Test
    void pagesAndTheHomePageAreChecked() throws IOException {
        this.refused(this.withSite(site -> site.putArray("pages")), BAD);
        this.refused(this.withSite(site -> this.first(site, "pages").put("slug", "Über uns")), BAD);
        this.refused(this.withSite(site -> this.first(site, "pages").put("title", " ")), BAD);
        this.refused(this.withSite(site -> this.first(site, "pages").put("template", "../../etc")), BAD);
        // named like a page template of CaYu, but there is none of that name
        this.refused(this.withSite(site -> this.first(site, "pages").put("template", "gibtesnicht")), BAD);
        this.refused(this.withSite(site -> this.first(site, "pages").put("type", "NEWS")), BAD);
        this.refused(this.withSite(this::samePageTwice), BAD);
        this.refused(this.withSite(site -> site.put("home", "gibt-es-nicht")), BAD);
        this.refused(this.withSite(site -> this.firstBlock(site).put("type", "script")), BAD);
    }

    private void samePageTwice(final ObjectNode site) {
        final ArrayNode pages = (ArrayNode) site.get("pages");
        pages.add(pages.get(0).deepCopy());
    }

    private ObjectNode first(final ObjectNode site, final String list) {
        return (ObjectNode) site.get(list).get(0);
    }

    private ObjectNode firstBlock(final ObjectNode site) {
        return (ObjectNode) this.first(site, "pages").get("blocks").get(0);
    }

    private void refused(final byte[] zip, final String code) {
        this.uploaded(zip).statusCode(400).body("code", is(code));
    }

    /** The practice with its site.json changed. */
    private byte[] withSite(final Consumer<ObjectNode> change) throws IOException {
        final ObjectNode site = (ObjectNode) JSON.readTree(this.practice.get("site.json"));
        change.accept(site);
        final Map<String, byte[]> entries = new LinkedHashMap<>(this.practice);
        entries.put("site.json", JSON.writeValueAsBytes(site));
        return this.zipped(entries);
    }

    private ValidatableResponse uploaded(final byte[] zip) {
        return given().multiPart("file", "vorlage.zip", zip, "application/zip")
                .when().post("/api/admin/site-templates/import").then();
    }

    private Map<String, byte[]> unzipped(final byte[] zip) throws IOException {
        final Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    private byte[] zipped(final Map<String, byte[]> entries) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (final Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
