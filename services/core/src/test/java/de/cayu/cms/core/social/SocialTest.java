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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

/** The social media links of the website (ticket #28): saved in the settings, shown at once in the footer as icons with a name, only links. Only admins change them: EndpointAccessTest. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SocialTest {

    private static final String SOCIAL = "/api/admin/social";
    private static final String PAGES = "/api/admin/pages";
    private static final String INSTAGRAM = "https://www.instagram.com/praxis-sonne";
    private static final String OWN = "https://www.verband.example/praxis-sonne";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void startWithout() {
        TestSettings.siteWithLanguages();
        this.saved(List.of());
    }

    @AfterEach
    void giveBack() {
        this.saved(List.of());
    }

    @Test
    void savedLinksAreInTheFooterAtOnceWithTheirNames() throws IOException {
        final String page = this.publishedPage("social-start");
        try {
            assertThat(this.read("social-start")).doesNotContain("cayu-social");

            given().contentType(ContentType.JSON).body(List.of(Map.of("platform", "instagram", "url", " " + INSTAGRAM + " "), Map.of("platform", "other", "url", OWN)))
                    .when().put(SOCIAL).then().statusCode(200).body("url", contains(INSTAGRAM, OWN));
            given().when().get(SOCIAL).then().statusCode(200).body("platform", contains("instagram", "other"));

            // without publishing the page again; the name for screen readers: the brand, for "other" the host
            final String html = this.read("social-start");
            assertThat(html).contains("href=\"" + INSTAGRAM + "\" rel=\"me noopener\"").contains(">Instagram</span>").contains(">verband.example</span>")
                    .contains("aria-label=\"Social Media\"");
            assertThat(html.indexOf(INSTAGRAM)).isLessThan(html.indexOf(OWN));

            this.saved(List.of());
            assertThat(this.read("social-start")).doesNotContain("cayu-social");
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
    }

    @Test
    void aLinkThatIsNoWebAddressOrOfAnUnknownPlatformIsRefused() {
        given().contentType(ContentType.JSON).body(List.of(Map.of("platform", "other", "url", "javascript:alert(1)")))
                .when().put(SOCIAL).then().statusCode(400).body("code", is("social.badUrl"));
        given().contentType(ContentType.JSON).body(List.of(Map.of("platform", "myspace", "url", INSTAGRAM)))
                .when().put(SOCIAL).then().statusCode(400).body("code", is("social.unknownPlatform"));
        given().contentType(ContentType.JSON).body(List.of(Map.of("platform", "instagram", "url", "")))
                .when().put(SOCIAL).then().statusCode(400);
        given().when().get(SOCIAL).then().body("$", empty());
    }

    private void saved(final List<Map<String, String>> links) {
        given().contentType(ContentType.JSON).body(links).when().put(SOCIAL).then().statusCode(200);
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
