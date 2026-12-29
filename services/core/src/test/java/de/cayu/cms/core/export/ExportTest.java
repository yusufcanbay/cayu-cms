package de.cayu.cms.core.export;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.media.TestImages;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;

@QuarkusTest
class ExportTest {

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void everythingMadeIsInOneZipWithAReadme() throws IOException {
        final String mediaId = given().multiPart("file", "export-bild.png", TestImages.png(TestImages.redBlue(40, 20)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("fileName", "export-bild", "altTexts", Map.of("de", "Rot und Blau")))
                .when().put("/api/admin/media/" + mediaId).then().statusCode(200);
        final Map<String, Object> translation = new HashMap<>(Map.of("slug", "export-seite", "title", "Export-Seite"));
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", List.of(
                        Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        // the menus and an own page template go along, too
        final List<Map<String, Object>> menuBefore = given().when().get("/api/admin/menus/FOOTER").then().extract().path("$");
        given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "Export-Seite"), "pageId", pageId),
                        Map.of("labels", Map.of("de", "Verband"), "url", "https://example.org")))
                .when().put("/api/admin/menus/FOOTER").then().statusCode(200);
        // a button: main entries of the main menu only
        final List<Map<String, Object>> mainBefore = given().when().get("/api/admin/menus/MAIN").then().extract().path("$");
        given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "Anrufen"), "url", "tel:+4930123456", "button", true)))
                .when().put("/api/admin/menus/MAIN").then().statusCode(200);
        final String templateId = given().contentType(ContentType.JSON).body(Map.of("name", "Export-Vorlage", "pageId", pageId))
                .when().post("/api/admin/page-templates").then().statusCode(201).extract().path("id");

        // a form with a further recipient: both go along, the secret of a webhook does not
        final String formId = this.createForm();
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Süd", "recipientEmail", "sued@example.org"))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201);

        final Map<String, byte[]> entries = this.exported("");
        assertThat(entries).containsKeys("content.json", "LIESMICH.txt", "media/" + mediaId + "/export-bild.jpg");
        final JsonNode content = JsonMapper.builder().build().readTree(entries.get("content.json"));
        assertThat(content.path("format").asString()).isEqualTo("cayu-export");
        assertThat(content.path("contentVersion").asInt()).isEqualTo(ContentSteps.VERSION);
        assertThat(content.path("settings").path("site").path("defaultLanguage").asString()).isEqualTo("de");
        assertThat(content.path("pages").findValues("title").toString()).contains("Export-Seite");
        assertThat(content.toString()).contains("\"altTexts\":{\"de\":\"Rot und Blau\"}");
        assertThat(content.path("menuItems").findValuesAsString("url")).contains("https://example.org");
        assertThat(content.path("menuItems").findValuesAsString("pageId")).contains(pageId);
        assertThat(content.path("pageTemplates").findValuesAsString("name")).contains("Export-Vorlage");
        // the edition of content.json written now (ExportService.FORMAT_VERSION)
        final int formatVersion = 12;
        assertThat(content.path("version").asInt()).isEqualTo(formatVersion);
        assertThat(content.path("menuItems").findValuesAsString("button")).contains("true");
        assertThat(content.path("forms").findValues("targets").toString()).contains("Praxis Süd").contains("sued@example.org");
        // earlier versions only when asked for: they can hold what was deleted on purpose
        assertThat(content.has("revisions")).isFalse();
        final JsonNode withRevisions = JsonMapper.builder().build().readTree(this.exported("?revisions=true").get("content.json"));
        assertThat(withRevisions.path("revisions").findValuesAsString("pageId")).contains(pageId);
        assertThat(withRevisions.path("revisions").toString()).doesNotContain("userId");
        // no access data
        assertThat(content.has("users")).isFalse();
        assertThat(new String(entries.get("content.json"))).doesNotContain("passkey").doesNotContain("credential").doesNotContain("webhookSecret");
        assertThat(content.path("settings").has("mail")).isFalse();
        assertThat(content.path("settings").has("ai")).isFalse();

        given().contentType(ContentType.JSON).body(menuBefore).when().put("/api/admin/menus/FOOTER").then().statusCode(200);
        given().contentType(ContentType.JSON).body(mainBefore).when().put("/api/admin/menus/MAIN").then().statusCode(200);
        given().when().delete("/api/admin/page-templates/" + templateId).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);
    }

    /** What belongs to this server or its people stays here — also a setting nobody thought of yet: only the content of the website is named. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void onlySettingsThatAreContentGoAlong() {
        TestSettings.whileSet("warnings", "{\"email\": \"technik@example.org\"}", () ->
                TestSettings.whileSet("registration", "{\"notifyEmail\": \"termine@example.org\"}", () ->
                        TestSettings.whileSet("someLaterSetting", "{\"secret\": \"x\"}", () -> {
                            final JsonNode settings = this.content().path("settings");
                            assertThat(settings.propertyNames()).contains("site").isSubsetOf("site", "design", "homePage", "signLanguage", "addresses", "social",
                                    "accessibilityStatement", "accessibilityWords", "launch", "siteTemplate", "footer", "footerPublished", "customCss");
                        })));
    }

    /** The address of a webhook can hold a key ({@code ?token=…}): the file only says that there was one, for the form and for a further recipient. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aWebhookIsOnlyMarkedItsAddressStaysHere() {
        final String formId = this.createForm();
        try {
            final String form = "/api/admin/forms/" + formId;
            given().contentType(ContentType.JSON).body(Map.of("webhookUrl", "https://93.184.215.14/hook?token=geheim"))
                    .when().put(form + "/delivery").then().statusCode(200);
            given().contentType(ContentType.JSON).body(Map.of("name", "Nord", "recipientEmail", "nord@example.org", "webhookUrl", "https://93.184.215.14/nord"))
                    .when().post(form + "/targets").then().statusCode(201);
            given().contentType(ContentType.JSON).body(Map.of("name", "Süd", "recipientEmail", "sued@example.org"))
                    .when().post(form + "/targets").then().statusCode(201);

            final JsonNode content = this.content();
            assertThat(content.toString()).doesNotContain("93.184.215.14").doesNotContain("geheim");
            final JsonNode exported = content.path("forms").valueStream().filter(node -> formId.equals(node.path("id").asString())).findFirst().orElseThrow();
            assertThat(exported.path("webhook").asBoolean()).isTrue();
            assertThat(exported.path("targets").findValuesAsString("webhook")).containsExactly("true", "false");
        } finally {
            given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);
        }
    }

    private JsonNode content() {
        try {
            return JsonMapper.builder().build().readTree(this.exported("").get("content.json"));
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Map<String, byte[]> exported(final String query) throws IOException {
        final byte[] zip = given().when().get("/api/admin/export" + query)
                .then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", startsWith("attachment; filename=\"cayu-export-"))
                .extract().asByteArray();
        final Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    private String createForm() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name"), "required", true)));
        return given().contentType(ContentType.JSON)
                .body(Map.of("name", "Export-Formular", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsExport() {
        given().when().get("/api/admin/export").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsImport() {
        given().multiPart("file", "export.zip", new byte[] {1}).when().post("/api/admin/import/cayu").then().statusCode(403);
    }
}
