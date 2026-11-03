package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Something that is gone or unknown never takes the website down: that part is left out, the rest is there. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class BrokenDataTest {

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @AfterEach
    void design() {
        TestSettings.put("design", "{}");
    }

    @Test
    void formThatIsGoneIsLeftOutAndAnUnknownStyleFallsBackToTheDefault() throws IOException {
        TestSettings.put("design", "{\"theme\": \"gibt-es-nicht\"}");
        final String slug = "kaputt-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Mit altem Formular")),
                        "content", Map.of("blocks", List.of(
                                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Text bleibt.</p>"))),
                                Map.of("type", "form", "id", "f1", "data", Map.of("form", UUID.randomUUID().toString()))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
        assertThat(html).contains("Text bleibt.").doesNotContain("<form").contains("/assets/theme.css");
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }
}
