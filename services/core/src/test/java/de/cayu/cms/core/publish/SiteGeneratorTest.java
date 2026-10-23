package de.cayu.cms.core.publish;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@QuarkusTest
class SiteGeneratorTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    SiteConfig siteConfig;

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    ObjectMapper objectMapper;

    @Test
    void publishWritesPageWithAccessibleLayout() throws IOException {
        final String id = this.createPage("gen-kontakt", "de", "Kontakt", List.of(
                Map.of("type", "heading", "id", "b1", "data", Map.of("text", "So erreichen Sie uns", "level", 2)),
                Map.of("type", "text", "id", "b2", "data", Map.of("text", "Telefon 0123"))));
        this.publish(id);

        final String html = this.read("gen-kontakt/index.html");
        assertThat(html).contains("<html lang=\"de\">");
        assertThat(html).contains("<title>Kontakt – ");
        assertThat(html).contains("<a class=\"cayu-skip-link\" href=\"#main\">Zum Inhalt springen</a>");
        assertThat(html).contains("<main id=\"main\"");
        assertThat(html).contains("<h1 class=\"cayu-page-title\">Kontakt</h1>");
        assertThat(html).contains("<h2 class=\"cayu-heading\">So erreichen Sie uns</h2>");
        assertThat(html).contains("<p class=\"cayu-text\">Telefon 0123</p>");
        assertThat(html).contains("<link rel=\"canonical\" href=\"http://localhost:8080/gen-kontakt/\">");
    }

    @Test
    void contentIsEscaped() throws IOException {
        final String id = this.createPage("gen-xss", "de", "<script>alert(1)</script>", List.of(
                Map.of("type", "text", "id", "b1", "data", Map.of("text", "<img src=x onerror=alert(1)>")),
                Map.of("type", "heading", "id", "b2", "data", Map.of("text", "x", "level", "2 onclick=alert(1)"))));
        this.publish(id);

        final String html = this.read("gen-xss/index.html");
        assertThat(html).doesNotContain("<script>").doesNotContain("<img").doesNotContain("onclick");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;");
    }

    @Test
    void unknownBlockTypesAreSkipped() throws IOException {
        final String id = this.createPage("gen-unbekannt", "de", "Unbekannt", List.of(
                Map.of("type", "../layout", "id", "b1"),
                Map.of("type", "gibt-es-nicht", "id", "b2"),
                Map.of("type", "text", "id", "b3", "data", Map.of("text", "bleibt"))));
        this.publish(id);

        assertThat(this.read("gen-unbekannt/index.html")).contains("bleibt");
    }

    @Test
    void englishPageUsesEnglishTextsAndPrefix() throws IOException {
        final String id = this.createPage("gen-about", "en", "About us", List.of());
        this.publish(id);

        final String html = this.read("en/gen-about/index.html");
        assertThat(html).contains("<html lang=\"en\">");
        assertThat(html).contains("Skip to content");
    }

    @Test
    void draftsAndUnpublishedPagesAreNotOnTheSite() throws IOException {
        this.createPage("gen-entwurf", "de", "Entwurf", List.of());
        final String id = this.createPage("gen-zurueck", "de", "Zurückgezogen", List.of());
        this.publish(id);
        assertThat(this.current().resolve("gen-zurueck/index.html")).exists();

        given().when().post(PAGES + "/" + id + "/unpublish").then().statusCode(200);

        assertThat(this.current().resolve("gen-zurueck/index.html")).doesNotExist();
        assertThat(this.current().resolve("gen-entwurf/index.html")).doesNotExist();
    }

    @Test
    void draftChangesStayOffTheSiteUntilPublished() throws IOException {
        final String id = this.createPage("gen-stand", "de", "Alter Titel", List.of());
        this.publish(id);
        given().contentType(ContentType.JSON)
                .body(Map.of("slug", "gen-stand", "language", "de", "title", "Neuer Titel",
                        "content", Map.of("blocks", List.of()), "version", 1))
                .when().put(PAGES + "/" + id)
                .then().statusCode(200);

        assertThat(this.read("gen-stand/index.html")).contains("Alter Titel").doesNotContain("Neuer Titel");
    }

    @Test
    void sitemapRobotsNotFoundAndAssetsAreWritten() throws IOException {
        final String id = this.createPage("gen-sitemap", "de", "Sitemap", List.of());
        this.publish(id);

        assertThat(this.read("sitemap.xml")).contains("<loc>http://localhost:8080/gen-sitemap/</loc>");
        assertThat(this.read("robots.txt")).contains("Sitemap: http://localhost:8080/sitemap.xml");
        assertThat(this.read("404.html")).contains("Seite nicht gefunden").contains("<html lang=\"de\">");
        assertThat(this.current().resolve("assets/site.css")).exists();
        assertThat(this.read("assets/design-system/css/tokens.css")).contains("--md-sys-color-primary");
        assertThat(this.current().resolve("assets/design-system/fonts/roboto-latin-wght-normal.woff2")).exists();
    }

    @Test
    void generatedSiteHasNoExternalResources() throws IOException {
        final String id = this.createPage("gen-extern", "de", "Extern", List.of());
        this.publish(id);

        try (Stream<Path> files = Files.walk(this.current())) {
            for (final Path file : files.filter(f -> f.toString().endsWith(".html") || f.toString().endsWith(".css")).toList()) {
                final String text = Files.readString(file, StandardCharsets.UTF_8);
                assertThat(text).as(file.toString()).doesNotContainPattern("(src|href)=\"(https?:)?//");
                assertThat(text).as(file.toString()).doesNotContainPattern("url\\(['\"]?(https?:)?//");
                assertThat(text).as(file.toString()).doesNotContain("@import");
            }
        }
    }

    @Test
    void menuShowsPublishedPagesAndSafeLinksOnly() throws Throwable {
        final String published = this.createPage("gen-menu-ziel", "de", "Ziel", List.of());
        this.publish(published);
        final String draft = this.createPage("gen-menu-entwurf", "de", "Entwurf", List.of());

        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(de.cayu.cms.core.content.entity.Page.class, UUID.fromString(published))
                        .flatMap(target -> session.find(de.cayu.cms.core.content.entity.Page.class, UUID.fromString(draft))
                                .flatMap(draftPage -> this.menuItemRepository.persist(List.of(
                                        this.menuItem("Ziel", target, null, 1),
                                        this.menuItem("Entwurf", draftPage, null, 2),
                                        this.menuItem("Böse", null, "javascript:alert(1)", 3),
                                        this.menuItem("Partner", null, "https://example.org", 4))))))));
        given().when().post("/api/admin/site/generate").then().statusCode(204);

        final String html = this.read("gen-menu-ziel/index.html");
        assertThat(html).contains("<nav class=\"cayu-nav\" aria-label=\"Hauptmenü\">");
        assertThat(html).contains("href=\"/gen-menu-ziel/\" aria-current=\"page\">Ziel</a>");
        assertThat(html).contains("href=\"https://example.org\">Partner</a>");
        assertThat(html).doesNotContain("javascript:").doesNotContain(">Entwurf</a>");
    }

    @Test
    void homePageSettingPutsPageAtRoot() throws Throwable {
        final String id = this.createPage("gen-start", "de", "Willkommen", List.of());
        final SiteSetting home = new SiteSetting();
        home.setKey("homePage");
        home.setValue(this.objectMapper.createObjectNode().put("pageId", id));
        final SiteSetting site = new SiteSetting();
        site.setKey("site");
        site.setValue(this.objectMapper.createObjectNode().put("name", "Praxis Muster"));
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(
                () -> this.siteSettingRepository.persist(List.of(home, site))));

        this.publish(id);

        final String html = this.read("index.html");
        assertThat(html).contains("<title>Willkommen – Praxis Muster</title>");
        assertThat(this.current().resolve("gen-start/index.html")).doesNotExist();
    }

    @Test
    void oldReleasesAreCleanedUp() throws IOException {
        for (int i = 0; i < 5; i++) {
            given().when().post("/api/admin/site/generate").then().statusCode(204);
        }

        final Path root = this.siteConfig.dir().toAbsolutePath();
        try (Stream<Path> releases = Files.list(root.resolve("releases"))) {
            assertThat(releases.count()).isLessThanOrEqualTo(3);
        }
        assertThat(Files.isSymbolicLink(root.resolve("current"))).isTrue();
    }

    @Test
    void reservedSlugIsRejected() {
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "slug", "assets", "title", "Assets"))
                .when().post(PAGES)
                .then().statusCode(400);
    }

    private String createPage(final String slug, final String language, final String title, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "slug", slug, "language", language, "title", title,
                        "content", Map.of("blocks", blocks)))
                .when().post(PAGES)
                .then().statusCode(201)
                .extract().path("id");
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private MenuItem menuItem(final String label, final de.cayu.cms.core.content.entity.Page page, final String url,
                              final int position) {
        final MenuItem item = new MenuItem();
        item.setMenu(Menu.MAIN);
        item.setLabel(label);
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
