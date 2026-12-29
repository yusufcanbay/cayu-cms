package de.cayu.cms.core.sitetemplate;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.sitetemplate.control.TemplateFormat;
import de.cayu.cms.core.social.control.SocialService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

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

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** The posts of the demo template. */
    private static final int DEMO_POSTS = 3;


    /** The font of the practice template (site-templates/praxis/site.json): serif headings, sans-serif text. */
    private static final String PRACTICE_FONT = "source";
    /** A profile of the website on a social media platform (ticket #28) — any address of a known platform. */
    private static final String SOCIAL_PROFILE = "https://www.instagram.com/praxis-sonne";
    /** The setting of the website with only that profile. */
    private static final String SOCIAL_LINKS = """
            {"list": [{"platform": "instagram", "url": "%s"}]}""".formatted(SOCIAL_PROFILE);
    /** A small photo for the footer — any size a picture can have. */
    private static final int FOOTER_PHOTO_WIDTH = 40;
    private static final int FOOTER_PHOTO_HEIGHT = 20;
    /** Columns of the footer of the own template: one of 1 to 4 (FooterColumns.MAX), not the "as many as fit" left out. */
    private static final int FOOTER_COLUMNS = 3;

    @Inject
    SiteConfig siteConfig;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    SiteClock siteClock;

    /** A coming date three weeks from today, one a month ago (over: not in the template). */
    private static final int COMING_IN_DAYS = 21;
    private static final int PAST_DAYS_AGO = 30;
    /** How long the repeated date goes on: four weeks. */
    private static final int REPEATED_DAYS = 28;
    /** Registration of the training (ticket #31): 15 places a day, one person each, the last day a week before it begins. */
    private static final int PLACES = 15;
    private static final int ONE_PERSON = 1;
    private static final int DEADLINE_DAYS_BEFORE = 7;
    private static final String EVENTS = "/api/admin/events/";
    private static final String CATEGORIES = "/api/admin/event-categories/";
    private static final String NOTES = "/api/admin/pinboard-notes/";
    /** Size of the picture of a note (pixels) — small, the content does not matter. */
    private static final int NOTE_IMAGE_SIZE = 20;

    @Test
    void everyTemplateMakesAWebsiteWhoseStartPageIsOnlineAtOnce() throws IOException {
        TestSettings.siteWithLanguages();
        // the built-in ones: other tests leave own templates (backups of the website they replaced)
        final List<String> keys = given().when().get("/api/admin/site-templates").then().statusCode(200).extract().path("templates.findAll { !it.own }.key");
        assertThat(keys).containsExactly("schule", "praxis", "tierarzt", "handwerk", "verein", "cafe", "laden");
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
            // a person in a team is no placeholder of the basics: it never gets the name of the website
            final String all = given().when().get("/api/admin/pages").then().extract().asString();
            final List<String> ids = new JsonPath(all).getList("id");
            for (final String id : ids) {
                final String page = given().when().get("/api/admin/pages/" + id).then().extract().asString();
                assertThat(new JsonPath(page).getList("content.blocks.findAll { it.type == 'team' }.data.members.flatten().name"))
                        .as(key + " team").doesNotContain("Muster " + key);
            }
            // a link of the start page never leads nowhere: the pages it links to are online at once
            final Matcher links = Pattern.compile("href=\"(/[a-z0-9-]+/)\"").matcher(home);
            while (links.find()) {
                assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current" + links.group(1) + "index.html"))
                        .as(key + " links " + links.group(1)).exists();
            }
        }
        this.emptied();
    }

    @Test
    void shopTemplateBringsItsLookAndABlackFooterWithContactAndHours() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Atelier Probe", "street", "Hauptstraße 1", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "info@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/laden/apply").then().statusCode(200);
        this.launched();

        given().when().get("/api/admin/settings/design").then().statusCode(200)
                .body("theme", equalTo("elegant")).body("color", equalTo("terracotta"));
        // the footer the template brings is online at once: black, in three columns, with the website's contact and opening hours
        final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
        assertThat(home).contains("<footer class=\"cayu-footer cayu-footer--columns cayu-footer--black\">")
                .contains("cayu-footer__columns--3").contains("cayu-footer__hours").contains("Ausgesuchte Stücke und persönliche Beratung in Musterstadt.");
        this.emptied();
    }

    @Test
    void schoolTemplateComesWithUpcomingDatesParentLettersAndEasyLanguage() throws IOException {
        TestSettings.put("site", """
                {"name": "Schule", "defaultLanguage": "de", "languages": ["de"], "easyLanguages": []}""");
        this.emptied();
        try {
            final Map<String, String> basics = Map.of("name", "Grundschule am Park", "street", "Parkweg 1", "postalCode", "12345",
                    "city", "Musterstadt", "phone", "030 123456", "email", "schule@example.org");
            given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/schule/apply").then().statusCode(200);
            this.launched();

            // the dates are counted from today: every case of the events block is there and none is past
            final String dates = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/termine/index.html"));
            assertThat(dates).contains("Elternabend der 1. Klassen", "Sportfest", "Klassenfahrt der 4. Klassen", "Projektwoche", "Schulfest",
                            "Ferien", "Täglich 8:00–12:30 Uhr")
                    .doesNotContain("$date", "Zurzeit sind keine Termine geplant.");
            final Matcher days = Pattern.compile("datetime=\"(\\d{4}-\\d{2}-\\d{2})").matcher(dates);
            final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
            int count = 0;
            while (days.find()) {
                assertThat(LocalDate.parse(days.group(1))).isAfterOrEqualTo(today);
                count++;
            }
            assertThat(count).isGreaterThanOrEqualTo(6);

            // the parent letters are posts, shown on the start page
            given().when().get("/api/admin/pages?type=POST").then().statusCode(200)
                    .body("size()", is(2));
            final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
            assertThat(home).contains("Willkommen im neuen Schuljahr", "Grundschule am Park");
            // a flat image band: the notice for parents below it is in view at once
            assertThat(home).contains("cayu-hero--low", "cayu-hero--focus-center");

            // easy language switched on, start and contact written in it
            given().when().get("/api/admin/settings/site").then().body("easyLanguages", hasItem("de"));
            final String easy = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/leichte-sprache/index.html"));
            assertThat(easy).contains("Hier lernen und spielen die Kinder.", "Dann rufen Sie bitte vor 8 Uhr an.").doesNotContain("[[");
            // a link out of easy language says so — the parents' page has no easy version
            assertThat(easy).contains("So geht die Krank-Meldung</span> <span class=\"cayu-link-note\">(in Alltags-Sprache)</span>")
                    .contains(">Alltags-Sprache</a>");

            // the legal page templates speak of no practice: the typed basics are filled in there too
            final String privacy = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/datenschutz/index.html"));
            assertThat(privacy).contains("Grundschule am Park", "Parkweg 1", "12345 Musterstadt").doesNotContain("Praxis");

            // a template to learn from: no hint on accessibility in any of its pages
            final List<Object> hints = given().when().get("/api/admin/accessibility").then().statusCode(200).extract().path("hints.flatten()");
            assertThat(hints).isEmpty();
        } finally {
            this.emptied();
            TestSettings.siteWithLanguages();
        }
    }

    @Test
    void germanTemplateOnAnEnglishWebsiteGetsItsTextsInEnglishPlaces() {
        TestSettings.put("site", """
                {"name": "Practice", "defaultLanguage": "en", "languages": ["en", "de"], "easyLanguages": []}""");
        this.emptied();
        try {
            final Map<String, String> basics = Map.of("name", "Dr. Sun", "street", "Main Street 1", "postalCode", "12345",
                    "city", "Sampletown", "phone", "030 123456", "email", "info@example.org");
            given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);

            // the texts are the template's (German) — but where the English website looks for them, nothing is lost
            final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
            final String home = given().when().get("/api/admin/pages/" + homeId).then().statusCode(200).extract().asString();
            final JsonPath page = new JsonPath(home);
            assertThat(page.getMap("translations")).containsOnlyKeys("en");
            assertThat(home).contains("\"en\":").doesNotContain("\"de\":");
            given().when().get("/api/admin/forms").then().body("[0].definition.steps[0].fields[0].label.en", not(is((Object) null)));
        } finally {
            this.emptied();
            TestSettings.siteWithLanguages();
        }
    }

    /** Legal notice and privacy policy filled in (every [[…]] replaced), then the website put online. */
    @Test
    void theDemoIsHiddenAndBringsEveryLanguageVideoMapPostsAndPageLinks() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        this.calendarEmptied();
        final Map<String, String> basics = Map.of("name", "Hausarztpraxis Dr. Muster", "street", "Lindenstraße 12", "postalCode", "12345",
                "city", "Musterstadt", "phone", "+49 1234 56789", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/demo/apply").then().statusCode(200);
        this.launched();

        // English switched on with the template, easy language too
        given().when().get("/api/admin/settings/site").then().body("languages", hasItem("en")).body("easyLanguages", hasItem("de"));
        final String root = "current/";
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve(root + "en/index.html")).exists();
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve(root + "leichte-sprache/index.html")).exists();
        // the video with its subtitles in both languages, and the map — no address looked up while applying
        final String about = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "ueber-uns/index.html"));
        assertThat(about).contains("<video").contains("srclang=\"de\"");
        final String aboutEnglish = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "en/about-us/index.html"));
        assertThat(aboutEnglish).contains("A short look into our practice");
        final String contact = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "kontakt/index.html"));
        assertThat(contact).contains("cayu-map");
        given().when().get("/api/admin/media").then().body("mimeType", hasItem("video/webm")).body("mimeType", hasItem("text/vtt"));
        // posts with their day before today; a card links the services page in each language
        final List<String> posts = given().when().get("/api/admin/pages?type=POST").then().extract().path("id");
        final List<LocalDate> postDays = posts.stream()
                .map(id -> LocalDate.parse(given().when().get("/api/admin/pages/" + id).then().extract().<String>path("postDate"))).toList();
        // each its own day, all before today — whenever the demo is made
        assertThat(postDays).hasSize(DEMO_POSTS).doesNotHaveDuplicates().allSatisfy(day -> assertThat(day).isBefore(LocalDate.now(ZoneId.of("UTC"))));
        final String homeEnglish = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "en/index.html"));
        assertThat(homeEnglish).contains("href=\"/en/services/\"");
        // not in the collection — only for scripts/docker.sh demo
        given().when().get("/api/admin/site-templates").then().body("templates.key", not(hasItem("demo")));
        // its dates in every language, the month and the calendar to subscribe to switched on
        final String dates = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "termine/index.html"));
        assertThat(dates).contains("Vortrag: Gesund durch den Winter", "cayu-events-subscribe", "/month/");
        final String datesEnglish = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "en/dates/index.html"));
        assertThat(datesEnglish).contains("Talk: Healthy through the winter").doesNotContain("Vortrag: Gesund");
        final String datesEasy = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve(root + "leichte-sprache/termine/index.html"));
        assertThat(datesEasy).contains("Vortrag: So bleiben Sie im Winter gesund");
        this.calendarEmptied();
        // its preview shows the video and the menu in the template's language
        final String aboutPreview = given().when().get("/api/admin/site-templates/demo/preview?path=/ueber-uns/").then().statusCode(200)
                .extract().asString();
        assertThat(aboutPreview).contains("<video").contains("Über uns");
        given().when().get("/api/admin/site-templates/demo/preview/media/rundgang/rundgang.webm").then().statusCode(200)
                .contentType("video/webm");
        this.emptied();
    }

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
        given().when().post("/api/admin/site-templates/launch").then().statusCode(200);
    }

    /** No page and no form left — as if the website were new (the photos stay in the media). */
    private void emptied() {
        final List<String> pages = given().when().get("/api/admin/pages").then().extract().path("id");
        pages.forEach(id -> given().when().delete("/api/admin/pages/" + id).then().statusCode(204));
        final List<String> forms = given().when().get("/api/admin/forms").then().extract().path("id");
        forms.forEach(id -> given().when().delete("/api/admin/forms/" + id).then().statusCode(204));
    }

    @Test
    void aSinglePageGoesOnlineWithoutWaitingAndTheReminderIsGone() {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        given().when().get("/api/admin/site-templates/launch").then().body("pending", is(true));
        // the legal pages are up to the people: the home page may go online before them
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        given().when().post("/api/admin/pages/" + homeId + "/publish").then().statusCode(200);
        given().when().get("/api/admin/site-templates/launch").then().body("pending", is(false));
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

        // nothing online yet; the pages list reminds of legal notice and privacy policy — they are up to the people, nothing waits
        given().when().get("/api/admin/site-templates/launch").then().statusCode(200)
                .body("pending", is(true)).body("legal.title", is(List.of("Impressum", "Datenschutz")))
                .body("legal.complete", is(List.of(false, false)));
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        // still, the editor shows the menu: its entries lead to pages that are not online yet
        final String preview = given().when().get("/api/admin/pages/" + homeId + "/preview?view=de").then().statusCode(200).extract().asString();
        assertThat(preview).contains("href=\"/team/\"").contains("href=\"/kontakt/\"").contains("href=\"/impressum/\"");
        this.launched();
        given().when().get("/api/admin/site-templates/launch").then().body("pending", is(false));

        given().when().get("/api/admin/settings/site").then().body("name", is("Praxis Dr. Sonne"));
        given().when().get("/api/admin/settings/design").then().body("font", is(PRACTICE_FONT));
        given().when().get("/api/admin/menus/MAIN").then().body("labels.de", is(List.of("Start", "Leistungen", "Team", "Kontakt")));
        given().when().get("/api/admin/forms").then().body("[0].recipientEmail", is("praxis@example.org"))
                .body("[0].definition.consentPageId", not(is((Object) null)));

        final String home = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/index.html"));
        assertThat(home).contains("Hausarztpraxis in Musterstadt").contains("Praxis Dr. Sonne").doesNotContain("[[");
        final String services = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/leistungen/index.html"));
        assertThat(services).as("the phone typed before — the website's main address — is the call button's target").contains("href=\"tel:+4930123456\"");
        final String imprint = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/impressum/index.html"));
        assertThat(imprint).as("the legal notice shows the main address").contains("Lindenweg 3").contains("12345 Musterstadt");
        given().when().get("/api/admin/addresses").then().body("name", is(List.of("Praxis Dr. Sonne"))).body("[0].main", is(true));

        // not twice: the website is no longer empty
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply")
                .then().statusCode(409).body("code", is("siteTemplate.notEmpty"));
        given().when().get("/api/admin/site-templates").then().body("available", is(false));
    }

    @Test
    void templateIsShownBeforeItIsAppliedWithoutChangingTheWebsite() {
        TestSettings.siteWithLanguages();
        this.emptied();
        given().when().get("/api/admin/site-templates/praxis/preview/pages").then().statusCode(200)
                .body("path", hasItem("/")).body("path", hasItem("/team/")).body("title", hasItem("Impressum"));
        final String home = given().when().get("/api/admin/site-templates/praxis/preview?path=/").then().statusCode(200)
                .contentType(ContentType.HTML).extract().asString();
        // the example basics, the template's own stylesheets and photos — no placeholder in the header
        assertThat(home).contains("Praxis Dr. Sonne").contains("/api/admin/site-templates/praxis/preview/assets/design.css")
                .contains("/api/admin/site-templates/praxis/preview/media/hero/").doesNotContain("[[Name]]");
        given().when().get("/api/admin/site-templates/praxis/preview/media/hero/hero-sprechstunde.jpg").then().statusCode(200)
                .contentType("image/jpeg");
        given().when().get("/api/admin/site-templates/praxis/preview/assets/design.css").then().statusCode(200)
                .contentType(containsString("text/css"));
        given().when().get("/api/admin/site-templates/praxis/preview/assets/design-system/css/tokens.css").then().statusCode(200);
        given().when().get("/api/admin/site-templates/praxis/preview/assets/../application.properties").then().statusCode(404);
        given().when().get("/api/admin/site-templates/praxis/preview?path=/gibt-es-nicht/").then().statusCode(404);
        given().when().get("/api/admin/site-templates/nicht-da/preview/pages").then().statusCode(404);
        // nothing was made
        given().when().get("/api/admin/site-templates").then().body("available", is(true));
    }

    @Test
    void websiteSavedAsTemplateMakesTheSameWebsiteForSomebodyElse() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        given().contentType(ContentType.JSON).body(Map.of("name", "Leer"))
                .when().post("/api/admin/site-templates").then().statusCode(409).body("code", is("siteTemplate.nothingToSave"));
        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis modern", "description", "Mit Team und Terminanfrage"))
                .when().post("/api/admin/site-templates").then().statusCode(200)
                .body("own", is(true)).body("name", is("Praxis modern")).body("photo", is(true)).extract().path("key");
        // the website now belongs to it: saving again can bring it up to date
        given().when().get("/api/admin/site-templates").then().body("templates.key", hasItem(key)).body("current", is(key));
        given().when().get("/api/admin/site-templates/" + key + "/photo").then().statusCode(200);
        final int ownBefore = given().when().get("/api/admin/site-templates").then().extract().path("templates.findAll { it.own }.size()");
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis modern", "description", "Jetzt mit neuer Beschreibung"))
                .when().put("/api/admin/site-templates/" + key).then().statusCode(200)
                .body("key", is(key)).body("description", is("Jetzt mit neuer Beschreibung"));
        // updated in place, not saved a second time (other tests leave own templates — backups of the website — so the count before is the measure)
        given().when().get("/api/admin/site-templates").then().body("templates.findAll { it.own }.size()", is(ownBefore));
        given().contentType(ContentType.JSON).body(Map.of("name", "Nicht da"))
                .when().put("/api/admin/site-templates/praxis").then().statusCode(404);

        // the details of this website went back to their [[…]] — only the example to show it with keeps them
        final String saved = Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json"));
        final String withoutExample = saved.substring(0, saved.indexOf("\"example\""));
        assertThat(saved).contains("\"format\" : \"cayu-site-template\"", "\"version\" : " + TemplateFormat.VERSION, "\"cayuVersion\"");
        // the address is nowhere in the pages: the contact boxes show the main one, which the basics make
        assertThat(withoutExample).contains("[[Name]]", "[[Ort]]").doesNotContain("Lindenweg 3", "praxis@example.org", "Praxis Dr. Sonne", "\"addresses\"");
        given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200)
                .body(containsString("Praxis Dr. Sonne"));

        this.emptied();
        final Map<String, String> other = Map.of("name", "Praxis Mond", "street", "Am Hang 9", "postalCode", "54321",
                "city", "Anderswo", "phone", "040 987654", "email", "mond@example.org");
        given().contentType(ContentType.JSON).body(other).when().post("/api/admin/site-templates/" + key + "/apply")
                .then().statusCode(200).body("pages", is(7));
        // legal notice and privacy policy found again: nothing online before they are checked
        given().when().get("/api/admin/site-templates/launch").then().body("pending", is(true))
                .body("legal.title", is(List.of("Impressum", "Datenschutz")));
        given().when().get("/api/admin/site-templates").then().body("current", is(key));
        given().when().get("/api/admin/settings/site").then().body("name", is("Praxis Mond"));
        given().when().get("/api/admin/settings/design").then().body("font", is(PRACTICE_FONT));
        given().when().get("/api/admin/menus/MAIN").then().body("labels.de", is(List.of("Start", "Leistungen", "Team", "Kontakt")));
        given().when().get("/api/admin/forms").then().body("[0].recipientEmail", is("mond@example.org"))
                .body("[0].definition.consentPageId", not(is((Object) null)));
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        final String homePage = given().when().get("/api/admin/pages/" + homeId).then().extract().asString();
        assertThat(homePage).contains("Anderswo").doesNotContain("Musterstadt");
        given().when().get("/api/admin/addresses").then().body("street", is(List.of("Am Hang 9"))).body("name", is(List.of("Praxis Mond")));

        given().when().delete("/api/admin/site-templates/praxis").then().statusCode(404);
        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        given().when().get("/api/admin/site-templates").then().body("templates.key", not(hasItem(key))).body("current", is((Object) null));
        this.emptied();
    }

    @Test
    void anOwnTemplateCarriesTheWholeFooterWithItsPagesAndPhotosAsTheTemplatesOwn() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Fuß", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        // the collection's templates have no footer of their own: the website gets the one made from the footer menu
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isNull();
        final List<String> legal = given().when().get("/api/admin/site-templates/launch").then().extract().path("legal.id");
        final String team = this.pageIdBySlug("team");
        final String photo = given().multiPart("file", "fuss-bild.png", TestImages.png(TestImages.redBlue(FOOTER_PHOTO_WIDTH, FOOTER_PHOTO_HEIGHT)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        TestSettings.put(SocialService.KEY, SOCIAL_LINKS);
        // the footer online: a text across, a link to a page, one to a page that is gone, one elsewhere, a photo — three columns
        TestSettings.put(FooterJson.PUBLISHED, """
                {"blocks":[{"id":"t","type":"footer-text","data":{"text":{"de":"Für alle da"}},"options":{"span":"row","showName":false}},
                 {"id":"l","type":"footer-links","data":{"links":[{"label":{"de":"Unser Team"},"link":"page:%s"},
                   {"label":{"de":"Weg"},"link":"page:%s"},{"label":{"de":"Verband"},"link":"https://verband.example/","icon":"phone"}]}},
                 {"id":"i","type":"footer-image","data":{"image":"%s","alt":{"de":"Logo"}}}],
                 "legal":{"imprint":"%s","privacy":"%s"},"columns":3}""".formatted(team, UUID.randomUUID(), photo, legal.get(0), legal.get(1)));

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis mit Fußzeile"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final String saved = Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json"));
        assertThat(saved).contains("\"$page:team\"", "\"imprint\" : \"$page:", "\"image\" : \"$media:m").doesNotContain(team, photo, "Weg");
        final String preview = given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200).extract().asString();
        assertThat(preview).contains("Für alle da", "href=\"/team/\"", "https://verband.example/", "Impressum", "Datenschutz");

        this.emptied();
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);

        final JsonPath footer = new JsonPath(TestSettings.get(FooterJson.PUBLISHED));
        assertThat(TestSettings.get(FooterJson.DRAFT)).isEqualTo(TestSettings.get(FooterJson.PUBLISHED));
        assertThat(footer.getList("blocks.type")).containsExactly("footer-text", "footer-links", "footer-image");
        assertThat(footer.getString("blocks[0].options.span")).isEqualTo("row");
        assertThat(footer.getInt("columns")).isEqualTo(FOOTER_COLUMNS);
        assertThat(footer.getList("blocks[1].data.links.label.de")).containsExactly("Unser Team", "Verband");
        assertThat(footer.getString("blocks[1].data.links[0].link")).isEqualTo("page:" + this.pageIdBySlug("team"));
        final List<String> legalNow = given().when().get("/api/admin/site-templates/launch").then().extract().path("legal.id");
        assertThat(footer.getString("legal.imprint")).isEqualTo(legalNow.get(0));
        assertThat(footer.getString("legal.privacy")).isEqualTo(legalNow.get(1));
        final String image = footer.getString("blocks[2].data.image");
        assertThat(image).isNotEqualTo(photo);
        given().when().get("/api/admin/media").then().body("id", hasItem(image));
        assertThat(TestSettings.get(SocialService.KEY)).contains(SOCIAL_PROFILE);

        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        TestSettings.remove(SocialService.KEY);
        TestSettings.remove(FooterJson.DRAFT);
        TestSettings.remove(FooterJson.PUBLISHED);
        this.emptied();
    }

    private String pageIdBySlug(final String slug) {
        final List<Map<String, Object>> pages = given().when().get("/api/admin/pages").then().extract().path("$");
        for (final Map<String, Object> page : pages) {
            final String id = page.get("id").toString();
            final String found = given().when().get("/api/admin/pages/" + id).then().extract().path("translations.de.slug");
            if (slug.equals(found)) {
                return id;
            }
        }
        throw new IllegalStateException("no page " + slug);
    }

    @Test
    void savedTemplateTakesLinksPostsAndMenuDetailsAlongButNotWhatOnlyThisWebsiteHas() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final String contact = this.page("PAGE", "kontakt", "Kontakt", List.of(
                Map.of("type", "donation", "id", "s1", "data", Map.of("holder", "Förderverein Muster", "iban", "DE02120300000000202051"))));
        final String post = this.page("POST", "neue-sprechzeiten", "Neue Sprechzeiten", List.of());
        final String formId = given().contentType(ContentType.JSON).body(Map.of("name", "Kontakt", "recipientEmail", "praxis@example.org",
                        "definition", Map.of("fields", List.of(Map.of("id", "name", "type", "text", "label", Map.of("de", "Name"), "required", true,
                                "hint", Map.of("de", "<p>Mehr dazu unter <a href=\"page:" + contact + "\">Kontakt</a>.</p>")),
                        Map.of("id", "agb", "type", "checkbox", "label", Map.of("de", "Ich akzeptiere die"),
                                "linkPageId", contact, "linkLabel", Map.of("de", "Teilnahmebedingungen"))))))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        final String targetId = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Nord", "recipientEmail", "nord@example.org"))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201).extract().path("id");
        final String home = this.page("PAGE", "start", "Willkommen", List.of(
                Map.of("type", "button", "id", "b1", "data", Map.of("label", Map.of("de", "Zum Kontakt"), "link", "page:" + contact)),
                Map.of("type", "text", "id", "t1", "data", Map.of("text",
                        Map.of("de", "<p>Lesen Sie <a href=\"page:" + post + "\">unsere Neuigkeit</a>.</p>"))),
                Map.of("type", "divider", "id", "d1", "show", "easy", "data", Map.of()),
                Map.of("type", "form", "id", "f1", "data", Map.of("form", formId, "target", targetId))));
        given().contentType(ContentType.JSON).body(Map.of("pageId", home)).when().put("/api/admin/settings/home-page").then().statusCode(200);
        given().contentType(ContentType.JSON).body(List.of(
                        Map.of("labels", Map.of("de", "Start"), "pageId", home),
                        Map.of("labels", Map.of("de", "Online-Termin"), "url", "https://example.org/termine", "level", 1, "icon", "phone"),
                        Map.of("labels", Map.of("de", "Anrufen"), "url", "tel:+4930123456", "button", true)))
                .when().put("/api/admin/menus/MAIN").then().statusCode(200);

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis mit Beitrag"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final String saved = Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json"));
        final JsonPath site = new JsonPath(saved);
        // a link to a page becomes its address — the ids of this website mean nothing elsewhere
        assertThat(saved).doesNotContain("page:", contact, post, targetId);
        assertThat(site.getString("pages.find { it.key == 'start' }.blocks.find { it.type == 'button' }.data.link")).isEqualTo("/kontakt/");
        assertThat(site.getString("pages.find { it.key == 'start' }.blocks.find { it.type == 'text' }.data.text"))
                .contains("href=\"/blog/neue-sprechzeiten/\"");
        assertThat(site.getString("forms[0].definition.steps[0].fields[0].hint")).contains("href=\"/kontakt/\"");
        // the page a checkbox links goes by its key in the template, not by the id of this website
        assertThat(site.getMap("forms[0].links[0]")).isEqualTo(Map.of("field", "agb", "page", "kontakt", "label", "Teilnahmebedingungen"));
        assertThat(site.getMap("forms[0].definition.steps[0].fields[1]")).doesNotContainKeys("linkPageId", "linkLabel");
        // shown before it is applied: the checkbox links the template's page
        given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200)
                .body(containsString("href=\"/kontakt/\"")).body(containsString("Teilnahmebedingungen"));
        assertThat(site.getString("pages.find { it.key == 'post-neue-sprechzeiten' }.type")).isEqualTo("POST");
        // the easy-language view is the website's own; the form's targets are its own addresses
        assertThat(site.getList("pages.find { it.key == 'start' }.blocks.type", String.class)).containsExactly("button", "text", "form");
        assertThat(site.getMap("pages.find { it.key == 'start' }.blocks.find { it.type == 'form' }.data")).doesNotContainKey("target");
        // nobody who takes over the template collects donations for the account of this website
        assertThat(site.getMap("pages.find { it.key == 'kontakt' }.blocks[0].data")).isEqualTo(Map.of("holder", "Förderverein Muster"));
        assertThat(site.getList("menus.MAIN.label", String.class)).containsExactly("Start", "Online-Termin", "Anrufen");
        assertThat(site.getInt("menus.MAIN[1].level")).isEqualTo(1);
        assertThat(site.getString("menus.MAIN[1].icon")).isEqualTo("phone");
        assertThat(site.getString("menus.MAIN[2].url")).isEqualTo("tel:+4930123456");
        assertThat(site.getBoolean("menus.MAIN[2].button")).isTrue();

        // somebody else gets the same: links lead to their pages again
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Mond", "street", "Am Hang 9", "postalCode", "54321",
                "city", "Anderswo", "phone", "040 987654", "email", "mond@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        given().when().get("/api/admin/menus/MAIN").then().body("labels.de", is(List.of("Start", "Online-Termin", "Anrufen")))
                .body("[1].level", is(1)).body("[2].button", is(true));
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        final String homePage = given().when().get("/api/admin/pages/" + homeId).then().extract().asString();
        assertThat(homePage).contains("Zum Kontakt").doesNotContain("\"type\":\"divider\"");
        // the checkbox links the new website's own contact page
        final String newContact = given().when().get("/api/admin/pages").then().extract().path("find { it.translations.de.slug == 'kontakt' }.id");
        given().when().get("/api/admin/forms").then().body("[0].definition.steps[0].fields[1].linkPageId", is(newContact))
                .body("[0].definition.steps[0].fields[1].linkLabel.de", is("Teilnahmebedingungen"));

        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        this.emptied();
    }

    @Test
    void savedTemplateTakesTheComingDatesAlongAsDraftsIntoAnEmptyCalendar() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        this.calendarEmptied();
        final LocalDate today = this.siteClock.today();
        final String category = given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", "Ferien")))
                .when().post(CATEGORIES).then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("startDate", today.plusDays(COMING_IN_DAYS).toString(), "startTime", "18:00",
                        "titles", Map.of("de", "Sommerfest", "en", "Summer party"), "places", Map.of("de", "Schulhof"), "categories", List.of(category),
                        "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201);
        // every week for four weeks, from 17 to 19 o'clock, with a note
        given().contentType(ContentType.JSON).body(Map.of("startDate", today.plusDays(COMING_IN_DAYS).toString(), "startTime", "17:00", "endTime", "19:00",
                        "repeat", Map.of("every", "WEEKLY", "until", today.plusDays(COMING_IN_DAYS + REPEATED_DAYS).toString()),
                        "titles", Map.of("de", "Training"), "notes", Map.of("de", "Turnschuhe mitbringen"), "categories", List.of(), "status", "PUBLISHED",
                        "registration", Map.of("places", PLACES, "personsMax", ONE_PERSON, "daysSelectable", true,
                                "lastDay", today.plusDays(COMING_IN_DAYS - DEADLINE_DAYS_BEFORE).toString())))
                .when().post(EVENTS).then().statusCode(201);
        given().contentType(ContentType.JSON).body(Map.of("startDate", today.minusDays(PAST_DAYS_AGO).toString(), "titles", Map.of("de", "Vorbei"),
                        "categories", List.of(), "status", "PUBLISHED"))
                .when().post(EVENTS).then().statusCode(201);
        this.page("PAGE", "termine", "Termine", List.of(Map.of("type", "events", "id", "e1",
                "data", Map.of("source", "calendar", "categories", List.of(category), "count", "all"))));

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Schule mit Terminen"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final JsonPath site = new JsonPath(Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json")));
        // days counted from today, the category by its key; one text when only in the main language, else one per language (format 14); what is over
        // stays behind
        assertThat(site.getList("calendar.events.title")).containsExactlyInAnyOrder(Map.of("de", "Sommerfest", "en", "Summer party"), "Training");
        assertThat(site.getString("calendar.events.find { it.title == 'Training' }.repeat.until")).isEqualTo("$date:+" + (COMING_IN_DAYS + REPEATED_DAYS));
        assertThat(site.getString("calendar.events.find { it.title == 'Training' }.to")).isEqualTo("19:00");
        assertThat(site.getInt("calendar.events.find { it.title == 'Training' }.registration.places")).isEqualTo(PLACES);
        assertThat(site.getString("calendar.events.find { it.title == 'Training' }.registration.lastDay"))
                .isEqualTo("$date:+" + (COMING_IN_DAYS - DEADLINE_DAYS_BEFORE));
        assertThat(site.getString("calendar.events.find { it.title.de == 'Sommerfest' }.date")).isEqualTo("$date:+" + COMING_IN_DAYS);
        assertThat(site.getList("calendar.events.find { it.title.de == 'Sommerfest' }.categories", String.class)).containsExactly("c1");
        assertThat(site.getString("calendar.categories[0].name")).isEqualTo("Ferien");
        assertThat(site.getList("pages[0].blocks[0].data.categories", String.class)).containsExactly("$category:c1");
        given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200).body(containsString("Sommerfest"));

        // somebody else gets the dates as drafts in their own category; going online puts them online
        this.emptied();
        this.calendarEmptied();
        final Map<String, String> basics = Map.of("name", "Schule am Hang", "street", "Am Hang 9", "postalCode", "54321",
                "city", "Anderswo", "phone", "040 987654", "email", "schule@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        final String newCategory = given().when().get(CATEGORIES).then().statusCode(200).body("names.de", is(List.of("Ferien"))).extract().path("[0].id");
        given().when().get(EVENTS).then().statusCode(200).body("status", is(List.of("DRAFT", "DRAFT")))
                .body("find { it.titles.de == 'Sommerfest' }.startDate", is(today.plusDays(COMING_IN_DAYS).toString()))
                .body("find { it.titles.de == 'Sommerfest' }.categories", is(List.of(newCategory)))
                .body("find { it.titles.de == 'Sommerfest' }.titles.en", is("Summer party"))
                .body("find { it.titles.de == 'Training' }.repeat.every", is("WEEKLY")).body("find { it.titles.de == 'Training' }.notes.de", is("Turnschuhe mitbringen"))
                .body("find { it.titles.de == 'Training' }.registration.places", is(PLACES))
                .body("find { it.titles.de == 'Training' }.registration.lastDay", is(today.plusDays(COMING_IN_DAYS - DEADLINE_DAYS_BEFORE).toString()));
        final String pageId = given().when().get("/api/admin/pages").then().extract().path("[0].id");
        given().when().get("/api/admin/pages/" + pageId).then().body("content.blocks[0].data.categories", is(List.of(newCategory)));
        given().when().post("/api/admin/site-templates/launch").then().statusCode(200);
        given().when().get(EVENTS).then().body("status", is(List.of("PUBLISHED", "PUBLISHED")));

        // a calendar with dates keeps them among themselves (a new version of the website shares it): the block names no category, it shows all
        this.emptied();
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        given().when().get(EVENTS).then().body("size()", is(2));
        final String again = given().when().get("/api/admin/pages").then().extract().path("[0].id");
        given().when().get("/api/admin/pages/" + again).then().body("content.blocks[0].data.categories", nullValue());

        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        this.emptied();
        this.calendarEmptied();
    }

    @Test
    void savedTemplateTakesTheNotesAlongAsDraftsOntoAnEmptyPinboard() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        this.pinboardEmptied();
        final LocalDate today = this.siteClock.today();
        this.page("PAGE", "kontakt", "Kontakt", List.of(Map.of("type", "pinboard", "id", "p1", "data", Map.of("shown", "all"))));
        final String contact = given().when().get("/api/admin/pages").then().extract().path("[0].id");
        final String image = given().multiPart("file", "pullover.png", TestImages.png(TestImages.redBlue(NOTE_IMAGE_SIZE, NOTE_IMAGE_SIZE))).when().post("/api/admin/media")
                .then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("visibleUntil", today.plusDays(COMING_IN_DAYS).toString(), "status", "PUBLISHED", "imageId", image,
                        "texts", Map.of("de", Map.of("title", "Pullover gefunden", "text", "Blau."), "en", Map.of("title", "Jumper found", "text", "Blue."))))
                .when().post(NOTES).then().statusCode(201);
        given().contentType(ContentType.JSON).body(Map.of("visibleUntil", today.toString(), "status", "PUBLISHED", "link", "page:" + contact,
                        "texts", Map.of("de", Map.of("title", "Helfer gesucht", "text", "Für das Fest."))))
                .when().post(NOTES).then().statusCode(201);

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Schule mit Pinnwand"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final JsonPath site = new JsonPath(Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json")));
        // the newest first; the last day counted from today, today itself too
        assertThat(site.getString("pinboard[0].until")).isEqualTo("$date:+0");
        assertThat(site.getString("pinboard[1].until")).isEqualTo("$date:+" + COMING_IN_DAYS);
        // a page by its address, as the links of blocks: its id is of this website only
        assertThat(site.getString("pinboard[0].link")).isEqualTo("/kontakt/");
        final String pinboard = new String(given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200)
                .extract().asByteArray(), StandardCharsets.UTF_8);
        assertThat(pinboard).containsSubsequence("Helfer gesucht", "Pullover gefunden");

        // somebody else gets them as drafts in the same order, with the picture and the link to the page; going online puts them online
        this.emptied();
        this.pinboardEmptied();
        final Map<String, String> basics = Map.of("name", "Schule am Hang", "street", "Am Hang 9", "postalCode", "54321",
                "city", "Anderswo", "phone", "040 987654", "email", "schule@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        given().when().get(NOTES).then().statusCode(200).body("status", is(List.of("DRAFT", "DRAFT")))
                .body("texts.de.title", is(List.of("Helfer gesucht", "Pullover gefunden"))).body("[1].texts.en.text", is("Blue."))
                .body("[0].visibleUntil", is(today.toString())).body("[0].link", is("/kontakt/")).body("[0].imageId", nullValue())
                .body("[1].imageId", notNullValue());
        given().when().post("/api/admin/site-templates/launch").then().statusCode(200);
        given().when().get(NOTES).then().body("status", is(List.of("PUBLISHED", "PUBLISHED")));

        // a pinboard with notes keeps them among themselves
        this.emptied();
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        given().when().get(NOTES).then().body("size()", is(2));

        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        this.emptied();
        this.pinboardEmptied();
    }

    private void pinboardEmptied() {
        final List<String> notes = given().when().get(NOTES).then().extract().path("id");
        notes.forEach(id -> given().when().delete(NOTES + id).then().statusCode(204));
    }

    /** No date and no category left. */
    private void calendarEmptied() {
        final List<String> events = given().when().get(EVENTS).then().extract().path("id");
        events.forEach(id -> given().when().delete(EVENTS + id).then().statusCode(204));
        final List<String> categories = given().when().get(CATEGORIES).then().extract().path("id");
        categories.forEach(id -> given().when().delete(CATEGORIES + id).then().statusCode(204));
    }

    @Test
    void aDamagedOwnTemplateIsLeftOutAndTheOthersStayUsable() throws IOException {
        final java.nio.file.Path broken = this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/019a0000-0000-7000-8000-000000000000");
        Files.createDirectories(broken);
        Files.writeString(broken.resolve("site.json"), "{kaputt");
        try {
            given().when().get("/api/admin/site-templates").then().statusCode(200)
                    .body("templates.key", hasItem("praxis")).body("templates.key", not(hasItem(broken.getFileName().toString())));
        } finally {
            Files.delete(broken.resolve("site.json"));
            Files.delete(broken);
        }
    }

    private String page(final String type, final String slug, final String title, final List<?> blocks) {
        final Map<String, Object> translation = Map.of("slug", slug, "title", title);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", type, "translations", Map.of("de", translation), "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    @Test
    void anotherAddressGoesAlongWithTheTemplateTheMainOneComesFromTheBasics() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        final String branch = given().contentType(ContentType.JSON).body(Map.of("name", "Zweigpraxis Nord", "street", "Nordring 7", "city", "Musterstadt"))
                .when().post("/api/admin/addresses").then().statusCode(201).body("main", is(false)).extract().path("id");
        this.page("PAGE", "zweigpraxis", "Zweigpraxis", List.of(Map.of("type", "contact-box", "id", "z1", "data", Map.of("address", branch))));
        given().when().get("/api/admin/addresses").then().body("find { it.id == '" + branch + "' }.pages.size()", is(1));
        // the social media links go along with an own template (ticket #28) — not when it is passed on as a ZIP
        TestSettings.put(SocialService.KEY, SOCIAL_LINKS);

        final String key = given().contentType(ContentType.JSON).body(Map.of("name", "Zwei Standorte"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final JsonPath site = new JsonPath(Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + key + "/site.json")));
        // the branch by its key, its city that of the main address again its [[…]]
        assertThat(site.getMap("addresses[0]")).isEqualTo(Map.of("key", "a1", "name", "Zweigpraxis Nord", "street", "Nordring 7", "city", "[[Ort]]"));
        assertThat(site.getString("pages.find { it.key == 'zweigpraxis' }.blocks[0].data.address")).isEqualTo("$address:a1");
        assertThat(site.getMap("pages.find { it.key == 'kontakt' }.blocks[0].data")).doesNotContainKey("address");
        assertThat(site.getList("social")).isEqualTo(List.of(Map.of("platform", "instagram", "url", SOCIAL_PROFILE)));
        given().when().get("/api/admin/site-templates/" + key + "/preview?path=/zweigpraxis/").then().statusCode(200)
                .body(containsString("Zweigpraxis Nord")).body(containsString("Nordring 7"));
        // passed on as a ZIP: the branch is the neutral example too — and it comes in again, checked
        final byte[] zip = given().when().get("/api/admin/site-templates/" + key + "/download").then().statusCode(200).extract().asByteArray();
        final Map<String, byte[]> entries = this.unzipped(zip);
        final String passedOn = new String(entries.get("site.json"), StandardCharsets.UTF_8);
        assertThat(new JsonPath(passedOn).getString("addresses[0].name")).isEqualTo("Muster GmbH");
        assertThat(passedOn).doesNotContain("Zweigpraxis Nord", "Nordring 7", SOCIAL_PROFILE, "\"social\"");
        final String uploaded = this.uploaded(zip).statusCode(200).extract().path("key");
        given().when().delete("/api/admin/site-templates/" + uploaded).then().statusCode(204);
        for (final String broken : List.of(passedOn.replace("\"key\" : \"a1\"", "\"key\" : \"A 1\""),
                // the first one is the branch's: the addresses come before the example
                passedOn.replaceFirst("\"Muster GmbH\"", "\"<b>Muster</b>\""))) {
            final Map<String, byte[]> changed = new java.util.HashMap<>(entries);
            changed.put("site.json", broken.getBytes(StandardCharsets.UTF_8));
            this.uploaded(this.zipped(changed)).statusCode(400).body("code", is("siteTemplate.badZip"));
        }

        this.emptied();
        final Map<String, String> other = Map.of("name", "Praxis Mond", "street", "Am Hang 9", "postalCode", "54321",
                "city", "Anderswo", "phone", "040 987654", "email", "mond@example.org");
        TestSettings.remove(SocialService.KEY);
        given().contentType(ContentType.JSON).body(other).when().post("/api/admin/site-templates/" + key + "/apply").then().statusCode(200);
        assertThat(new JsonPath(TestSettings.get(SocialService.KEY)).getList("list.url")).isEqualTo(List.of(SOCIAL_PROFILE));
        final JsonPath addresses = new JsonPath(given().when().get("/api/admin/addresses").then().statusCode(200).extract().asString());
        assertThat(addresses.getList("name", String.class)).containsExactly("Praxis Mond", "Zweigpraxis Nord");
        assertThat(addresses.getString("[1].city")).isEqualTo("Anderswo");
        final String made = addresses.getString("[1].id");
        assertThat(addresses.getList("[1].pages", String.class)).hasSize(1);
        final String page = given().when().get("/api/admin/pages/" + addresses.getList("[1].pages", String.class).getFirst()).then().extract().asString();
        assertThat(page).contains(made);

        TestSettings.remove(SocialService.KEY);
        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        this.emptied();
    }

    @Test
    @SuppressWarnings("unchecked")
    void openingAnotherTemplateKeepsTheWebsiteFirst() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        final String own = given().contentType(ContentType.JSON).body(Map.of("name", "Meine Praxis"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");

        // worked on after saving: the start page gets another title
        final String homeId = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        final JsonPath home = new JsonPath(given().when().get("/api/admin/pages/" + homeId).then().extract().asString());
        final Map<String, Object> translations = home.getMap("translations");
        ((Map<String, Object>) translations.get("de")).put("title", "Willkommen geändert");
        given().contentType(ContentType.JSON)
                .body(Map.of("translations", translations, "content", home.get("content"), "version", home.getInt("version")))
                .when().put("/api/admin/pages/" + homeId).then().statusCode(200);

        // another template opened: the change went into the website's own template first
        given().contentType(ContentType.JSON).body(Map.of()).when().post("/api/admin/site-templates/handwerk/edit")
                .then().statusCode(200).body("kept", is(own));
        assertThat(Files.readString(this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + own + "/site.json")))
                .contains("Willkommen geändert");
        // written over by opening another one: the log says so, as when it is updated by hand
        this.logged("Meine Praxis", own, "UPDATED");
        given().when().get("/api/admin/settings/site").then().body("name", is("Elektro Meyer"));
        given().when().get("/api/admin/site-templates").then().body("current", is((Object) null));

        // a website from a built-in template belongs to none: it is kept as a new one, which needs a name
        given().contentType(ContentType.JSON).body(Map.of()).when().post("/api/admin/site-templates/" + own + "/edit")
                .then().statusCode(400).body("code", is("siteTemplate.backupNameMissing"));
        final String backup = given().contentType(ContentType.JSON).body(Map.of("backupName", "Sicherung"))
                .when().post("/api/admin/site-templates/" + own + "/edit").then().statusCode(200).extract().path("kept");
        this.logged("Sicherung", backup, "CREATED");
        // the own template as it was saved, with its example basics — and the website belongs to it again
        given().when().get("/api/admin/settings/site").then().body("name", is("Praxis Dr. Sonne"));
        given().when().get("/api/admin/site-templates").then().body("current", is(own));
        final String homeAgain = given().when().get("/api/admin/settings/home-page").then().extract().path("pageId");
        given().when().get("/api/admin/pages/" + homeAgain).then().body("translations.de.title", is("Willkommen geändert"));

        given().when().delete("/api/admin/site-templates/" + own).then().statusCode(204);
        given().when().delete("/api/admin/site-templates/" + backup).then().statusCode(204);
        this.emptied();
    }

    /** The log has exactly one entry of this action about the template. */
    private void logged(final String name, final String key, final String action) {
        final List<String> actions = given().queryParam("q", name).when().get("/api/admin/audit").then().statusCode(200)
                .extract().jsonPath().param("key", key).getList("findAll { it.entityId == key }.action");
        assertThat(actions).containsOnlyOnce(action);
    }

    /** A template can be damaged on the server after it was checked: its last page fails, when everything before it is already made. */
    @Test
    void aFaultyTemplateOpenedLeavesTheWebsiteAsItWas() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        final Map<String, String> basics = Map.of("name", "Praxis Dr. Sonne", "street", "Lindenweg 3", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "praxis@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        final String faulty = given().contentType(ContentType.JSON).body(Map.of("name", "Kaputte Vorlage"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final java.nio.file.Path file = this.mediaConfig.dir().toAbsolutePath().resolve("site-templates/" + faulty + "/site.json");
        final ObjectNode site = (ObjectNode) JSON.readTree(Files.readString(file));
        final ArrayNode templatePages = (ArrayNode) site.get("pages");
        ((ObjectNode) templatePages.get(templatePages.size() - 1)).put("template", "gibtesnicht");
        // the website belongs to the collection again: opening the faulty one does not bring that up to date first
        this.emptied();
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        Files.writeString(file, JSON.writeValueAsString(site));

        final List<String> state = List.of("/api/admin/pages", "/api/admin/forms", "/api/admin/menus/MAIN", "/api/admin/settings/home-page",
                "/api/admin/settings/site", "/api/admin/addresses");
        final List<String> before = state.stream().map(this::answer).toList();
        given().contentType(ContentType.JSON).body(Map.of("backupName", "Sicherung davor"))
                .when().post("/api/admin/site-templates/" + faulty + "/edit").then().statusCode(400).body("code", is("page.templateNotFound"));
        assertThat(state.stream().map(this::answer).toList()).isEqualTo(before);

        final String backup = given().when().get("/api/admin/site-templates").then().extract().path("templates.find { it.name == 'Sicherung davor' }.key");
        List.of(faulty, backup).forEach(key -> given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204));
        this.emptied();
    }

    private String answer(final String path) {
        return given().when().get(path).then().statusCode(200).extract().asString();
    }

    @Test
    void templateGoesAsZipToAnotherCayuAndOnlyWhatIsCheckedComesIn() throws IOException {
        TestSettings.siteWithLanguages();
        this.emptied();
        // a built-in template takes the name the admin gives it along
        final byte[] zip = given().queryParam("name", "Arzt- und Therapiepraxis").when().get("/api/admin/site-templates/praxis/download")
                .then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", containsString("cayu-vorlage-arzt-und-therapiepraxis.zip")).extract().asByteArray();
        final Map<String, byte[]> entries = this.unzipped(zip);
        assertThat(entries).containsKeys("site.json", "hero-sprechstunde.jpg", "LIZENZEN.md");
        assertThat(new String(entries.get("site.json"), StandardCharsets.UTF_8)).contains("\"version\" : " + TemplateFormat.VERSION, "Arzt- und Therapiepraxis");

        final String key = this.uploaded(zip).statusCode(200).body("own", is(true)).body("name", is("Arzt- und Therapiepraxis"))
                .extract().path("key");
        given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200)
                .body(containsString("Praxis Dr. Sonne"));

        // passed on, an own template does not carry the details of the website it was made of
        final Map<String, String> basics = Map.of("name", "Praxis Echt", "street", "Echtweg 5", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123456", "email", "echt@example.org");
        given().contentType(ContentType.JSON).body(basics).when().post("/api/admin/site-templates/praxis/apply").then().statusCode(200);
        final String own = given().contentType(ContentType.JSON).body(Map.of("name", "Echte Praxis"))
                .when().post("/api/admin/site-templates").then().statusCode(200).extract().path("key");
        final byte[] ownZip = given().when().get("/api/admin/site-templates/" + own + "/download").then().statusCode(200)
                .extract().asByteArray();
        assertThat(new String(this.unzipped(ownZip).get("site.json"), StandardCharsets.UTF_8))
                .doesNotContain("Praxis Echt", "Echtweg 5", "echt@example.org").contains("Muster GmbH");

        // only what is checked comes in
        this.uploaded(this.zipped(Map.of("site.json", "{}".getBytes(StandardCharsets.UTF_8), "run.sh", new byte[]{1})))
                .statusCode(400).body("code", is("siteTemplate.badZip"));
        this.uploaded(this.zipped(Map.of("site.json", "{\"format\": \"cayu-site-template\", \"version\": 99}".getBytes(StandardCharsets.UTF_8))))
                .statusCode(400).body("code", is("siteTemplate.newerFormat"));
        this.uploaded("kein zip".getBytes(StandardCharsets.UTF_8)).statusCode(400).body("code", is("siteTemplate.badZip"));
        final String site = new String(entries.get("site.json"), StandardCharsets.UTF_8);
        final String evilMenu = site.replaceFirst("\"page\" : \"start\"", "\"url\" : \"javascript:alert(1)\"");
        final Map<String, byte[]> evil = new java.util.HashMap<>(entries);
        evil.put("site.json", evilMenu.getBytes(StandardCharsets.UTF_8));
        this.uploaded(this.zipped(evil)).statusCode(400).body("code", is("siteTemplate.badZip"));
        // the menu: a level it does not have, a label longer than an entry may have — at the limit both are taken
        final int deepest = MenuItemDto.DEEPEST;
        this.uploaded(this.withMenuEntry(entries, deepest + 1, "Tief")).statusCode(400).body("code", is("siteTemplate.badZip"));
        this.uploaded(this.withMenuEntry(entries, -1, "Hoch")).statusCode(400).body("code", is("siteTemplate.badZip"));
        this.uploaded(this.withMenuEntry(entries, 0, "x".repeat(MenuItemDto.MAX_LABEL + 1))).statusCode(400).body("code", is("siteTemplate.badZip"));
        final String longest = this.uploaded(this.withMenuEntry(entries, deepest, "x".repeat(MenuItemDto.MAX_LABEL))).statusCode(200).extract().path("key");
        given().when().delete("/api/admin/site-templates/" + longest).then().statusCode(204);
        final Map<String, byte[]> notAPhoto = new java.util.HashMap<>(entries);
        notAPhoto.put("hero-sprechstunde.jpg", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        this.uploaded(this.zipped(notAPhoto)).statusCode(400);

        given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        given().when().delete("/api/admin/site-templates/" + own).then().statusCode(204);
        this.emptied();
    }

    /** The template with this level and label for the last entry of its main menu. */
    private byte[] withMenuEntry(final Map<String, byte[]> entries, final int level, final String label) throws IOException {
        final ObjectNode site = (ObjectNode) JSON.readTree(entries.get("site.json"));
        final ArrayNode menu = (ArrayNode) site.path("menus").path("MAIN");
        ((ObjectNode) menu.get(menu.size() - 1)).put("level", level).put("label", label);
        final Map<String, byte[]> changed = new java.util.HashMap<>(entries);
        changed.put("site.json", JSON.writeValueAsBytes(site));
        return this.zipped(changed);
    }

    private io.restassured.response.ValidatableResponse uploaded(final byte[] zip) {
        return given().multiPart("file", "vorlage.zip", zip, "application/zip")
                .when().post("/api/admin/site-templates/import").then();
    }

    private Map<String, byte[]> unzipped(final byte[] zip) throws IOException {
        final Map<String, byte[]> entries = new java.util.LinkedHashMap<>();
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
