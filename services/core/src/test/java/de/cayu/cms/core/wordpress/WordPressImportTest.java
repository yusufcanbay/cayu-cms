package de.cayu.cms.core.wordpress;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

import de.cayu.cms.core.TestSettings;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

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
