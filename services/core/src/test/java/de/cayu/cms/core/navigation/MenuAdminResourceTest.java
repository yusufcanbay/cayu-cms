package de.cayu.cms.core.navigation;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MenuAdminResourceTest {

    private static final String FOOTER = "/api/admin/menus/FOOTER";
    private static final String MAIN = "/api/admin/menus/MAIN";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void menuIsReplacedInOrderAndRebuildsTheSite() throws IOException {
        final String pageId = this.publishedPage("menu-impressum", "Impressum");

        given().contentType(ContentType.JSON)
                .body(List.of(
                        Map.of("labels", Map.of("de", "Impressum", "en", "Legal notice"), "pageId", pageId),
                        Map.of("labels", Map.of("de", "Verband"), "url", "https://example.org")))
                .when().put(FOOTER)
                .then().statusCode(200);

        given().when().get(FOOTER).then().statusCode(200)
                .body("[0].labels.en", is("Legal notice"))
                .body("[0].pageId", is(pageId))
                .body("[1].url", is("https://example.org"));
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/menu-impressum/index.html"));
        assertThat(html).contains("aria-label=\"Fußzeile\">").contains(">Impressum</a>").contains(">Verband</a>");
    }

    /** The admin goes on with the answer: it must be what the next load shows, not what was typed. */
    @Test
    void savingAnswersWithTheMenuAsStored() {
        this.put(List.of(Map.of("labels", Map.of("de", "  Verband "), "url", " https://example.org ")))
                .then().statusCode(200).body("[0].labels.de", is("Verband")).body("[0].url", is("https://example.org"));
        this.put(List.of()).then().statusCode(200).body("size()", is(0));
    }

    @Test
    void entriesMayHaveAnIconFromTheFixedSet() throws IOException {
        final String pageId = this.publishedPage("menu-telefon", "Telefon");
        this.put(List.of(Map.of("labels", Map.of("de", "Anrufen"), "pageId", pageId, "icon", "phone"))).then().statusCode(200);
        given().when().get(FOOTER).then().body("[0].icon", is("phone"));
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/menu-telefon/index.html"));
        assertThat(html).contains("<span class=\"cayu-nav__icon\"><svg").contains("</svg></span>Anrufen</a>");

        this.put(List.of(Map.of("labels", Map.of("de", "X"), "url", "/x/", "icon", "<svg onload=alert(1)>")))
                .then().statusCode(400);
        this.put(List.of(Map.of("labels", Map.of("de", "X"), "url", "/x/", "icon", "rakete")))
                .then().statusCode(400).body("code", is("menu.unknownIcon"));
    }

    @Test
    void mainEntryIsShownAsAButtonButOnlyInTheMainMenu() throws IOException {
        final String pageId = this.publishedPage("menu-termin", "Termin");
        final String start = this.publishedPage("menu-start", "Start");
        given().contentType(ContentType.JSON)
                .body(List.of(Map.of("labels", Map.of("de", "Start"), "pageId", start),
                        Map.of("labels", Map.of("de", "Termin anfragen"), "pageId", pageId, "button", true)))
                .when().put(MAIN).then().statusCode(200);
        given().when().get(MAIN).then().body("[1].button", is(true)).body("[0].button", is(false));
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/menu-start/index.html"));
        assertThat(html).contains("cayu-nav__link--button\" href=\"/menu-termin/\"");

        // not in the footer, not as a sub entry
        given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "Termin"), "pageId", pageId, "button", true)))
                .when().put(FOOTER).then().statusCode(400).body("code", is("menu.buttonOnlyMain"));
        given().contentType(ContentType.JSON)
                .body(List.of(Map.of("labels", Map.of("de", "Start"), "pageId", start),
                        Map.of("labels", Map.of("de", "Termin"), "pageId", pageId, "level", 1, "button", true)))
                .when().put(MAIN).then().statusCode(400).body("code", is("menu.buttonOnlyMain"));
        given().contentType(ContentType.JSON).body(List.of()).when().put(MAIN).then().statusCode(200);
    }

    @Test
    void labelsOfALanguageSwitchedOffStayWithTheMenu() {
        final List<Map<String, Object>> menu = List.of(Map.of("labels", Map.of("de", "Anfahrt", "en", "Directions"), "url", "/x/"));
        this.put(menu).then().statusCode(200);
        try {
            TestSettings.put("site", """
                    {"name": "Praxis Muster", "defaultLanguage": "de", "languages": ["de"], "easyLanguages": []}""");
            // saved again with its English label (e.g. after moving an entry): kept
            this.put(menu).then().statusCode(200).body("[0].labels.en", is("Directions"));
            // a label in a language that is neither switched on nor there yet: refused
            this.put(List.of(Map.of("labels", Map.of("de", "Anfahrt", "fr", "Accès"), "url", "/x/")))
                    .then().statusCode(400).body("code", is("menu.languageNotEnabled"));
        } finally {
            TestSettings.siteWithLanguages();
            given().contentType(ContentType.JSON).body(List.of()).when().put(MAIN).then().statusCode(200);
        }
    }

    @Test
    void invalidItemsAreRejected() {
        this.put(List.of(Map.of("labels", Map.of("de", "Beides"), "url", "https://example.org",
                "pageId", "0192f3c4-0000-7000-8000-000000000000"))).then().statusCode(400).body("code", is("menu.pageOrUrl"));
        this.put(List.of(Map.of("labels", Map.of("de", "Böse"), "url", "javascript:alert(1)")))
                .then().statusCode(400).body("code", is("menu.unsafeUrl"));
        this.put(List.of(Map.of("labels", Map.of("fr", "Français"), "url", "/x/")))
                .then().statusCode(400).body("code", is("menu.languageNotEnabled"));
        this.put(List.of(Map.of("labels", Map.of("de", "Weg"), "pageId", "0192f3c4-0000-7000-8000-000000000000")))
                .then().statusCode(400).body("code", is("menu.pageNotFound"));
        this.put(List.of(Map.of("labels", Map.of(), "url", "/x/"))).then().statusCode(400);
        given().contentType(ContentType.JSON).body(List.of()).when().put("/api/admin/menus/SIDEBAR").then().statusCode(404);
    }

    @Test
    void mainEntriesAreLimitedSubEntriesAreUpToThePeople() {
        final List<Object> before = given().when().get(MAIN).then().extract().path("$");
        try {
            // 15 main entries with 18 sub entries each: a big menu, still fine
            final List<Map<String, Object>> big = new ArrayList<>();
            for (int main = 0; main < 15; main++) {
                big.add(Map.of("labels", Map.of("de", "Haupt " + main), "url", "/h" + main + "/"));
                for (int sub = 0; sub < 18; sub++) {
                    big.add(Map.of("labels", Map.of("de", "Unter " + sub), "url", "/h" + main + "/u" + sub + "/", "level", 1));
                }
            }
            given().contentType(ContentType.JSON).body(big).when().put(MAIN).then().statusCode(200);

            final List<Map<String, Object>> sixteen = new ArrayList<>(big);
            sixteen.add(Map.of("labels", Map.of("de", "Haupt 15"), "url", "/h15/"));
            given().contentType(ContentType.JSON).body(sixteen).when().put(MAIN).then().statusCode(400)
                    .body("code", is("menu.tooManyMainEntries")).body("details.max", is("15"));

            // only against huge requests: 300 entries together
            final List<Map<String, Object>> huge = new ArrayList<>();
            huge.add(Map.of("labels", Map.of("de", "Haupt"), "url", "/h/"));
            for (int sub = 0; sub < 300; sub++) {
                huge.add(Map.of("labels", Map.of("de", "Unter " + sub), "url", "/h/u" + sub + "/", "level", 1));
            }
            given().contentType(ContentType.JSON).body(huge).when().put(MAIN).then().statusCode(400)
                    .body("code", is("menu.tooManyItems")).body("details.max", is("300"));
        } finally {
            given().contentType(ContentType.JSON).body(before).when().put(MAIN).then().statusCode(200);
        }
        // the footer: links side by side, at most 30
        final List<Map<String, Object>> footer = new ArrayList<>();
        for (int index = 0; index < 31; index++) {
            footer.add(Map.of("labels", Map.of("de", "Link " + index), "url", "/f" + index + "/"));
        }
        this.put(footer).then().statusCode(400).body("code", is("menu.tooManyItems")).body("details.max", is("30"));
    }

    @Test
    void subEntriesOpenBelowTheirMainEntry() throws IOException {
        final String services = this.publishedPage("menu-leistungen", "Leistungen");
        final String vaccination = this.publishedPage("menu-impfungen", "Impfungen");
        final String visits = this.publishedPage("menu-hausbesuche", "Hausbesuche");
        try {
            given().contentType(ContentType.JSON)
                    .body(List.of(
                            Map.of("labels", Map.of("de", "Leistungen"), "pageId", services),
                            Map.of("labels", Map.of("de", "Impfungen"), "pageId", vaccination, "level", 1),
                            Map.of("labels", Map.of("de", "Hausbesuche"), "pageId", visits, "level", 1),
                            Map.of("labels", Map.of("de", "Verband"), "url", "https://example.org")))
                    .when().put(MAIN).then().statusCode(200);
            given().when().get(MAIN).then().statusCode(200)
                    .body("level", is(List.of(0, 1, 1, 0)));

            final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/menu-impfungen/index.html"));
            final String desktop = html.substring(html.indexOf("cayu-nav__list"), html.indexOf("cayu-nav__mobile\""));
            // the main entry above the current page is marked; the section's pages are tabs below the header
            assertThat(desktop)
                    .contains("<a class=\"cayu-nav__link cayu-nav__link--section cayu-nav__link--parent\" href=\"/menu-leistungen/\">"
                            + "Leistungen<svg class=\"cayu-more\" viewBox=\"0 0 24 24\" aria-hidden=\"true\"><path d=\"M9 6l6 6l-6 6\"/></svg><span class=\"cayu-visually-hidden\"> (mit Unterseiten)</span></a>")
                    .contains("<a class=\"cayu-nav__link\" href=\"/menu-impfungen/\" aria-current=\"page\">Impfungen</a>")
                    .doesNotContain("data-cayu-menu");
            assertThat(desktop.indexOf("Hausbesuche")).isLessThan(desktop.indexOf("Verband"));
            assertThat(html).contains("<ul class=\"cayu-nav__mobile-sub\">")
                    .contains("<nav class=\"cayu-subnav\" aria-label=\"Untermenü Leistungen\">")
                    .contains("<a class=\"cayu-subnav__link\" href=\"/menu-leistungen/\">Übersicht</a>")
                    .contains("<a class=\"cayu-subnav__link\" href=\"/menu-impfungen/\" aria-current=\"page\">Impfungen</a>");
            // a sub page without pages below: the tabs of its main entry are still there — no way back up needed
            assertThat(html).doesNotContain("cayu-breadcrumbs");

            // without their main entry (its page deleted) the sub entries become main entries
            given().when().delete("/api/admin/pages/" + services).then().statusCode(204);
            given().when().get(MAIN).then().statusCode(200)
                    .body("labels.de", is(List.of("Impfungen", "Hausbesuche", "Verband")))
                    .body("level", is(List.of(0, 0, 0)));

            // a sub entry needs a main entry before it, and only the main menu has them
            given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "X"), "url", "/x/", "level", 1)))
                    .when().put(MAIN).then().statusCode(400).body("code", is("menu.subWithoutMain"));
            this.put(List.of(Map.of("labels", Map.of("de", "A"), "url", "/a/"), Map.of("labels", Map.of("de", "B"), "url", "/b/", "level", 1)))
                    .then().statusCode(400).body("code", is("menu.subWithoutMain"));
        } finally {
            given().contentType(ContentType.JSON).body(List.of()).when().put(MAIN).then().statusCode(200);
        }
    }

    @Test
    void theMainMenuHasThreeLevels() {
        final List<Map<String, Object>> three = List.of(
                Map.of("labels", Map.of("de", "Rathaus"), "url", "/rathaus/"),
                Map.of("labels", Map.of("de", "Bürgerservice"), "url", "/rathaus/buergerservice/", "level", 1),
                Map.of("labels", Map.of("de", "Ausweis"), "url", "/rathaus/buergerservice/ausweis/", "level", 2),
                Map.of("labels", Map.of("de", "Meldewesen"), "url", "/rathaus/buergerservice/melden/", "level", 2),
                Map.of("labels", Map.of("de", "Politik"), "url", "/rathaus/politik/", "level", 1),
                Map.of("labels", Map.of("de", "Leben"), "url", "/leben/"));
        try {
            given().contentType(ContentType.JSON).body(three).when().put(MAIN).then().statusCode(200);
            given().when().get(MAIN).then().statusCode(200).body("level", is(List.of(0, 1, 2, 2, 1, 0)));

            // never a level skipped, never deeper than three
            final List<Map<String, Object>> skipped = List.of(Map.of("labels", Map.of("de", "A"), "url", "/a/"),
                    Map.of("labels", Map.of("de", "C"), "url", "/a/c/", "level", 2));
            given().contentType(ContentType.JSON).body(skipped).when().put(MAIN).then().statusCode(400).body("code", is("menu.subWithoutMain"));
            final List<Map<String, Object>> four = new ArrayList<>(three);
            four.add(3, Map.of("labels", Map.of("de", "Zu tief"), "url", "/zu-tief/", "level", 3));
            given().contentType(ContentType.JSON).body(four).when().put(MAIN).then().statusCode(400);
        } finally {
            given().contentType(ContentType.JSON).body(List.of()).when().put(MAIN).then().statusCode(200);
        }
    }

    @Test
    void tabsShowTheDeepestSectionAndTheWayLeadsBackUp() throws IOException {
        final String town = this.publishedPage("menu-rathaus", "Rathaus");
        final String service = this.publishedPage("menu-buergerservice", "Bürgerservice");
        final String passport = this.publishedPage("menu-ausweis", "Ausweis");
        final String moving = this.publishedPage("menu-melden", "Meldewesen");
        try {
            given().contentType(ContentType.JSON).body(List.of(
                    Map.of("labels", Map.of("de", "Rathaus"), "pageId", town),
                    Map.of("labels", Map.of("de", "Bürgerservice"), "pageId", service, "level", 1),
                    Map.of("labels", Map.of("de", "Ausweis"), "pageId", passport, "level", 2),
                    Map.of("labels", Map.of("de", "Meldewesen"), "pageId", moving, "level", 2))).when().put(MAIN).then().statusCode(200);

            final String deepest = this.read("menu-ausweis");
            // one row of tabs: the pages of "Bürgerservice" (its own as "overview"), not those of "Rathaus" any more
            assertThat(deepest)
                    .contains("<nav class=\"cayu-subnav\" aria-label=\"Untermenü Bürgerservice\">")
                    .contains("<a class=\"cayu-subnav__link\" href=\"/menu-buergerservice/\">Übersicht</a>")
                    .contains("<a class=\"cayu-subnav__link\" href=\"/menu-ausweis/\" aria-current=\"page\">Ausweis</a>")
                    .contains("<a class=\"cayu-subnav__link\" href=\"/menu-melden/\">Meldewesen</a>")
                    .doesNotContain("Untermenü Rathaus");
            // the way back up above the tabs
            assertThat(deepest.indexOf("cayu-breadcrumbs")).isLessThan(deepest.indexOf("cayu-subnav\""));
            // the way here: home, the entries above, the page itself
            final String way = deepest.substring(deepest.indexOf("<nav class=\"cayu-container cayu-breadcrumbs\""), deepest.indexOf("</ol>"));
            assertThat(way).contains("aria-label=\"Sie sind hier\"", ">Startseite</a>", "href=\"/menu-rathaus/\">Rathaus</a>",
                    "href=\"/menu-buergerservice/\">Bürgerservice</a>", "href=\"/menu-ausweis/\" aria-current=\"page\">Ausweis</a>");
            assertThat(way.indexOf("Rathaus")).isLessThan(way.indexOf("Bürgerservice"));
            // in the menu on phones too, below its entry
            assertThat(deepest.substring(deepest.indexOf("cayu-nav__mobile-list"))).contains("href=\"/menu-ausweis/\"");

            // the page of the second level with pages below: their tabs with itself as "overview", and the way
            final String second = this.read("menu-buergerservice");
            assertThat(second).contains("<a class=\"cayu-subnav__link\" href=\"/menu-buergerservice/\" aria-current=\"page\">Übersicht</a>")
                    .contains("cayu-breadcrumbs").doesNotContain("Untermenü Rathaus");
            // a main entry's page needs no way — the menu says it all
            final String main = this.read("menu-rathaus");
            assertThat(main).doesNotContain("cayu-breadcrumbs").contains("aria-label=\"Untermenü Rathaus\"")
                    // a tab with pages below says so: an arrow for the eye, words for screen readers
                    .contains("<a class=\"cayu-subnav__link cayu-subnav__link--parent\" href=\"/menu-buergerservice/\">Bürgerservice"
                            + "<svg class=\"cayu-more\" viewBox=\"0 0 24 24\" aria-hidden=\"true\"><path d=\"M9 6l6 6l-6 6\"/></svg>"
                            + "<span class=\"cayu-visually-hidden\"> (mit Unterseiten)</span></a>");
        } finally {
            given().contentType(ContentType.JSON).body(List.of()).when().put(MAIN).then().statusCode(200);
            for (final String id : List.of(town, service, passport, moving)) {
                given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
            }
        }
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
    }

    private io.restassured.response.Response put(final List<?> items) {
        return given().contentType(ContentType.JSON).body(items).when().put(FOOTER);
    }

    private String publishedPage(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        return id;
    }
}
