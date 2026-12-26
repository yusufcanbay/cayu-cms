package de.cayu.cms.core.footer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

/**
 * Editing the footer (ticket #45): only admins; a save is a draft checked against the components of the footer and their limits, the first one
 * keeps the footer online as it was; publishing puts the draft online — refused while legal notice or privacy policy is missing or not online.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
class FooterAdminResourceTest {

    private static final String FOOTER = "/api/admin/footer";
    private static final String PUBLISH = FOOTER + "/publish";
    private static final String PAGES = "/api/admin/pages";
    /** The most blocks a footer takes (FooterService.MAX_BLOCKS): a footer is a few columns, not a second page. */
    private static final int MAX_BLOCKS = 12;
    /** A profile the platforms know (SocialPlatforms): accepted as a social media link. */
    private static final String PROFILE = "https://www.instagram.com/praxis.muster";
    /** The components of the footer (components/footer/index.json): text, contact, hours, links, social media, image, button. */
    private static final int FOOTER_COMPONENTS = 7;

    @Inject
    SiteConfig siteConfig;

    private final List<String> pages = new ArrayList<>();

    @BeforeEach
    void withoutFooter() {
        TestSettings.siteWithLanguages();
        TestSettings.remove(FooterJson.DRAFT);
        TestSettings.remove(FooterJson.PUBLISHED);
        TestSettings.remove(SocialService.KEY);
    }

    @AfterEach
    void giveBack() {
        TestSettings.remove(FooterJson.DRAFT);
        TestSettings.remove(FooterJson.PUBLISHED);
        TestSettings.remove(SocialService.KEY);
        this.pages.forEach(id -> given().when().delete(PAGES + "/" + id).then().statusCode(204));
        this.pages.clear();
    }

    @Test
    void withoutADraftTheFooterOfTheWebsiteIsShownUnchanged() {
        // the footer made from the footer menu, as before the footer became blocks
        given().when().get(FOOTER).then().statusCode(200)
                .body("changed", equalTo(false))
                .body("footer.blocks.type", hasItem(FooterJson.TYPE_LINKS));
    }

    @Test
    void theFirstSaveKeepsTheFooterOnlineAsItWas() {
        final String before = TestSettings.get(FooterJson.PUBLISHED);
        assertThat(before).isNull();

        this.save(List.of(this.text("Neu")), Map.of()).statusCode(200).body("changed", equalTo(true));

        // online: the footer made from before, not the draft
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).doesNotContain("Neu");
        assertThat(TestSettings.get(FooterJson.DRAFT)).contains("Neu");
        // a second save leaves what is online alone
        final String online = TestSettings.get(FooterJson.PUBLISHED);
        this.save(List.of(this.text("Noch neuer")), Map.of()).statusCode(200);
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isEqualTo(online);
        given().when().get(FOOTER).then().statusCode(200).body("changed", equalTo(true)).body("footer.blocks", hasSize(1));
    }

    @Test
    void refusesWhatIsNoFooter() {
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "other", 1)).when().put(FOOTER).then().statusCode(400)
                .body("code", equalTo("footer.invalid"));
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of("imprint", "keine-id"))).when().put(FOOTER).then()
                .statusCode(400).body("code", equalTo("footer.invalid"));
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of("contact", "x"))).when().put(FOOTER).then()
                .statusCode(400).body("code", equalTo("footer.invalid"));
        // a component of a page is no component of the footer
        this.save(List.of(Map.of("id", "h", "type", "heading", "data", Map.of())), Map.of()).statusCode(400).body("code", equalTo("block.unknownType"));
    }

    @Test
    void refusesALegalPageThatDoesNotExist() {
        this.save(List.of(), Map.of(FooterJson.IMPRINT, UUID.randomUUID().toString())).statusCode(400).body("code", equalTo("footer.legalPageUnknown"));
    }

    @Test
    void takesAtMostTwelveBlocks() {
        this.save(this.texts(MAX_BLOCKS), Map.of()).statusCode(200);
        this.save(this.texts(MAX_BLOCKS + 1), Map.of()).statusCode(400).body("code", equalTo("page.content.invalid"));
    }

    @Test
    void takesAtMostAsManyLinksAsTheFooterMenu() {
        this.save(List.of(this.links(MenuService.MAX_FOOTER_ITEMS)), Map.of()).statusCode(200);
        this.save(List.of(this.links(MenuService.MAX_FOOTER_ITEMS + 1)), Map.of()).statusCode(400);
    }

    @Test
    void theSocialMediaBlockOnlySaysWhereTheProfilesOfTheWebsiteStand() {
        // the profiles are kept once, in the settings: the block has none of its own
        this.save(List.of(Map.of("id", "s", "type", FooterJson.TYPE_SOCIAL)), Map.of()).statusCode(200);
        this.save(List.of(Map.of("id", "s", "type", FooterJson.TYPE_SOCIAL, "data", Map.of("links", List.of(Map.of("url", PROFILE))))), Map.of())
                .statusCode(400).body("code", equalTo("block.unknownField"));
    }

    @Test
    void theProfilesOfTheDraftTakeAtMostTwentyKnownWebAddresses() {
        this.saveSocial(Collections.nCopies(SocialLinks.MAX_LINKS, this.profile(PROFILE))).statusCode(200);
        this.saveSocial(Collections.nCopies(SocialLinks.MAX_LINKS + 1, this.profile(PROFILE))).statusCode(400).body("code", equalTo("social.tooMany"));
        this.saveSocial(List.of(Map.of("platform", "myspace", "url", PROFILE))).statusCode(400).body("code", equalTo("social.unknownPlatform"));
        this.saveSocial(List.of(this.profile("javascript:alert(1)"))).statusCode(400).body("code", equalTo("social.badUrl"));
        this.saveSocial(List.of(Map.of("platform", "instagram", "url", PROFILE, "other", "x"))).statusCode(400).body("code", equalTo("footer.invalid"));
    }

    @Test
    void theProfilesOfTheDraftGoOnlineOnlyWithTheFooter() throws IOException {
        final String imprint = this.page("fuss-profil-impressum", true);
        final String privacy = this.page("fuss-profil-datenschutz", true);
        // without profiles of its own the draft has those online
        given().when().get(FOOTER).then().statusCode(200).body("footer.social", hasSize(0));

        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(Map.of("id", "s", "type", FooterJson.TYPE_SOCIAL)),
                        "legal", Map.of(FooterJson.IMPRINT, imprint, FooterJson.PRIVACY, privacy), "social", List.of(this.profile(PROFILE))))
                .when().put(FOOTER).then().statusCode(200).body("changed", equalTo(true)).body("footer.social[0].url", equalTo(PROFILE));

        // the editor preview shows the profile, the website not yet
        final String preview = given().queryParam("view", "de").when().get(PAGES + "/" + imprint + "/preview").then().statusCode(200).extract().asString();
        assertThat(preview).contains(PROFILE);
        assertThat(TestSettings.get(SocialService.KEY)).isNull();

        given().when().post(PUBLISH).then().statusCode(200).body("changed", equalTo(false));

        assertThat(TestSettings.get(SocialService.KEY)).contains(PROFILE);
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/fuss-profil-impressum/index.html"));
        assertThat(html).contains("href=\"" + PROFILE + "\"");
    }

    @Test
    void theDraftIsComparedWithTheProfilesTheWebsiteShows() {
        final Map<String, Object> without = Map.of("blocks", List.of(), "legal", Map.of());
        // a published footer keeps a copy of its draft's profiles; the website shows those of the setting, here none
        TestSettings.put(FooterJson.PUBLISHED, """
                {"blocks": [], "legal": {}, "social": [{"platform": "instagram", "url": "%s"}]}""".formatted(PROFILE));
        given().contentType(ContentType.JSON).body(without).when().put(FOOTER).then().statusCode(200).body("changed", equalTo(false));
        this.saveSocial(List.of(this.profile(PROFILE))).statusCode(200).body("changed", equalTo(true));
    }

    @Test
    void theProfilesOnlineArePutBackWithTheFooterOnlyWhereTheyAreGiven() {
        final String stored = FOOTER + "/stored";
        given().contentType(ContentType.JSON).body(Map.of("social", List.of(this.profile(PROFILE)))).when().put(stored).then().statusCode(200)
                .body("social[0].url", equalTo(PROFILE));
        // not given: they stay
        given().contentType(ContentType.JSON).body(Map.of()).when().put(stored).then().statusCode(200).body("social[0].url", equalTo(PROFILE));
        given().contentType(ContentType.JSON).body(Map.of("social", List.of(this.profile("javascript:alert(1)")))).when().put(stored).then()
                .statusCode(400).body("code", equalTo("social.badUrl"));
        given().contentType(ContentType.JSON).body(Map.of("social", List.of())).when().put(stored).then().statusCode(200).body("social", hasSize(0));
    }

    @Test
    void everyBlockIsAColumnOrAFullWidthRow() {
        this.save(List.of(this.spanned(FooterJson.SPAN_ROW)), Map.of()).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).contains("\"span\":\"row\"");
        this.save(List.of(this.spanned(FooterJson.SPAN_COLUMN)), Map.of()).statusCode(200);
        this.save(List.of(this.spanned("wide")), Map.of()).statusCode(400);
    }

    @Test
    void publishingIsRefusedWithoutLegalNoticeAndPrivacyPolicyOnline() {
        final String imprint = this.page("fuss-impressum", true);
        final String privacy = this.page("fuss-datenschutz", false);

        this.save(List.of(this.text("Neu")), Map.of(FooterJson.IMPRINT, imprint)).statusCode(200);
        given().when().post(PUBLISH).then().statusCode(409).body("code", equalTo("footer.legalMissing"));

        this.save(List.of(this.text("Neu")), Map.of(FooterJson.IMPRINT, imprint, FooterJson.PRIVACY, privacy)).statusCode(200);
        given().when().post(PUBLISH).then().statusCode(409).body("code", equalTo("footer.legalNotOnline"));
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).doesNotContain("Neu");
    }

    @Test
    void publishingPutsTheDraftOnlineAndBuildsTheWebsite() throws IOException {
        final String imprint = this.page("fuss-online-impressum", true);
        final String privacy = this.page("fuss-online-datenschutz", true);
        this.save(List.of(this.text("Für alle da")), Map.of(FooterJson.IMPRINT, imprint, FooterJson.PRIVACY, privacy)).statusCode(200);

        given().when().post(PUBLISH).then().statusCode(200).body("changed", equalTo(false));

        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isEqualTo(TestSettings.get(FooterJson.DRAFT));
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/fuss-online-impressum/index.html"));
        assertThat(html).contains("Für alle da").contains("href=\"/fuss-online-datenschutz/\"").doesNotContain("data-cayu");
        given().when().get(FOOTER).then().statusCode(200).body("changed", equalTo(false));
        // nothing new: publishing again changes nothing
        given().when().post(PUBLISH).then().statusCode(200).body("changed", equalTo(false));
    }

    @Test
    void withAPagePublishedRightAfterThePublishingLeavesTheBuildToIt() throws IOException {
        final String imprint = this.page("fuss-spaeter-impressum", true);
        final String privacy = this.page("fuss-spaeter-datenschutz", true);
        this.save(List.of(this.text("Erst mit der Seite")), Map.of(FooterJson.IMPRINT, imprint, FooterJson.PRIVACY, privacy)).statusCode(200);

        given().queryParam("build", false).when().post(PUBLISH).then().statusCode(200);

        assertThat(TestSettings.get(FooterJson.PUBLISHED)).contains("Erst mit der Seite");
        final Path page = this.siteConfig.dir().toAbsolutePath().resolve("current/fuss-spaeter-impressum/index.html");
        assertThat(Files.readString(page)).doesNotContain("Erst mit der Seite");
        // the page published next builds the website once, with the new footer
        given().when().post(PAGES + "/" + imprint + "/publish").then().statusCode(200);
        assertThat(Files.readString(page)).contains("Erst mit der Seite");
    }

    @Test
    void takesAsManyColumnsAsFitOrOneToFour() {
        this.saveColumns(FooterColumns.AUTO).statusCode(200);
        // as many as fit is stored by leaving it out: a footer saved unchanged stays the one made before
        assertThat(TestSettings.get(FooterJson.DRAFT)).doesNotContain(FooterJson.COLUMNS);
        this.saveColumns(FooterColumns.MAX).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).contains("\"columns\":" + FooterColumns.MAX);
        this.saveColumns(1).statusCode(200);
        this.saveColumns(FooterColumns.MAX + 1).statusCode(400).body("code", equalTo("footer.invalid"));
        this.saveColumns(0).statusCode(400).body("code", equalTo("footer.invalid"));
        this.saveColumns("drei").statusCode(400).body("code", equalTo("footer.invalid"));
    }

    @Test
    void aDarkOrBlackFooterGoesOnlineWithTheFooterAndLightIsLeftOut() throws IOException {
        final String imprint = this.page("fuss-dunkel-impressum", true);
        final String privacy = this.page("fuss-dunkel-datenschutz", true);
        final Map<String, String> legal = Map.of(FooterJson.IMPRINT, imprint, FooterJson.PRIVACY, privacy);
        this.saveTone(legal, FooterTone.DARK.key()).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).contains("\"tone\":\"dark\"");
        final Path page = this.siteConfig.dir().toAbsolutePath().resolve("current/fuss-dunkel-impressum/index.html");
        // a draft: the website stays light until the footer is published
        assertThat(Files.readString(page)).doesNotContain("cayu-footer--dark");
        given().when().post(PUBLISH).then().statusCode(200);
        assertThat(Files.readString(page)).contains("cayu-footer--dark");
        // light is stored by leaving it out: a footer saved unchanged stays the one made before
        this.saveTone(legal, FooterTone.LIGHT.key()).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).doesNotContain(FooterJson.TONE);
        given().when().post(PUBLISH).then().statusCode(200);
        assertThat(Files.readString(page)).doesNotContain("cayu-footer--dark");
        // black: pure black, a modifier of its own
        this.saveTone(legal, FooterTone.BLACK.key()).statusCode(200);
        given().when().post(PUBLISH).then().statusCode(200);
        assertThat(Files.readString(page)).contains("<footer class=\"cayu-footer cayu-footer--black\">");
        this.saveTone(legal, "grau").statusCode(400).body("code", equalTo("footer.invalid"));
    }

    @Test
    void thePreviewMarksTheBlocksOfTheFooterAndThePlaceForANewOne() {
        final String page = this.page("fuss-vorschau", false);
        this.save(List.of(this.text("Vorschau")), Map.of()).statusCode(200);

        final String preview = given().queryParam("view", "de").when().get(PAGES + "/" + page + "/preview").then().statusCode(200).extract().asString();

        assertThat(preview).contains("data-cayu-block=\"t0\"").contains("data-cayu-footer").contains("data-cayu-footer-add").contains("Vorschau")
                .doesNotContain("data-cayu-site=\"footerText\"");
    }

    @Test
    @TestSecurity(user = "test-editor", roles = Role.EDITOR_NAME)
    void editorsMayNotEditTheFooter() {
        given().when().get(FOOTER).then().statusCode(403);
        this.save(List.of(), Map.of()).statusCode(403);
        given().when().post(PUBLISH).then().statusCode(403);
        given().when().get("/api/admin/components/footer").then().statusCode(403);
    }

    @Test
    void theStoredFootersAreReadAndPutBackExactly() {
        final String stored = FOOTER + "/stored";
        // never saved: both null — put back like that, nothing stays stored
        given().when().get(stored).then().statusCode(200).body("draft", equalTo(null)).body("published", equalTo(null));
        this.save(List.of(this.text("Entwurf")), Map.of()).statusCode(200);
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isNotNull();

        final Map<String, Object> online = Map.of("blocks", List.of(this.text("Online")), "legal", Map.of());
        final Map<String, Object> draft = Map.of("blocks", List.of(this.text("Entwurf zurück")), "legal", Map.of());
        given().contentType(ContentType.JSON).body(Map.of("draft", draft, "published", online)).when().put(stored).then().statusCode(200)
                .body("draft.blocks[0].data.text.de", equalTo("Entwurf zurück")).body("published.blocks[0].data.text.de", equalTo("Online"));

        final Map<String, Object> none = new HashMap<>();
        none.put("draft", null);
        none.put("published", null);
        given().contentType(ContentType.JSON).body(none).when().put(stored).then().statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).isNull();
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isNull();

        // checked like a saved draft: an unknown key is refused
        given().contentType(ContentType.JSON).body(Map.of("draft", Map.of("blocks", List.of(), "other", 1))).when().put(stored).then().statusCode(400);
    }

    @Test
    void theComponentsOfTheFooterAreListedForAdmins() {
        given().when().get("/api/admin/components/footer").then().statusCode(200).body("type", hasSize(FOOTER_COMPONENTS))
                .body("place", everyItem(equalTo("footer")));
    }

    private ValidatableResponse save(final List<?> blocks, final Map<String, String> legal) {
        return given().contentType(ContentType.JSON).body(Map.of("blocks", blocks, "legal", legal)).when().put(FOOTER).then();
    }

    private ValidatableResponse saveTone(final Map<String, String> legal, final String tone) {
        return given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", legal, "tone", tone)).when().put(FOOTER).then();
    }

    private ValidatableResponse saveSocial(final List<?> profiles) {
        return given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of(), "social", profiles)).when().put(FOOTER).then();
    }

    private Map<String, String> profile(final String url) {
        return Map.of("platform", "instagram", "url", url);
    }

    private ValidatableResponse saveColumns(final Object columns) {
        return given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of(), "columns", columns)).when().put(FOOTER).then();
    }

    private Map<String, Object> text(final String text) {
        return Map.of("id", "t0", "type", FooterJson.TYPE_TEXT, "data", Map.of("text", Map.of("de", text)), "options", Map.of());
    }

    private List<Map<String, Object>> texts(final int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> Map.<String, Object>of("id", "t" + index, "type", FooterJson.TYPE_TEXT, "data", Map.of("text", Map.of("de", "x"))))
                .toList();
    }

    private Map<String, Object> links(final int count) {
        final Map<String, Object> link = Map.of("label", Map.of("de", "Verband"), "link", "https://verband.example/");
        return Map.of("id", "l", "type", FooterJson.TYPE_LINKS, "data", Map.of("links", Collections.nCopies(count, link)));
    }

    private Map<String, Object> spanned(final String span) {
        return Map.of("id", "h", "type", FooterJson.TYPE_HOURS, "options", Map.of(FooterJson.SPAN, span));
    }

    private String page(final String slug, final boolean online) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", List.of())))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        this.pages.add(id);
        if (online) {
            given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        }
        return id;
    }
}
