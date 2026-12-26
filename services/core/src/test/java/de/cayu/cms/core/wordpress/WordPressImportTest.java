package de.cayu.cms.core.wordpress;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.social.control.SocialService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

/**
 * The sample export (test resources) points to this test server as the old site — its image lies in
 * META-INF/resources/wp-content/uploads.
 */
@QuarkusTest
class WordPressImportTest {

    private static final String FOOTER = "/api/admin/footer";
    /** The profile in the social menu of the export. */
    private static final String IMPORTED_PROFILE = "https://www.instagram.com/verein";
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
        // into a new version: there the export goes straight in (outside one it becomes a template, see below)
        this.started();
        try {
            final JsonPath report = this.importSample();

            assertThat(report.getInt("pages")).isEqualTo(2);
            assertThat(report.getInt("posts")).isEqualTo(1);
            assertThat(report.getInt("media")).isEqualTo(1);
            // the page in the trash
            assertThat(report.getInt("skipped")).isEqualTo(1);
            assertThat(report.getList("warnings", Map.class)).contains(
                    this.warning("shortcodeRemoved", Map.of("name", "contact-form-7", "page", "Über uns")),
                    this.warning("embedRemovedFrom", Map.of("element", "iframe", "host", "www.youtube.com", "page", "Über uns")));

            final Map<String, Object> about = this.pageTitled("Über uns");
            assertThat(about.get("status")).isEqualTo("DRAFT");
            assertThat(((Map<String, Map<String, Object>>) about.get("translations")).get("de").get("slug").toString()).startsWith("ueber-uns");
            final List<Map<String, Object>> blocks = (List<Map<String, Object>>) ((Map<String, Object>) about.get("content")).get("blocks");
            assertThat(blocks).extracting(block -> block.get("type")).containsExactly("heading", "text", "image");
            // the link leads to the contact page that came along — under the address it got here (another "kontakt" may be there already)
            final String contactSlug = ((Map<String, Map<String, Object>>) this.pageTitled("Kontakt").get("translations")).get("de").get("slug").toString();
            assertThat(blocks.get(1).toString()).contains("href=\"/" + contactSlug + "/\"");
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
    
        } finally {
            this.putAside();
        }
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void importingTwiceKeepsBothWithFreeAddresses() throws IOException {
        // into a new version: there the export goes straight in (outside one it becomes a template, see below)
        this.started();
        try {
            this.importSample();
            this.importSample();

            final List<String> slugs = given().when().get("/api/admin/pages").then().extract().jsonPath()
                    .getList("findAll { it.translations.de?.title == 'Kontakt' }.translations.de.slug", String.class);
            assertThat(slugs).contains("kontakt-2");
    
        } finally {
            this.putAside();
        }
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void addressesComeFromTheTitleOrAPlainWordAndImagesThatAreGoneAreReported() {
        // into a new version: there the export goes straight in (outside one it becomes a template, see below)
        this.started();
        try {
            final String export = """
                    <?xml version="1.0" encoding="UTF-8" ?>
                    <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:wp="http://wordpress.org/export/1.2/">
                    <channel>
                      <wp:base_site_url>http://localhost:8091</wp:base_site_url>
                      <item><title><![CDATA[Anfahrt & Parken]]></title>
                        <content:encoded><![CDATA[<p>Hinter dem Haus.</p><p><img src="http://localhost:8091/wp-content/uploads/fehlt.png" alt="Plan"></p>]]></content:encoded>
                        <wp:post_id>21</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                      <item><title></title><content:encoded><![CDATA[<p>Ohne Titel.</p>]]></content:encoded>
                        <wp:post_id>22</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                      <item><title></title><content:encoded><![CDATA[<p>Beitrag ohne Titel.</p>]]></content:encoded>
                        <wp:post_id>23</wp:post_id><wp:post_date>2024-03-01 10:00:00</wp:post_date><wp:status>publish</wp:status>
                        <wp:post_type>post</wp:post_type></item>
                    </channel>
                    </rss>""";
            final JsonPath report = given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                    .when().post(IMPORT).then().statusCode(200).extract().jsonPath();

            assertThat(report.getInt("pages")).isEqualTo(2);
            assertThat(report.getInt("posts")).isEqualTo(1);
            assertThat(report.getInt("media")).isZero();
            assertThat(report.getList("warnings", Map.class)).contains(this.warning("imageNotTaken",
                    Map.of("address", "http://localhost:8091/wp-content/uploads/fehlt.png", "page", "Anfahrt & Parken")));
            final List<String> slugs = given().when().get("/api/admin/pages").then().extract().jsonPath()
                    .getList("translations.de.slug", String.class);
            assertThat(slugs).contains("anfahrt-parken").anyMatch(slug -> slug.startsWith("seite")).anyMatch(slug -> slug.startsWith("beitrag"));
            assertThat(this.pageTitled("Anfahrt & Parken").toString()).contains("Hinter dem Haus.");
    
        } finally {
            this.putAside();
        }
    }

    /** WordPress writes its addresses encoded ("%c3%bc"); a "%" that begins no sign is taken as it is — it ended the whole import. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void anAddressWithALonePercentSignDoesNotEndTheImport() {
        this.started();
        try {
            final String export = """
                    <?xml version="1.0" encoding="UTF-8" ?>
                    <rss version="2.0" xmlns:wp="http://wordpress.org/export/1.2/"><channel>
                      <wp:base_site_url>http://localhost:8091</wp:base_site_url>
                      <item><title>Alles Bio</title><wp:post_name>100%-bio</wp:post_name>
                        <wp:post_id>31</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                    </channel></rss>""";

            given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                    .when().post(IMPORT).then().statusCode(200).body("pages", is(1));

            assertThat(this.pageTitled("Alles Bio").toString()).contains("100-bio");
        } finally {
            this.putAside();
        }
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

    /** Menus and links between pages, as an export of a WordPress website has them (found missing with the official theme test data). */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void menusComeAlongIntoEmptyMenusAndLinksLeadToTheNewAddresses() {
        // into a new version: there the export goes straight in (outside one it becomes a template, see below)
        this.started();
        try {
            final List<Map<String, Object>> mainBefore = given().when().get("/api/admin/menus/MAIN").then().extract().path("$");
            final List<Map<String, Object>> footerBefore = given().when().get("/api/admin/menus/FOOTER").then().extract().path("$");
            given().contentType(ContentType.JSON).body(List.of()).when().put("/api/admin/menus/MAIN").then().statusCode(200);
            given().contentType(ContentType.JSON).body(List.of()).when().put("/api/admin/menus/FOOTER").then().statusCode(200);
            TestSettings.remove(SocialService.KEY);
            final String export = """
                    <?xml version="1.0" encoding="UTF-8" ?>
                    <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:wp="https://wordpress.org/export/1.2/">
                    <channel>
                      <link>https://verein-alt.example</link>
                      <wp:base_site_url>https://wordpress.com/</wp:base_site_url>
                      <wp:base_blog_url>https://verein-alt.example</wp:base_blog_url>
                      <item><title>Termine Menü-Test</title><link>https://verein-alt.example/2024/05/01/termine/</link>
                        <content:encoded><![CDATA[<p>Siehe <a href="https://verein-alt.example/?page_id=31">Mitmachen</a> und
                          <a href="https://www.verein-alt.example/category/alt/">alte Kategorie</a>.</p>]]></content:encoded>
                        <wp:post_id>30</wp:post_id><wp:post_name>termine-menue-test</wp:post_name><wp:post_date>2024-05-01 10:00:00</wp:post_date>
                        <wp:status>publish</wp:status><wp:post_type>post</wp:post_type></item>
                      <item><title>Mitmachen Menü-Test</title><content:encoded><![CDATA[<p>Komm vorbei.</p>]]></content:encoded>
                        <wp:post_id>31</wp:post_id><wp:post_name>mitmachen-menue-test</wp:post_name><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
                      <item><title></title><wp:post_id>40</wp:post_id><wp:menu_order>1</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                        <category domain="nav_menu" nicename="haupt"><![CDATA[Haupt]]></category>
                        <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>post_type</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_object</wp:meta_key><wp:meta_value>page</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_object_id</wp:meta_key><wp:meta_value>31</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_menu_item_parent</wp:meta_key><wp:meta_value>0</wp:meta_value></wp:postmeta></item>
                      <item><title>Neues</title><wp:post_id>41</wp:post_id><wp:menu_order>2</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                        <category domain="nav_menu" nicename="haupt"><![CDATA[Haupt]]></category>
                        <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>custom</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_url</wp:meta_key><wp:meta_value>https://verein-alt.example/2024/05/01/termine/</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_menu_item_parent</wp:meta_key><wp:meta_value>40</wp:meta_value></wp:postmeta></item>
                      <item><title>Verband</title><wp:post_id>42</wp:post_id><wp:menu_order>1</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                        <category domain="nav_menu" nicename="footer"><![CDATA[Footer]]></category>
                        <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>custom</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_url</wp:meta_key><wp:meta_value>https://example.org/verband</wp:meta_value></wp:postmeta></item>
                      <item><title>Extra</title><wp:post_id>43</wp:post_id><wp:menu_order>1</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                        <category domain="nav_menu" nicename="extra"><![CDATA[Extra]]></category>
                        <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>custom</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_url</wp:meta_key><wp:meta_value>https://example.org/</wp:meta_value></wp:postmeta></item>
                      <item><title>Instagram</title><wp:post_id>44</wp:post_id><wp:menu_order>1</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                        <category domain="nav_menu" nicename="social"><![CDATA[Social]]></category>
                        <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>custom</wp:meta_value></wp:postmeta>
                        <wp:postmeta><wp:meta_key>_menu_item_url</wp:meta_key><wp:meta_value>https://www.instagram.com/verein</wp:meta_value></wp:postmeta></item>
                    </channel>
                    </rss>""";
            try {
                final JsonPath report = given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                        .when().post(IMPORT).then().statusCode(200).extract().jsonPath();

                // main menu, footer and the social media links
                assertThat(report.getInt("menus")).isEqualTo(3);
                assertThat(report.getList("warnings", Map.class)).contains(this.warning("menuUnknown", Map.of("menu", "Extra")),
                        this.warning("oldSiteLink", Map.of("text", "alte Kategorie", "page", "Termine Menü-Test")));
                final Map<String, Object> page = this.pageTitled("Mitmachen Menü-Test");
                final Map<String, Object> post = this.pageTitled("Termine Menü-Test");
                final String pageSlug = ((Map<String, Map<String, Object>>) page.get("translations")).get("de").get("slug").toString();
                // ?page_id=31 leads to the page that came along
                assertThat(((Map<String, Object>) post.get("content")).get("blocks").toString()).contains("href=\"/" + pageSlug + "/\"");
                given().when().get("/api/admin/menus/MAIN").then().statusCode(200)
                        .body("[0].labels.de", is("Mitmachen Menü-Test")).body("[0].pageId", is(page.get("id")))
                        .body("[1].labels.de", is("Neues")).body("[1].level", is(1)).body("[1].pageId", is(post.get("id")));
                given().when().get("/api/admin/menus/FOOTER").then().statusCode(200).body("[0].url", is("https://example.org/verband"));
                given().when().get(FOOTER).then().statusCode(200).body("footer.social.platform", is(List.of("instagram")))
                        .body("footer.social.url", is(List.of(IMPORTED_PROFILE)));

                // a second time: the menus have entries now and stay as they are
                final JsonPath again = given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                        .when().post(IMPORT).then().statusCode(200).extract().jsonPath();
                assertThat(again.getInt("menus")).isZero();
                assertThat(again.getList("warnings", Map.class)).contains(this.warning("menuHasEntries", Map.of("menu", "MAIN")),
                        this.warning("socialHasEntries", Map.of()));
            } finally {
                given().contentType(ContentType.JSON).body(mainBefore).when().put("/api/admin/menus/MAIN").then().statusCode(200);
                given().contentType(ContentType.JSON).body(footerBefore).when().put("/api/admin/menus/FOOTER").then().statusCode(200);
                TestSettings.remove(SocialService.KEY);
            }
    
        } finally {
            this.putAside();
        }
    }

    /**
     * A footer draft without profiles (saved before the import) must not take the imported ones offline again when it is published — and profiles
     * waiting in the draft are the website's already.
     */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theSocialMediaLinksReachTheDraftOfTheFooterToo() {
        this.started();
        try {
            TestSettings.remove(SocialService.KEY);
            TestSettings.put(FooterJson.DRAFT, """
                    {"blocks": [], "legal": {}, "social": []}""");
            assertThat(this.importedProfile().getInt("menus")).isEqualTo(1);
            given().when().get(FOOTER).then().statusCode(200).body("footer.social.url", is(List.of(IMPORTED_PROFILE)));
            assertThat(TestSettings.get(SocialService.KEY)).contains(IMPORTED_PROFILE);

            // typed in the editor, not online yet: the website has profiles, the import leaves them alone
            TestSettings.remove(SocialService.KEY);
            TestSettings.put(FooterJson.DRAFT, """
                    {"blocks": [], "legal": {}, "social": [{"platform": "instagram", "url": "https://www.instagram.com/entwurf"}]}""");
            final JsonPath report = this.importedProfile();
            assertThat(report.getInt("menus")).isZero();
            assertThat(report.getList("warnings", Map.class)).contains(this.warning("socialHasEntries", Map.of()));
            given().when().get(FOOTER).then().statusCode(200).body("footer.social.url", is(List.of("https://www.instagram.com/entwurf")));
            assertThat(TestSettings.get(SocialService.KEY)).isNull();
        } finally {
            TestSettings.remove(FooterJson.DRAFT);
            TestSettings.remove(SocialService.KEY);
            this.putAside();
        }
    }

    /** The report of an export with nothing but a social menu of one profile. */
    private JsonPath importedProfile() {
        final String export = """
                <?xml version="1.0" encoding="UTF-8" ?>
                <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:wp="https://wordpress.org/export/1.2/">
                <channel>
                  <link>https://verein-alt.example</link>
                  <wp:base_blog_url>https://verein-alt.example</wp:base_blog_url>
                  <item><title>Instagram</title><wp:post_id>44</wp:post_id><wp:menu_order>1</wp:menu_order><wp:status>publish</wp:status><wp:post_type>nav_menu_item</wp:post_type>
                    <category domain="nav_menu" nicename="social"><![CDATA[Social]]></category>
                    <wp:postmeta><wp:meta_key>_menu_item_type</wp:meta_key><wp:meta_value>custom</wp:meta_value></wp:postmeta>
                    <wp:postmeta><wp:meta_key>_menu_item_url</wp:meta_key><wp:meta_value>%s</wp:meta_value></wp:postmeta></item>
                </channel>
                </rss>""".formatted(IMPORTED_PROFILE);
        return given().multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "text/xml")
                .when().post(IMPORT).then().statusCode(200).extract().jsonPath();
    }

