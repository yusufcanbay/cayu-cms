package de.cayu.cms.core.footer;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.country.TestCountries;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

/**
 * The footer as blocks (ticket #45): a website without one shows the footer made from its footer menu, text and design exactly as before; a stored
 * footer is shown as stored, the legal notice and privacy policy added where no link leads to them; pages take no block of the footer.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FooterTest {

    private static final String PAGES = "/api/admin/pages";
    private static final String FOOTER_MENU = "/api/admin/menus/FOOTER";
    private static final String EDITOR_DATA = "/api/admin/editor/";
    private static final String COUNTRY = "/api/admin/settings/country";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void withoutFooter() {
        TestSettings.siteWithLanguages();
        TestSettings.remove(FooterJson.DRAFT);
        TestSettings.remove(FooterJson.PUBLISHED);
    }

    @AfterEach
    void giveBack() {
        TestSettings.remove(FooterJson.DRAFT);
        TestSettings.remove(FooterJson.PUBLISHED);
        given().contentType(ContentType.JSON).body(List.of()).when().put(FOOTER_MENU).then().statusCode(200);
        TestSettings.put("design", "{}");
    }

    @Test
    void theSimpleFooterIsMadeFromTheFooterMenuAsBefore() throws IOException {
        final String imprint = this.publishedPage("footer-impressum");
        try {
            this.footerMenu(imprint);

            // the markup the layout wrote before the footer became blocks
            assertThat(this.footerOf("footer-impressum")).isEqualTo("""
                    <footer class="cayu-footer">
                      <div class="cayu-container">
                        <nav class="cayu-footer__column" aria-label="Fußzeile">
                          <ul class="cayu-footer__list">
                            <li><a class="cayu-footer__link" href="/footer-impressum/" aria-current="page">Impressum</a></li>
                          </ul>
                        </nav>
                      </div>
                    </footer>""");
        } finally {
            this.deletePage(imprint);
        }
    }

    @Test
    void theFooterWithColumnsShowsNameAndTextBeforeTheLinks() throws IOException {
        final String imprint = this.publishedPage("footer-spalten");
        try {
            this.footerMenu(imprint);
            TestSettings.put("design", "{\"footer\": \"columns\"}");
            this.publish(imprint);

            final String footer = this.footerOf("footer-spalten");
            assertThat(footer).startsWith("""
                    <footer class="cayu-footer cayu-footer--columns">
                      <div class="cayu-container cayu-footer__columns">
                        <div class="cayu-footer__column">
                          <p class="cayu-footer__name">Praxis Muster</p>
                        </div>
                        <nav class="cayu-footer__column\"""");
        } finally {
            this.deletePage(imprint);
        }
    }

    @Test
    void aStoredFooterIsShownAndTheLegalNoticeAddedWhereNoLinkLeadsThere() throws IOException {
        final String imprint = this.publishedPage("footer-pflicht");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "t", "type": "footer-text", "data": {"text": {"de": "Für alle da"}}, "options": {"showName": false}},
                                {"id": "l", "type": "footer-links", "data": {"links": [{"label": {"de": "Verband"}, "link": "https://verband.example/"}]}, "options": {}}],
                     "legal": {"imprint": "%s"}}""".formatted(imprint));
            this.publish(imprint);

            final String footer = this.footerOf("footer-pflicht");
            assertThat(footer).contains("<p class=\"cayu-footer__text\">Für alle da</p>").doesNotContain("cayu-footer__name")
                    .contains("cayu-footer--columns");
            assertThat(footer.indexOf("https://verband.example/")).isLessThan(footer.indexOf("href=\"/footer-pflicht/\""));
        } finally {
            this.deletePage(imprint);
        }
    }

    @Test
    void theLegalNoticeGetsColumnOfItsOwnWithoutAnyLinks() throws IOException {
        final String imprint = this.publishedPage("footer-allein");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [], "legal": {"imprint": "%s", "privacy": "nicht-da"}}""".formatted(imprint));
            this.publish(imprint);

            assertThat(this.footerOf("footer-allein")).contains("<nav class=\"cayu-footer__column\" aria-label=\"Fußzeile\">")
                    .contains("href=\"/footer-allein/\" aria-current=\"page\">footer-allein</a>").doesNotContain("cayu-footer--columns");
        } finally {
            this.deletePage(imprint);
        }
    }

    @Test
    void theChosenNumberOfColumnsIsAClassAndTwoListsOfLinksHaveNamesOfTheirOwn() throws IOException {
        final String page = this.publishedPage("footer-spalten");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "t", "type": "footer-text", "data": {}, "options": {"showName": false}},
                                {"id": "h", "type": "footer-hours", "data": {}, "options": {}},
                                {"id": "a", "type": "footer-links", "data": {"links": [{"label": {"de": "Eins"}, "link": "https://eins.example/"}]}, "options": {}},
                                {"id": "b", "type": "footer-links", "data": {"links": [{"label": {"de": "Zwei"}, "link": "https://zwei.example/"}]}, "options": {}}],
                     "legal": {}, "columns": 3}""");
            this.publish(page);

            final String footer = this.footerOf("footer-spalten");
            assertThat(footer).contains("cayu-footer__columns cayu-footer__columns--3\"")
                    .contains("aria-label=\"Fußzeile\">").contains("aria-label=\"Fußzeile 2\">")
                    // a text block without name and text draws no empty column
                    .doesNotContain("<div class=\"cayu-footer__column\">\n    </div>").doesNotContain("cayu-footer__text");
        } finally {
            this.deletePage(page);
        }
    }

    @Test
    void asManyColumnsAsFitHaveNoClassOfTheirOwn() throws IOException {
        final String page = this.publishedPage("footer-auto");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "h", "type": "footer-hours", "data": {}, "options": {}},
                                {"id": "a", "type": "footer-links", "data": {"links": [{"label": {"de": "Eins"}, "link": "https://eins.example/"}]}, "options": {}}],
                     "legal": {}}""");
            this.publish(page);

            assertThat(this.footerOf("footer-auto")).contains("<div class=\"cayu-container cayu-footer__columns\">");
        } finally {
            this.deletePage(page);
        }
    }

    /** English in the USA: 12 hours — in the footer the very same as in the block of the page it takes them from. */
    @Test
    void theOpeningHoursAreWrittenAsInTheBlockOfThePage() throws IOException {
        given().contentType(ContentType.JSON).body(TestCountries.usa()).when().put(COUNTRY).then().statusCode(200);
        // "aa": the first page with opening hours is the one the footer takes them from
        final Map<String, Object> hours = Map.of("type", "opening-hours", "id", "o", "data", Map.of("days",
                List.of(Map.of("day", "mon", "from", "09:00", "to", "12:00", "from2", "14:00", "to2", "17:30"))));
        final String page = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("en", Map.of("slug", "aa-footer-hours", "title", "Hours")),
                        "content", Map.of("blocks", List.of(hours))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "h", "type": "footer-hours", "data": {}, "options": {}}], "legal": {}}""");
            this.publish(page);

            final String html = this.pageOf("en/aa-footer-hours");
            final String inBlock = timesOf(html.substring(0, html.indexOf("<footer")));
            assertThat(inBlock).contains("<time datetime=\"14:00\">2:00");
            assertThat(timesOf(html.substring(html.indexOf("<footer")))).isEqualTo(inBlock);
        } finally {
            this.deletePage(page);
            given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put(COUNTRY).then().statusCode(200);
        }
    }

    @Test
    void theSocialMediaLinksOfTheWebsiteStandInAColumnAndARowSplitsTheColumns() throws IOException {
        final String page = this.publishedPage("footer-rows");
        try {
            TestSettings.put("social", """
                    {"list": [{"platform": "instagram", "url": "https://www.instagram.com/praxis"}]}""");
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "s", "type": "footer-social", "data": {}, "options": {}},
                                {"id": "a", "type": "footer-links", "data": {"links": [{"label": {"de": "Eins"}, "link": "https://eins.example/"}]},
                                 "options": {"span": "row"}},
                                {"id": "b", "type": "footer-links", "data": {"links": [{"label": {"de": "Zwei"}, "link": "https://zwei.example/"}]}, "options": {}}],
                     "legal": {}}""");
            this.publish(page);

            final String footer = this.footerOf("footer-rows");
            // the profile from the settings, in a column of the first grid; the row between; the next column in a grid of its own
            assertThat(footer).containsSubsequence("<div class=\"cayu-container cayu-footer__columns\">", "<div class=\"cayu-footer__column\">",
                    "https://www.instagram.com/praxis", "<div class=\"cayu-container cayu-footer__row\">", "https://eins.example/",
                    "<div class=\"cayu-container cayu-footer__columns\">", "https://zwei.example/");
        } finally {
            TestSettings.remove("social");
            this.deletePage(page);
        }
    }

    @Test
    void aButtonLeadsToItsPageAndAnImageThatIsGoneIsLeftOut() throws IOException {
        final String page = this.publishedPage("footer-knopf");
        try {
            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "b", "type": "footer-button", "data": {"label": {"de": "Termin"}, "link": "page:%s"}, "options": {}},
                                {"id": "g", "type": "footer-button", "data": {"label": {"de": "Weg"}, "link": "page:%s"}, "options": {}},
                                {"id": "i", "type": "footer-image", "data": {"image": "%s", "alt": {"de": "Logo"}}, "options": {}},
                                {"id": "u", "type": "unbekannt", "data": {}, "options": {}}],
                     "legal": {}}""".formatted(page, UUID.randomUUID(), UUID.randomUUID()));
            this.publish(page);

            final String footer = this.footerOf("footer-knopf");
            // a button to a page that is gone, an image that is gone and a type no theme knows show nothing
            assertThat(footer).contains("<a class=\"cayu-button\" href=\"/footer-knopf/\">Termin</a>").doesNotContain(">Weg<")
                    .doesNotContain("<img").contains("cayu-footer--columns");
        } finally {
            this.deletePage(page);
        }
    }

    @Test
    void aPageTakesNoBlockOfTheFooter() {
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "footer-block", "title", "x")),
                        "content", Map.of("blocks", List.of(Map.of("id", "a", "type", "footer-text", "data", Map.of())))))
                .when().post(PAGES).then().statusCode(400);
    }

    private void footerMenu(final String page) {
        given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "Impressum"), "pageId", page)))
                .when().put(FOOTER_MENU).then().statusCode(200);
    }

    @Test
    void anAdminOpensAPageInTheEditorWithTheFooterInTheSameAnswer() {
        final String page = this.publishedPage("footer-editor");
        try {
            // ticket #47: one request — the footer and its components come along for an admin
            given().when().get(EDITOR_DATA + page).then().statusCode(200)
                    .body("page.id", is(page)).body("footer.changed", is(false)).body("footerComponents.place", everyItem(is("footer")))
                    .body("components.type", hasItem("text")).body("pages.id", hasItem(page));
            given().when().get(EDITOR_DATA + UUID.randomUUID()).then().statusCode(404);
        } finally {
            this.deletePage(page);
        }
    }

    private String publishedPage(final String slug) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", List.of())))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        this.publish(id);
        return id;
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private void deletePage(final String id) {
        given().when().delete(PAGES + "/" + id).then().statusCode(204);
    }

    private String footerOf(final String slug) throws IOException {
        final String html = this.pageOf(slug);
        return html.substring(html.indexOf("<footer"), html.indexOf("</footer>") + "</footer>".length());
    }

    private String pageOf(final String path) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + path + "/index.html"));
    }

    /** The first cell with times in a piece of HTML. */
    private static String timesOf(final String html) {
        final int start = html.indexOf("<td>");
        return html.substring(start, html.indexOf("</td>", start));
    }
}
