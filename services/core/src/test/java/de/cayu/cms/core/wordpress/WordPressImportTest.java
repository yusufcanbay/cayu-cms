package de.cayu.cms.core.wordpress;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * The sample export (test resources) points to this test server as the old site — its image lies in
 * META-INF/resources/wp-content/uploads.
 */
@QuarkusTest
class WordPressImportTest {

    private static final String IMPORT = "/api/admin/import/wordpress";

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    private byte[] sample() throws IOException {
        try (InputStream in = this.getClass().getResourceAsStream("/wordpress/export.xml")) {
            return in.readAllBytes();
        }
    }

    private JsonPath importSample() throws IOException {
        return given().multiPart("file", "export.xml", this.sample(), "text/xml")
                .when().post(IMPORT).then().statusCode(200).extract().jsonPath();
    }

    private Map<String, Object> pageTitled(final String title) {
        final List<Map<String, Object>> pages = given().when().get("/api/admin/pages").then().extract().jsonPath()
                .getList("findAll { it.translations.de?.title == '" + title + "' }");
        final Object id = pages.get(pages.size() - 1).get("id");
        return given().when().get("/api/admin/pages/" + id).then().statusCode(200).extract().jsonPath().getMap("");
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    @SuppressWarnings("unchecked")
    void pagesPostsAndImagesBecomeDrafts() throws IOException {
        final JsonPath report = this.importSample();

        assertThat(report.getInt("pages")).isEqualTo(2);
        assertThat(report.getInt("posts")).isEqualTo(1);
        assertThat(report.getInt("media")).isEqualTo(1);
        // the page in the trash
        assertThat(report.getInt("skipped")).isEqualTo(1);
        assertThat(report.getList("warnings", String.class)).contains(
                "„Über uns“: Shortcode [contact-form-7] entfernt",
                "„Über uns“: Eingebetteter Inhalt entfernt (iframe, www.youtube.com)");

        final Map<String, Object> about = this.pageTitled("Über uns");
        assertThat(about.get("status")).isEqualTo("DRAFT");
        assertThat(((Map<String, Map<String, Object>>) about.get("translations")).get("de").get("slug").toString()).startsWith("ueber-uns");
        final List<Map<String, Object>> blocks = (List<Map<String, Object>>) ((Map<String, Object>) about.get("content")).get("blocks");
        assertThat(blocks).extracting(block -> block.get("type")).containsExactly("heading", "text", "image");
        assertThat(blocks.get(1).toString()).contains("href=\"/kontakt/\"");
        final String mediaId = ((Map<String, Object>) blocks.get(2).get("data")).get("image").toString();
        // the scaled copy in the content was taken over as its original (no transparency → JPEG), with WordPress' alt text
        given().when().get("/api/admin/media/" + mediaId).then().statusCode(200)
                .body("fileName", is("praxis.jpg"))
                .body("altTexts.de", is("Wartezimmer mit hellen Stühlen"));

        final Map<String, Object> post = this.pageTitled("Neue Sprechzeiten ab März");
        assertThat(post.get("type")).isEqualTo("POST");
        assertThat(post.get("postDate")).isEqualTo("2024-02-20");
        final List<Map<String, Object>> postBlocks = (List<Map<String, Object>>) ((Map<String, Object>) post.get("content")).get("blocks");
        // featured image on top, then the classic text with its paragraphs
        assertThat(postBlocks).extracting(block -> block.get("type")).containsExactly("image", "text");
        assertThat(postBlocks.get(1).toString()).contains("<p>Ab März gelten neue Sprechzeiten.<br />");
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void importingTwiceKeepsBothWithFreeAddresses() throws IOException {
        this.importSample();
        this.importSample();

        final List<String> slugs = given().when().get("/api/admin/pages").then().extract().jsonPath()
                .getList("findAll { it.translations.de?.title == 'Kontakt' }.translations.de.slug", String.class);
        assertThat(slugs).contains("kontakt-2");
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void addressesComeFromTheTitleOrAPlainWordAndImagesThatAreGoneAreReported() {
        final String export = """
                <?xml version="1.0" encoding="UTF-8" ?>
                <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:wp="http://wordpress.org/export/1.2/">
                <channel>
                  <wp:base_site_url>http://localhost:8091</wp:base_site_url>
                  <item><title><![CDATA[Anfahrt & Parken]]></title>
                    <content:encoded><![CDATA[<p>Hinter dem Haus.</p><p><img src="http://localhost:8091/wp-content/uploads/fehlt.png" alt="Plan"></p>]]></content:encoded>
                    <wp:post_id>21</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                  <item><title></title><content:encoded><![CDATA[<p>Ohne Titel.</p>]]></content:encoded>
                    <wp:post_id>22</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                  <item><title></title><content:encoded><![CDATA[<p>Beitrag ohne Titel.</p>]]></content:encoded>
                    <wp:post_id>23</wp:post_id><wp:post_date>2024-03-01 10:00:00</wp:post_date><wp:status>publish</wp:status>
                    <wp:post_type>post</wp:post_type></item>
                </channel>
                </rss>""";
        final JsonPath report = given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                .when().post(IMPORT).then().statusCode(200).extract().jsonPath();

        assertThat(report.getInt("pages")).isEqualTo(2);
        assertThat(report.getInt("posts")).isEqualTo(1);
        assertThat(report.getInt("media")).isZero();
        assertThat(report.getList("warnings", String.class)).contains(
                "„Anfahrt & Parken“: Bild nicht übernommen: http://localhost:8091/wp-content/uploads/fehlt.png");
        final List<String> slugs = given().when().get("/api/admin/pages").then().extract().jsonPath()
                .getList("translations.de.slug", String.class);
        assertThat(slugs).contains("anfahrt-parken").anyMatch(slug -> slug.startsWith("seite")).anyMatch(slug -> slug.startsWith("beitrag"));
        assertThat(this.pageTitled("Anfahrt & Parken").toString()).contains("Hinter dem Haus.");
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void otherFilesAreRefused() {
        given().multiPart("file", "bild.png", new byte[] {1, 2, 3}, "image/png")
                .when().post(IMPORT).then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsImport() throws IOException {
        given().multiPart("file", "export.xml", this.sample(), "text/xml").when().post(IMPORT).then().statusCode(403);
    }
}
