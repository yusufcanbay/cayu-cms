package de.cayu.cms.core.publish;

import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class SiteGeneratorTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String SITE = "/api/admin/settings/site";
    /** Enough pages that they hardly stand in the right order by chance (1 : 40 320). */
    private static final int PAGES_IN_ORDER = 8;

    @Inject
    SiteConfig siteConfig;

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    ObjectMapper objectMapper;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void publishWritesPageWithAccessibleLayout() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-kontakt", "Kontakt")), List.of(
                Map.of("type", "heading", "id", "b1", "data", Map.of("text", Map.of("de", "So erreichen Sie uns"), "level", 2)),
                Map.of("type", "text", "id", "b2", "data", Map.of("text", Map.of("de", "Telefon 0123")))));
        this.publish(id);

        final String html = this.read("gen-kontakt/index.html");
        assertThat(html).contains("<html lang=\"de\" ");
        assertThat(html).contains("<title>Kontakt – Praxis Muster</title>");
        assertThat(html).contains("<a class=\"cayu-skip-link\" href=\"#main\">Zum Inhalt springen</a>");
        assertThat(html).contains("<main id=\"main\"");
        assertThat(html).contains("<h1 class=\"cayu-page-title\">Kontakt</h1>");
        assertThat(html).contains("<h2 class=\"cayu-heading\">So erreichen Sie uns</h2>");
        assertThat(html).contains("<div class=\"cayu-container cayu-text\"><p>Telefon 0123</p></div>");
        assertThat(html).contains("<link rel=\"canonical\" href=\"http://localhost:8080/gen-kontakt/\">");
        // only one language → no switcher, no hreflang
        assertThat(html).doesNotContain("cayu-languages").doesNotContain("hreflang");
    }

    @Test
    void contentIsEscapedAndFormattedTextSanitized() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-xss", "<script>alert(1)</script>")), List.of(
                Map.of("type", "text", "id", "b1", "data", Map.of("text", Map.of("de",
                        "Hallo <script>alert(1)</script><img src=x onerror=alert(1)> <b>fett</b> <a href=\"javascript:alert(1)\">x</a>")))));
        this.publish(id);

        final String html = this.read("gen-xss/index.html");
        assertThat(html).doesNotContain("<script>").doesNotContain("<img").doesNotContain("javascript:");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;");
        assertThat(html).contains("<b>fett</b>");
    }

    @Test
    void blocksOfUnknownTypesAreKeptButNotRendered() throws Throwable {
        final String id = this.createPage(Map.of("de", this.translation("gen-unbekannt", "Unbekannt")), List.of(
                Map.of("type", "text", "id", "b1", "data", Map.of("text", Map.of("de", "bleibt")))));
        // e.g. a component of a previous theme that the current one does not know
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(Page.class, UUID.fromString(id)))
                .invoke(page -> ((tools.jackson.databind.node.ArrayNode) page.getContent().get("blocks"))
                        .addObject().put("type", "theme-extra").put("id", "x1"))));
        this.publish(id);

        assertThat(this.read("gen-unbekannt/index.html")).contains("bleibt");
        final Map<String, Object> page = given().when().get(PAGES + "/" + id).then().statusCode(200).extract().as(Map.class);
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("translations", page.get("translations"));
        body.put("content", page.get("content"));
        body.put("version", page.get("version"));
        // saving unchanged → kept
        given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id).then().statusCode(200);
    }

    @Test
    void everyLanguageGetsItsOwnPageWithSwitcherAndHreflang() throws IOException {
        final String id = this.createPage(Map.of(
                "de", this.translation("gen-leistungen", "Leistungen"),
                "en", this.translation("gen-services", "Services")), List.of(
                Map.of("type", "text", "id", "b1", "data", Map.of("text", Map.of("de", "Vorsorge", "en", "Check-ups")))));
        this.publish(id);

        final String german = this.read("gen-leistungen/index.html");
        final String english = this.read("en/gen-services/index.html");
        assertThat(german).contains("<html lang=\"de\" ").contains("Vorsorge").doesNotContain("Check-ups");
        assertThat(english).contains("<html lang=\"en\" ").contains("Check-ups").contains("Skip to content");

        assertThat(german).contains("<nav class=\"cayu-languages\" aria-label=\"Sprache\">");
        assertThat(german).contains("href=\"/en/gen-services/\" lang=\"en\" hreflang=\"en\">English</a>");
        assertThat(german).contains("href=\"/gen-leistungen/\" lang=\"de\" hreflang=\"de\" aria-current=\"true\">Deutsch</a>");
        assertThat(german).contains("<link rel=\"alternate\" hreflang=\"en\" href=\"http://localhost:8080/en/gen-services/\">");
        assertThat(german).contains("<link rel=\"alternate\" hreflang=\"x-default\" href=\"http://localhost:8080/gen-leistungen/\">");
        assertThat(english).contains("<nav class=\"cayu-languages\" aria-label=\"Language\">");
        // a menu below a button with the current language, as popover and as <details> (CSS shows one; no JavaScript)
        assertThat(german).contains("<details class=\"cayu-languages__menu cayu-menu-fallback\">")
                .contains("popovertarget=\"cayu-languages-popover\"")
                .contains("<ul class=\"cayu-languages__list cayu-menu-popover\" id=\"cayu-languages-popover\" popover>")
                .contains("<span class=\"cayu-visually-hidden\">Sprache: </span><span lang=\"de\">Deutsch</span>");
        assertThat(english).contains("<span class=\"cayu-visually-hidden\">Language: </span><span lang=\"en\">English</span>");
    }

    @Test
    void frenchPageGetsFrenchWebsiteTexts() throws IOException {
        TestSettings.put("site", """
                {"name": "Praxis Muster", "defaultLanguage": "de", "languages": ["de", "en", "fr"], "easyLanguages": ["de"]}""");
        try {
            final String id = this.createPage(Map.of(
                    "de", this.translation("gen-preise", "Preise"),
                    "fr", this.translation("gen-prix", "Prix")), List.of(
                    Map.of("type", "opening-hours", "id", "o1", "data", Map.of("days", List.of(Map.of("day", "mon", "from", "08:00", "to", "12:00"))))));
            this.publish(id);

            final String html = this.read("fr/gen-prix/index.html");
            assertThat(html).contains("<html lang=\"fr\" ").contains("Aller au contenu").contains("<th scope=\"row\">Lundi</th>");
            assertThat(html).contains(">Français</a>");
        } finally {
            TestSettings.siteWithLanguages();
        }
    }

    @Test
    void untranslatedLanguageIsNotOffered() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-nur-deutsch", "Nur Deutsch")), List.of());
        this.publish(id);

        assertThat(this.current().resolve("en/gen-nur-deutsch")).doesNotExist();
        assertThat(this.read("gen-nur-deutsch/index.html")).doesNotContain("English");
    }

    @Test
    void easyLanguageIsOwnPageWithButtonsBothWays() throws IOException {
        final String id = this.createPage(Map.of(
                "de", this.translation("gen-sprechzeiten", "Sprechzeiten"),
                "de-x-easy", this.translation(null, "Wann wir offen sind")), List.of(
                Map.of("type", "text", "id", "b1", "data", Map.of("text",
                        Map.of("de", "Die Sprechzeiten sind montags bis freitags.", "de-x-easy", "Unsere Praxis ist offen:<br>Montag bis Freitag."))),
                Map.of("type", "text", "id", "b2", "show", "normal", "data", Map.of("text", Map.of("de", "Nur normal"))),
                Map.of("type", "text", "id", "b3", "show", "easy", "data", Map.of("text", Map.of("de-x-easy", "Nur leicht"))),
                Map.of("type", "text", "id", "b4", "data", Map.of("text", Map.of("de", "Ohne leichte Fassung")))));
        this.publish(id);

        final String normal = this.read("gen-sprechzeiten/index.html");
        final String easy = this.read("leichte-sprache/gen-sprechzeiten/index.html");

        assertThat(normal).contains("<a class=\"cayu-easy-link\" href=\"/leichte-sprache/gen-sprechzeiten/\">Leichte Sprache</a>");
        assertThat(normal).contains("Die Sprechzeiten sind montags bis freitags.").contains("Nur normal").doesNotContain("Nur leicht");

        assertThat(easy).contains("<html lang=\"de\" ");
        assertThat(easy).contains("<h1 class=\"cayu-page-title\">Wann wir offen sind</h1>");
        assertThat(easy).contains("<a class=\"cayu-easy-link\" href=\"/gen-sprechzeiten/\">Alltags-Sprache</a>");
        assertThat(easy).contains("Unsere Praxis ist offen:<br />Montag bis Freitag.").contains("Nur leicht").doesNotContain("Nur normal");
        // easy view falls back to the normal text of its language
        assertThat(easy).contains("Ohne leichte Fassung");
        assertThat(easy).doesNotContain("hreflang=");
        // no easy-language home page → the site name links to the normal home page
        assertThat(easy).contains("<a class=\"cayu-header__brand\" href=\"/\">");
    }

    @Test
    void draftsAndUnpublishedPagesAreNotOnTheSite() throws IOException {
        this.createPage(Map.of("de", this.translation("gen-entwurf", "Entwurf")), List.of());
        final String id = this.createPage(Map.of("de", this.translation("gen-zurueck", "Zurückgezogen")), List.of());
        this.publish(id);
        assertThat(this.current().resolve("gen-zurueck/index.html")).exists();

        given().when().post(PAGES + "/" + id + "/unpublish").then().statusCode(200);

        assertThat(this.current().resolve("gen-zurueck/index.html")).doesNotExist();
        assertThat(this.current().resolve("gen-entwurf/index.html")).doesNotExist();
    }

    @Test
    void draftChangesStayOffTheSiteUntilPublished() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-stand", "Alter Titel")), List.of());
        this.publish(id);
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("translations", Map.of("de", this.translation("gen-stand", "Neuer Titel")));
        body.put("content", Map.of("blocks", List.of()));
        body.put("version", 1);
        given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id).then().statusCode(200);

        assertThat(this.read("gen-stand/index.html")).contains("Alter Titel").doesNotContain("Neuer Titel");
    }

    @Test
    void websiteIsKeptOutOfSearchEnginesUntilSwitchedOnAgain() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-suchmaschinen", "Im Aufbau")), List.of());
        this.publish(id);
        assertThat(this.read("gen-suchmaschinen/index.html")).doesNotContain("noindex");

        final Map<String, Object> site = new LinkedHashMap<>(given().when().get(SITE).then().statusCode(200)
                .body("searchEngines", is(true)).extract().path("$"));
        site.put("searchEngines", false);
        given().contentType(ContentType.JSON).body(site).when().put(SITE).then().statusCode(200).body("searchEngines", is(false));
        assertThat(this.read("robots.txt")).isEqualTo("User-agent: *\nDisallow: /\n");
        assertThat(this.read("gen-suchmaschinen/index.html")).contains("<meta name=\"robots\" content=\"noindex\">");

        // a save without the choice (a website template, an import) keeps it
        site.remove("searchEngines");
        given().contentType(ContentType.JSON).body(site).when().put(SITE).then().statusCode(200).body("searchEngines", is(false));

        site.put("searchEngines", true);
        given().contentType(ContentType.JSON).body(site).when().put(SITE).then().statusCode(200).body("searchEngines", is(true));
        assertThat(this.read("robots.txt")).contains("Allow: /").contains("Sitemap:");
        assertThat(this.read("gen-suchmaschinen/index.html")).doesNotContain("noindex");
    }

    @Test
    void sitemapRobotsNotFoundAndAssetsAreWritten() throws IOException {
        final String id = this.createPage(Map.of(
                "de", this.translation("gen-sitemap", "Sitemap"),
                "en", this.translation("gen-sitemap-en", "Sitemap")), List.of());
        this.publish(id);

        assertThat(this.read("sitemap.xml"))
                .contains("<loc>http://localhost:8080/gen-sitemap/</loc>")
                .contains("<loc>http://localhost:8080/en/gen-sitemap-en/</loc>");
        assertThat(this.read("robots.txt")).contains("Sitemap: http://localhost:8080/sitemap.xml");
        assertThat(this.read("404.html")).contains("Seite nicht gefunden").contains("<html lang=\"de\" ");
        assertThat(this.read("assets/theme.css")).contains(".cayu-hero");
        assertThat(this.read("assets/design-system/css/tokens.css")).contains("--md-sys-color-primary");
        assertThat(this.current().resolve("assets/design-system/fonts/roboto-latin-wght-normal.woff2")).exists();
    }

    @Test
    void sitemapListsTheOldestPageFirst() throws Throwable {
        final List<String> oldestFirst = new ArrayList<>();
        for (int number = 1; number <= PAGES_IN_ORDER; number++) {
            final String slug = "gen-reihe-" + number;
            final String id = this.createPage(Map.of("de", this.translation(slug, "Seite " + number)), List.of());
            // each older than the one before: ids grow with the time, so without an order the database may return the right one by chance
            this.makeOlder(id, number);
            this.publish(id);
            oldestFirst.addFirst("/" + slug + "/</loc>");
        }

        assertThat(this.read("sitemap.xml")).containsSubsequence(oldestFirst);
    }

    @Test
    void generatedSiteHasNoExternalResources() throws IOException {
        final String id = this.createPage(Map.of("de", this.translation("gen-extern", "Extern")), List.of());
        this.publish(id);

        try (Stream<Path> files = Files.walk(this.current())) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".html") || path.toString().endsWith(".css")).toList()) {
                final String text = Files.readString(file, StandardCharsets.UTF_8);
                assertThat(text).as(file.toString()).doesNotContainPattern("(src|href)=\"(https?:)?//(?!localhost:8080/)");
                assertThat(text).as(file.toString()).doesNotContainPattern("url\\(['\"]?(https?:)?//");
                assertThat(text).as(file.toString()).doesNotContain("@import");
            }
        }
    }

    @Test
    void menuIsBuiltPerLanguageWithPublishedPagesAndSafeLinksOnly() throws Throwable {
        final String target = this.createPage(Map.of(
                "de", this.translation("gen-menu-ziel", "Ziel"),
                "en", this.translation("gen-menu-target", "Target"),
                "de-x-easy", this.translation(null, "Ziel leicht")), List.of());
        this.publish(target);
        final String draft = this.createPage(Map.of("de", this.translation("gen-menu-entwurf", "Entwurf")), List.of());

        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(Page.class, UUID.fromString(target))
                        .flatMap(targetPage -> session.find(Page.class, UUID.fromString(draft))
                                .flatMap(draftPage -> this.menuItemRepository.persist(List.of(
                                        this.menuItem(Map.of("de", "Ziel", "en", "Target"), targetPage, null, 1),
                                        this.menuItem(Map.of("de", "Entwurf"), draftPage, null, 2),
                                        this.menuItem(Map.of("de", "Böse"), null, "javascript:alert(1)", 3),
                                        this.menuItem(Map.of("de", "Partner"), null, "https://example.org", 4))))))));
        given().when().post("/api/admin/site/generate").then().statusCode(204);

        final String german = this.read("gen-menu-ziel/index.html");
        assertThat(german).contains("<nav class=\"cayu-nav\" aria-label=\"Hauptmenü\">");
        assertThat(german).contains("href=\"/gen-menu-ziel/\" aria-current=\"page\">Ziel</a>");
        assertThat(german).contains("href=\"https://example.org\">Partner</a>");
        assertThat(german).doesNotContain("javascript:").doesNotContain(">Entwurf</a>");

        final String english = this.read("en/gen-menu-target/index.html");
        assertThat(english).contains("href=\"/en/gen-menu-target/\" aria-current=\"page\">Target</a>");
        assertThat(english).doesNotContain(">Partner</a>");

        // easy view: German label, link to the easy version of the page
        final String easy = this.read("leichte-sprache/gen-menu-ziel/index.html");
        assertThat(easy).contains("href=\"/leichte-sprache/gen-menu-ziel/\" aria-current=\"page\">Ziel</a>");
        assertThat(easy).contains(">Partner</a>");
    }

    @Test
    void homePageSettingPutsPageAtRootOfEveryLanguage() throws IOException {
        final String id = this.createPage(Map.of(
                "de", this.translation("gen-start", "Willkommen"),
                "en", this.translation("gen-start-en", "Welcome")), List.of());
        TestSettings.put("homePage", "{\"pageId\": \"" + id + "\"}");

        this.publish(id);

        assertThat(this.read("index.html")).contains("<title>Willkommen – Praxis Muster</title>");
        assertThat(this.read("en/index.html")).contains("<title>Welcome – Praxis Muster</title>");
        assertThat(this.current().resolve("gen-start/index.html")).doesNotExist();
        TestSettings.put("homePage", "{}");
    }

    @Test
    void oldReleasesAreCleanedUp() throws IOException {
        for (int run = 0; run < 5; run++) {
            given().when().post("/api/admin/site/generate").then().statusCode(204);
        }

        final Path root = this.siteConfig.dir().toAbsolutePath();
        try (Stream<Path> releases = Files.list(root.resolve("releases"))) {
            assertThat(releases.count()).isLessThanOrEqualTo(3);
        }
        assertThat(Files.isSymbolicLink(root.resolve("current"))).isTrue();
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private String createPage(final Map<String, ?> translations, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations, "content", Map.of("blocks", blocks)))
                .when().post(PAGES)
                .then().statusCode(201)
                .extract().path("id");
    }

    private void makeOlder(final String id, final int days) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session
                .createNativeQuery("UPDATE page SET date_created = now() - make_interval(days => ?1) WHERE id = CAST(?2 AS uuid)")
                .setParameter(1, days).setParameter(2, id).executeUpdate())));
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private MenuItem menuItem(final Map<String, String> labels, final Page page, final String url, final int position) {
        final MenuItem item = new MenuItem();
        item.setMenu(Menu.MAIN);
        item.setLabels(this.objectMapper.valueToTree(labels));
        item.setPage(page);
        item.setUrl(url);
        item.setPosition(position);
        return item;
    }

    private Path current() {
        return this.siteConfig.dir().toAbsolutePath().resolve("current");
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.current().resolve(file), StandardCharsets.UTF_8);
    }
}
