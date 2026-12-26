package de.cayu.cms.core.social;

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
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.social.control.SocialService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** The social media links of the website (ticket #28): shown in the footer as icons with a name, only links. Admins edit them with the footer: FooterAdminResourceTest. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SocialTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String INSTAGRAM = "https://www.instagram.com/praxis-sonne";
    private static final String OWN = "https://www.verband.example/praxis-sonne";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void startWithout() {
        TestSettings.siteWithLanguages();
        TestSettings.remove(SocialService.KEY);
    }

    @AfterEach
    void giveBack() {
        TestSettings.remove(SocialService.KEY);
    }

    @Test
    void theLinksAreInTheFooterWithTheirNames() throws IOException {
        final String page = this.publishedPage("social-start");
        try {
            assertThat(this.read("social-start")).doesNotContain("cayu-social");

            TestSettings.put(SocialService.KEY, """
                    {"list": [{"platform": "instagram", "url": "%s"}, {"platform": "other", "url": "%s"}]}""".formatted(INSTAGRAM, OWN));
            given().when().post(PAGES + "/" + page + "/publish").then().statusCode(200);

            // the name for screen readers: the brand, for "other" the host
            final String html = this.read("social-start");
            assertThat(html).contains("href=\"" + INSTAGRAM + "\" rel=\"me noopener\"").contains(">Instagram</span>").contains(">verband.example</span>")
                    .contains("aria-label=\"Social Media\"");
            assertThat(html.indexOf(INSTAGRAM)).isLessThan(html.indexOf(OWN));
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
    }

    private String publishedPage(final String slug) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", List.of())))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        return id;
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
    }
}
