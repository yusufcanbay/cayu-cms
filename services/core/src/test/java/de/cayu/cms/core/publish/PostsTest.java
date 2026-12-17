package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * Blog posts: fixed post date, "latest posts" component, blog index per view. Dates lie far in the future, so the
 * posts of this class are always the newest, whatever other tests publish.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class PostsTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void latestPostsShowTheNewestWithDateAndLinkToAllPosts() throws IOException {
        this.post("pt-alt", Map.of("de", this.translation("pt-alt", "Ganz alt", null)), "2090-01-01");
        this.post("pt-drei", Map.of("de", this.translation("pt-drei", "Dritter", null)), "2090-01-02");
        this.post("pt-zwei", Map.of("de", this.translation("pt-zwei", "Zweiter", "Kurz gesagt.")), "2090-01-03");
        this.post("pt-neu", Map.of("de", this.translation("pt-neu", "Neuester", null)), "2090-01-04");

        final String id = this.create("PAGE", Map.of("de", this.translation("pt-liste", "Liste", null)), List.of(
                Map.of("type", "latest-posts", "id", "l1", "data", Map.of("heading", Map.of("de", "Aktuelles")))));
        this.publish(id);
        final String html = this.read("pt-liste/index.html");

        assertThat(html).contains("<h3 class=\"cayu-post__title\"><a href=\"/blog/pt-neu/\">Neuester</a></h3>");
        assertThat(html).contains("<time datetime=\"2090-01-04\">4. Januar 2090</time>");
        assertThat(html).contains("<p class=\"cayu-post__text\">Kurz gesagt.</p>");
        assertThat(html.indexOf("Neuester")).isLessThan(html.indexOf("Zweiter"));
        assertThat(html.indexOf("Zweiter")).isLessThan(html.indexOf("Dritter"));
        // default: three posts
        assertThat(html).doesNotContain("Ganz alt");
        assertThat(html).contains("<a href=\"/blog/\">Alle Beiträge</a>");
    }

    @Test
    void chosenPostsAreShownInTheirOrderAndOnlyWhenOnline() throws IOException {
        final String older = this.post("pt-wahl-alt", Map.of("de", this.translation("pt-wahl-alt", "Wahl alt", null)), "2091-01-01");
        final String newer = this.post("pt-wahl-neu", Map.of("de", this.translation("pt-wahl-neu", "Wahl neu", null)), "2091-01-02");
        this.post("pt-wahl-nicht", Map.of("de", this.translation("pt-wahl-nicht", "Nicht gewählt", null)), "2091-01-03");
        final String draft = this.create("POST", Map.of("de", this.translation("pt-wahl-entwurf", "Wahl Entwurf", null)), List.of());

        // the older one first — the order chosen, not the date
        final String id = this.create("PAGE", Map.of("de", this.translation("pt-wahl", "Auswahl", null)), List.of(
                Map.of("type", "latest-posts", "id", "l1", "data", Map.of("selection", "chosen", "posts", List.of(older, draft, newer)))));
        this.publish(id);
        final String html = this.read("pt-wahl/index.html");

        assertThat(html).contains("Wahl alt").contains("Wahl neu").doesNotContain("Nicht gewählt");
        assertThat(html.indexOf("Wahl alt")).isLessThan(html.indexOf("Wahl neu"));
        // a draft appears once it is online
        assertThat(html).doesNotContain("Wahl Entwurf");

        // only ids, each once
        for (final Object posts : List.of(List.of("kein-uuid"), List.of(older, older), "nicht-als-liste")) {
            given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations",
                            Map.of("de", this.translation("pt-wahl-falsch", "Falsch", null)), "content", Map.of("blocks", List.of(
                                    Map.of("type", "latest-posts", "id", "l1", "data", Map.of("selection", "chosen", "posts", posts))))))
                    .when().post(PAGES).then().statusCode(400).body("code", org.hamcrest.Matchers.is("block.invalidValue"));
        }
    }

    @Test
    void shortTextStandsBelowThePostTitleAndInTheListOtherwiseTheBeginningOfTheText() throws IOException {
        // with a short text: below the title of the post and in the list
        final String withLead = this.create("POST", Map.of("de", this.translation("pt-kurz", "Mit Kurztext", "Vom 4. bis 15. August zu.")),
                List.of(Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>In dringenden Fällen …</p>")))));
        this.update(withLead, Map.of("de", this.translation("pt-kurz", "Mit Kurztext", "Vom 4. bis 15. August zu.")), "2092-01-02");
        this.publish(withLead);
        // without one: the list shows the beginning of the text, cut at a word
        final String long_ = "<p>Ab <strong>sofort</strong> impfen wir gegen Grippe &amp; Corona. " + "Bitte bringen Sie den Impfpass mit. ".repeat(8) + "</p>";
        final String withoutLead = this.create("POST", Map.of("de", this.translation("pt-ohne", "Ohne Kurztext", null)),
                List.of(Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", long_)))));
        this.update(withoutLead, Map.of("de", this.translation("pt-ohne", "Ohne Kurztext", null)), "2092-01-01");
        this.publish(withoutLead);

        final String post = this.read("blog/pt-kurz/index.html");
        assertThat(post).contains("<p class=\"cayu-post-lead\">Vom 4. bis 15. August zu.</p>")
                .contains("<meta name=\"description\" content=\"Vom 4. bis 15. August zu.\">");
        assertThat(this.read("blog/pt-ohne/index.html")).doesNotContain("cayu-post-lead")
                .contains("<meta name=\"description\" content=\"Ab sofort impfen wir gegen Grippe &amp; Corona.");

        final String list = this.read("blog/index.html");
        assertThat(list).contains("<p class=\"cayu-post__text\">Vom 4. bis 15. August zu.</p>");
        final String teaser = list.substring(list.indexOf("Ab sofort impfen"));
        assertThat(teaser.substring(0, teaser.indexOf("</p>"))).endsWith(" …").hasSizeLessThan(175);
    }

    @Test
    void pagesDescribeThemselvesWithTheBeginningOfTheirText() throws IOException {
        // a description typed into the old hidden field is no longer used for pages
        final String id = this.create("PAGE", Map.of("de", this.translation("pt-seite-text", "Seite", "Alte versteckte Beschreibung")),
                List.of(Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", "<p>Wir sind für Sie da.</p>")))));
        this.publish(id);
        assertThat(this.read("pt-seite-text/index.html")).contains("<meta name=\"description\" content=\"Wir sind für Sie da.\">")
                .doesNotContain("Alte versteckte Beschreibung").doesNotContain("cayu-post-lead");
    }

    @Test
    void blogIndexListsEveryPostOfItsLanguage() throws IOException {
        this.post("pt-index-de", Map.of(
                "de", this.translation("pt-index-de", "Sommerpause", null),
                "de-x-easy", this.translation(null, "Die Praxis macht Urlaub", null),
                "en", this.translation("pt-index-en", "Summer break", null)), "2080-02-01");

        final String german = this.read("blog/index.html");
        assertThat(german).contains("<title>Beiträge – Praxis Muster</title>");
        assertThat(german).contains("<h1 class=\"cayu-page-title\">Beiträge</h1>");
        assertThat(german).contains("<h2 class=\"cayu-post__title\"><a href=\"/blog/pt-index-de/\">Sommerpause</a></h2>");
        assertThat(german).doesNotContain("Alle Beiträge");
        final String english = this.read("en/blog/index.html");
        assertThat(english).contains("<h1 class=\"cayu-page-title\">Posts</h1>");
        assertThat(english).contains("<a href=\"/en/blog/pt-index-en/\">Summer break</a>");
        // English on a website in Germany: written as in en-DE
        assertThat(english).contains("1 February 2080");
        assertThat(english).doesNotContain("Sommerpause");
        assertThat(this.read("sitemap.xml")).contains("/blog/</loc>").contains("/en/blog/</loc>");

        // linked like pages: hreflang and language switcher between languages, easy-language list and back
        assertThat(german).contains("<link rel=\"alternate\" hreflang=\"en\" href=\"http://localhost:8080/en/blog/\">")
                .contains("<link rel=\"alternate\" hreflang=\"x-default\" href=\"http://localhost:8080/blog/\">")
                .contains("href=\"/en/blog/\" lang=\"en\" hreflang=\"en\"")
                .contains("<a class=\"cayu-easy-link\" href=\"/leichte-sprache/blog/\">");
        assertThat(english).contains("<link rel=\"alternate\" hreflang=\"de\" href=\"http://localhost:8080/blog/\">")
                .doesNotContain("cayu-easy-link");
        final String easy = this.read("leichte-sprache/blog/index.html");
        assertThat(easy).contains("Die Praxis macht Urlaub")
                .contains("<a class=\"cayu-easy-link\" href=\"/blog/\">")
                .doesNotContain("rel=\"alternate\" hreflang");

        // a feed per view beside the list, named in the head of every page of the view, so feed apps find it (ticket #10)
        assertThat(german).contains("<link rel=\"alternate\" type=\"application/atom+xml\" title=\"Praxis Muster: Beiträge\" href=\"/blog/feed.xml\">");
        assertThat(this.read("blog/pt-index-de/index.html")).contains("href=\"/blog/feed.xml\"");
        assertThat(english).contains("href=\"/en/blog/feed.xml\"");
        assertThat(easy).contains("href=\"/leichte-sprache/blog/feed.xml\"");
        assertThat(this.read("blog/feed.xml")).startsWith("<?xml").contains("<feed xmlns=\"http://www.w3.org/2005/Atom\" xml:lang=\"de\">")
                .contains("<title>Sommerpause</title>", "<link rel=\"alternate\" type=\"text/html\" href=\"http://localhost:8080/blog/pt-index-de/\"/>")
                .doesNotContain("Summer break");
        assertThat(this.read("en/blog/feed.xml")).contains("xml:lang=\"en\"", "<title>Summer break</title>").doesNotContain("Sommerpause");
        assertThat(this.read("leichte-sprache/blog/feed.xml")).contains("<title>Die Praxis macht Urlaub</title>");
    }

    @Test
    void firstPublishingSetsTheDateAndRepublishingKeepsIt() throws IOException {
        final Map<String, Object> translations = Map.of("de", this.translation("pt-datum", "Neu im Team", null));
        final String id = this.create("POST", translations, List.of());
        this.publish(id);
        // the day where the website is (its time zone), as the server sets it — not the one in UTC (wrong after midnight)
        final String today = this.siteClock.today().toString();
        given().when().get(PAGES + "/" + id).then().body("postDate", is(today));
        assertThat(this.read("blog/pt-datum/index.html")).contains("<p class=\"cayu-page-date\"><time datetime=\"" + today + "\">");

        this.update(id, translations, "2089-12-24");
        this.publish(id);
        given().when().get(PAGES + "/" + id).then().body("postDate", is("2089-12-24"));
        assertThat(this.read("blog/pt-datum/index.html")).contains("<time datetime=\"2089-12-24\">24. Dezember 2089</time>");

        // saving without a date keeps it
        this.update(id, translations, null);
        this.publish(id);
        given().when().get(PAGES + "/" + id).then().body("postDate", is("2089-12-24"));
    }

    @Test
    void pagesHaveNoPostDate() throws IOException {
        final Map<String, Object> translations = Map.of("de", this.translation("pt-seite", "Seite", null));
        final String id = this.create("PAGE", translations, List.of());
        this.update(id, translations, "2090-01-01");
        this.publish(id);

        given().when().get(PAGES + "/" + id).then().body("postDate", nullValue());
        assertThat(this.read("pt-seite/index.html")).doesNotContain("cayu-page-date");
    }

    /** Creates a post, gives it its date and publishes it; its id. */
    private String post(final String slug, final Map<String, Object> translations, final String date) {
        final String id = this.create("POST", translations, List.of());
        this.update(id, translations, date);
        this.publish(id);
        return id;
    }

    private String create(final String type, final Map<String, Object> translations, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", type, "translations", translations, "content", Map.of("blocks", blocks)))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private void update(final String id, final Map<String, Object> translations, final String date) {
        final JsonPath page = given().when().get(PAGES + "/" + id).then().statusCode(200).extract().jsonPath();
        final Map<String, Object> body = new HashMap<>();
        body.put("translations", translations);
        body.put("content", page.getMap("content"));
        body.put("postDate", date);
        body.put("version", page.getLong("version"));
        given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id).then().statusCode(200);
    }

    private Map<String, Object> translation(final String slug, final String title, final String description) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        translation.put("description", description);
        return translation;
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private String read(final String file) throws IOException {
        final Path current = this.siteConfig.dir().toAbsolutePath().resolve("current");
        return Files.readString(current.resolve(file), StandardCharsets.UTF_8);
    }
}