    /** Outside a new version a WordPress website becomes an own template: the website stays as it is, its media too. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void outsideANewVersionTheExportBecomesATemplateAndTheWebsiteStays() throws IOException {
        final int pages = given().when().get("/api/admin/pages").then().extract().jsonPath().getList("$").size();
        final int media = given().when().get("/api/admin/media").then().extract().jsonPath().getList("$").size();

        final JsonPath report = this.importSample();

        final String key = report.getString("template");
        try {
            assertThat(key).isNotNull();
            assertThat(report.getInt("pages")).isEqualTo(2);
            given().when().get("/api/admin/pages").then().body("size()", is(pages));
            given().when().get("/api/admin/media").then().body("size()", is(media));
            given().when().get("/api/admin/site-version").then().body("started", is(false));
            given().when().get("/api/admin/site-templates").then().body("templates.find { it.key == '" + key + "' }.name", is("WordPress: Praxis Dr. Alt"));
            // the website of the template has the name of the WordPress website, its pages are in the template
            given().when().get("/api/admin/site-templates/" + key + "/preview?path=/").then().statusCode(200).body(containsString("Praxis Dr. Alt"));
            given().when().get("/api/admin/site-templates/" + key + "/preview/pages").then().statusCode(200).body("title", hasItem("Über uns"));
        } finally {
            given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204);
        }
    }

    private void started() {
        given().when().post("/api/admin/site-version").then().statusCode(200);
    }

    /** The new version put aside, the template it became removed — the website of the other tests as it was. */
    private void putAside() {
        given().contentType(ContentType.JSON).body(Map.of("name", "WP-Test")).when().post("/api/admin/site-version/back").then().statusCode(200);
        final List<String> keys = given().when().get("/api/admin/site-templates").then().extract().path("templates.findAll { it.own && it.name == 'WP-Test' }.key");
        keys.forEach(key -> given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204));
    }

    /** A warning of the report as the JSON has it: its kind and the values of its text. */
    private Map<String, Object> warning(final String kind, final Map<String, String> values) {
        return Map.of("kind", kind, "values", values);
    }
}
