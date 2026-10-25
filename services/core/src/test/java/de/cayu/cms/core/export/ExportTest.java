package de.cayu.cms.core.export;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.TestImages;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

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
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", List.of(
                        Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))))))
                .when().post("/api/admin/pages").then().statusCode(201);

        final byte[] zip = given().when().get("/api/admin/export")
                .then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", startsWith("attachment; filename=\"cayu-export-"))
                .extract().asByteArray();

        final Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        assertThat(entries).containsKeys("content.json", "LIESMICH.txt", "media/" + mediaId + "/export-bild.jpg");
        final JsonNode content = new ObjectMapper().readTree(entries.get("content.json"));
        assertThat(content.path("format").asText()).isEqualTo("cayu-export");
        assertThat(content.path("settings").path("site").path("defaultLanguage").asText()).isEqualTo("de");
        assertThat(content.path("pages").findValuesAsText("title")).contains("Export-Seite");
        assertThat(content.toString()).contains("\"altTexts\":{\"de\":\"Rot und Blau\"}");
        // no access data
        assertThat(content.has("users")).isFalse();
        assertThat(new String(entries.get("content.json"))).doesNotContain("passkey").doesNotContain("credential");
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsExport() {
        given().when().get("/api/admin/export").then().statusCode(403);
    }
}
