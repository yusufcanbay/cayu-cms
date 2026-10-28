package de.cayu.cms.core.sitetemplate;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * A whole website from a template — only while it is empty. Own profile: the app starts anew, so the database is
 * empty (no page of other tests).
 */
@QuarkusTest
@TestProfile(SiteTemplateTest.EmptySite.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SiteTemplateTest {

    public static class EmptySite implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "test";
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("cayu.test.profile", "empty-site");
        }
    }

    @Inject
    SiteConfig siteConfig;

    @Test
    void practiceTemplateBecomesAWebsiteWithWhatWasTypedFilledIn() throws IOException {
        TestSettings.siteWithLanguages();
        given().when().get("/api/admin/site-templates").then().statusCode(200)
                .body("available", is(true)).body("templates.key", hasItem("praxis"));
        given().when().get("/api/admin/site-templates/praxis/photo").then().statusCode(200).contentType("image/jpeg");

        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        final List<String> toFillIn = given().contentType(ContentType.JSON).body(basics)
                .when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200)
                .body("pages", is(7)).extract().path("toFillIn");
        // the team names are still to be typed — the start page and the contact are complete
        assertThat(toFillIn).contains("Team").doesNotContain("Willkommen", "Kontakt");

        given().when().get("/api/admin/settings/site").then().body("name", is("Praxis Dr. Sonne"));
        given().when().get("/api/admin/settings/design").then().body("font", is("atkinson"));
        given().when().get("/api/admin/menus/MAIN").then().body("labels.de", is(List.of("Start", "Leistungen", "Team", "Kontakt")));
        given().when().get("/api/admin/forms").then().body("[0].recipientEmail", is("praxis@example.org"))
                .body("[0].definition.consentPageId", not(is((Object) null)));

        final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
        assertThat(home).contains("Ihre Praxis in Musterstadt").contains("Praxis Dr. Sonne").doesNotContain("[[")
                .contains("href=\"tel:030 123456\"");

        // not twice: the website is no longer empty
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply")
                .then().statusCode(409).body("code", is("siteTemplate.notEmpty"));
        given().when().get("/api/admin/site-templates").then().body("available", is(false));
    }
}
