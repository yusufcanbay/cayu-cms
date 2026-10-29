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
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    void everyTemplateMakesAWebsiteWhoseStartPageIsOnlineAtOnce() throws IOException {
        TestSettings.siteWithLanguages();
        final List<String> keys = given().when().get("/api/admin/site-templates").then().statusCode(200).extract().path("templates.key");
        assertThat(keys).containsExactly("praxis", "tierarzt", "handwerk", "verein", "cafe");
        for (final String key : keys) {
            this.emptied();
            final Map<String, String> basics = Map.of("name", "Muster " + key, "street", "Hauptstraße 1", "postalCode", "12345",
                    "city", "Musterstadt", "phone", "030 123456", "email", "info@example.org");
            final List<String> toFillIn = given().contentType(ContentType.JSON).body(basics)
                    .when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200).extract().path("toFillIn");
            // what was typed is enough for the start page; the legal notice always needs more
            assertThat(toFillIn).as(key).doesNotContain("Willkommen").contains("Impressum");
            this.launched();
            final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
            assertThat(home).as(key).contains("Muster " + key).contains("Musterstadt").doesNotContain("[[");
            // a link of the start page never leads nowhere: the pages it links to are online at once
            final Matcher links = Pattern.compile("href=\"(/[a-z0-9-]+/)\"").matcher(home);
            while (links.find()) {
                assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current" + links.group(1) + "index.html"))
                        .as(key + " links " + links.group(1)).exists();
            }
        }
        this.emptied();
    }

    /** Legal notice and privacy policy filled in (every [[…]] replaced), then the website put online. */
    private void launched() {
        final List<String> legal = given().when().get("/api/admin/site-templates/launch").then().statusCode(200).extract().path("legal.id");
        for (final String id : legal) {
            final String json = given().when().get("/api/admin/pages/" + id).then().statusCode(200).extract().asString();
            final JsonPath page = new JsonPath(json);
            final Object filled = new JsonPath(json.replaceAll("\\[\\[[^\\]]*]]", "ausgefüllt")).get("content");
            given().contentType(ContentType.JSON)
                    .body(Map.of("translations", page.get("translations"), "content", filled, "version", page.getInt("version")))
                    .when().put("/api/admin/pages/" + id).then().statusCode(200);
        }
        given().when().get("/api/admin/site-templates/launch").then().body("ready", is(true));
        // only once the person confirmed being responsible for the legal pages
        given().contentType(ContentType.JSON).body(Map.of("legalConfirmed", false))
                .when().post("/api/admin/site-templates/launch").then().statusCode(400).body("code", is("siteTemplate.legalNotConfirmed"));
        given().contentType(ContentType.JSON).body(Map.of("legalConfirmed", true))
                .when().post("/api/admin/site-templates/launch").then().statusCode(200);
    }

    /** No page and no form left — as if the website were new (the photos stay in the media). */
    private void emptied() {
        final List<String> pages = given().when().get("/api/admin/pages").then().extract().path("id");
        pages.forEach(id -> given().when().delete("/api/admin/pages/" + id).then().statusCode(204));
        final List<String> forms = given().when().get("/api/admin/forms").then().extract().path("id");
        forms.forEach(id -> given().when().delete("/api/admin/forms/" + id).then().statusCode(204));
    }

    @Test
    void practiceTemplateBecomesAWebsiteWithWhatWasTypedFilledIn() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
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

        // nothing online before legal notice and privacy policy: not a single page, not the whole website
        given().when().get("/api/admin/site-templates/launch").then().statusCode(200)
                .body("pending", is(true)).body("ready", is(false)).body("legal.title", is(List.of("Impressum", "Datenschutz")));
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        given().when().post("/api/admin/pages/" + homeId + "/publish").then().statusCode(409).body("code", is("siteTemplate.launchFirst"));
        given().contentType(ContentType.JSON).body(Map.of("legalConfirmed", true))
                .when().post("/api/admin/site-templates/launch").then().statusCode(409).body("code", is("siteTemplate.legalMissing"));
        this.launched();
        given().when().get("/api/admin/site-templates/launch").then().body("pending", is(false));

        given().when().get("/api/admin/settings/site").then().body("name", is("Praxis Dr. Sonne"));
        given().when().get("/api/admin/settings/design").then().body("font", is("atkinson"));
        given().when().get("/api/admin/menus/MAIN").then().body("labels.de", is(List.of("Start", "Leistungen", "Team", "Kontakt")));
        given().when().get("/api/admin/forms").then().body("[0].recipientEmail", is("praxis@example.org"))
                .body("[0].definition.consentPageId", not(is((Object) null)));

        final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
        assertThat(home).contains("Ihre Praxis in Musterstadt").contains("Praxis Dr. Sonne").doesNotContain("[[");
        final String services = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/leistungen/index.html"));
        assertThat(services).as("the phone typed before is the call button's target").contains("href=\"tel:030 123456\"");

        // not twice: the website is no longer empty
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply")
                .then().statusCode(409).body("code", is("siteTemplate.notEmpty"));
        given().when().get("/api/admin/site-templates").then().body("available", is(false));
    }
}
