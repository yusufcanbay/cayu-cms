package de.cayu.cms.core.wordpress;

import tools.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.wordpress.control.HtmlToBlocks;
import de.cayu.cms.core.wordpress.control.ImportWarning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class HtmlToBlocksTest {

    /** Lists without an end in the prepared page below. */
    private static final int UNCLOSED_LISTS = 20_000;
    /** Far more than reading the page takes now, far less than it took before. */
    private static final Duration QUICKLY = Duration.ofSeconds(10);
    private static final String OLD_SITE = "https://alte-praxis.de";
    private static final Map<String, String> IMAGES = Map.of(
            "https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg", "m1");

    /** Where the pages of the old site are here — as the import gives them (WordPress' dated path of a post → its address in the blog). */
    private static final Map<String, String> ADDRESSES = Map.of("/kontakt/", "/kontakt/", "/2010/09/10/sommerfest/", "/blog/sommerfest/");

    private HtmlToBlocks.Result convert(final String html) {
        return HtmlToBlocks.convert(html, "de", OLD_SITE, IMAGES::get, link -> ADDRESSES.get(link.getRawPath()));
    }

    @Test
    void aMarkerOfLatestPostsInTheContentItselfTakesTheSmallestCount() {
        // in the WordPress content as it came (not made by the import): no count — before, the whole import ended
        final HtmlToBlocks.Result result = this.convert("<p>Neues</p><cayu-posts></cayu-posts>");
        assertThat(this.types(result)).containsExactly("text", "latest-posts");
        assertThat(result.blocks().get(1).at("/options/count").asInt()).isEqualTo(3);
    }

    @Test
    void manyListsWithoutAnEndAreReadQuickly() {
        // a prepared export: thousands of lists that never end — before, each one searched to the end of the page (hours for a large one)
        final String unclosed = "<!-- wp:query {\"query\":{\"perPage\":3}} --><p>x</p>".repeat(UNCLOSED_LISTS);
        final HtmlToBlocks.Result result = assertTimeoutPreemptively(QUICKLY, () -> this.convert(unclosed + "<!-- /wp:query -->"));
        assertThat(this.types(result)).contains("latest-posts");
    }

    private List<String> types(final HtmlToBlocks.Result result) {
        return StreamSupport.stream(result.blocks().spliterator(), false).map(block -> block.path("type").asString()).toList();
    }

    /** Lists of posts WordPress fills in (block themes: a gallery of posts in columns) become CaYu's latest posts — once per page. Found in a real export. */
    @Test
    void listsOfPostsBecomeTheLatestPosts() {
        final String query = """
                <!-- wp:query {"queryId":30,"query":{"perPage":2,"postType":"post"}} --><div class="wp-block-query"><!-- wp:post-template -->
                <!-- wp:post-featured-image /--><!-- wp:post-title /--><!-- /wp:post-template --></div><!-- /wp:query -->""";
        final HtmlToBlocks.Result result = this.convert("<p>Unsere Bilder</p><div class=\"wp-block-columns\">" + query + query + query + "</div>"
                + "<!-- wp:latest-posts {\"postsToShow\":2} /--><p>Ende</p>");

        assertThat(this.types(result)).containsExactly("text", "latest-posts", "text");
        // three lists of two and one of two: 8 → 9
        assertThat(result.blocks().get(1).at("/options/count").asInt()).isEqualTo(9);
        assertThat(result.blocks().get(1).at("/data/selection").asString()).isEqualTo("latest");
    }

    /** Text in brackets written by people stays — WordPress shows it as it is; only shortcodes (small letters) go. Found in a real export. */
    @Test
    void textInBracketsStaysOnlyShortcodesGo() {
        final HtmlToBlocks.Result result = this.convert("<p>Route A: [Example Area 1] - [Name] [gallery ids=\"1,2\"]</p>");

        assertThat(result.blocks().get(0).at("/data/text/de").asString()).contains("Route A: [Example Area 1] - [Name]").doesNotContain("gallery");
        assertThat(result.warnings()).containsExactly(ImportWarning.SHORTCODE_REMOVED.with(Map.of(ImportWarning.NAME, "gallery")));
    }

    /** Found with the official WordPress test data: dated paths of posts, relative links and links to what did not come along. */
    @Test
    void linksToTheOldSiteLeadToTheNewAddressesOrBecomeText() {
        final HtmlToBlocks.Result result = this.convert("""
                <p><a href="https://www.alte-praxis.de/2010/09/10/sommerfest/">Sommerfest</a>, <a href="/kontakt/">Kontakt</a>,
                <a href="https://alte-praxis.de/category/news/">alle Neuigkeiten</a> und <a href="https://example.org/">anderswo</a>.</p>
                """);

        final String text = result.blocks().get(0).at("/data/text/de").asString();
        assertThat(text).contains("<a href=\"/blog/sommerfest/\">Sommerfest</a>").contains("<a href=\"/kontakt/\">Kontakt</a>")
                .contains("<a href=\"https://example.org/\"").contains("alle Neuigkeiten").doesNotContain("category");
        assertThat(result.warnings()).contains(ImportWarning.OLD_SITE_LINK.with(Map.of(ImportWarning.TEXT, "alle Neuigkeiten")));
    }

    @Test
    void gutenbergContentBecomesHeadingsTextAndImages() {
        final HtmlToBlocks.Result result = this.convert("""
                <!-- wp:heading --><h2 class="wp-block-heading">Unser Team</h2><!-- /wp:heading -->
                <!-- wp:paragraph --><p>Wir sind <strong>für Sie</strong> da. <a href="https://alte-praxis.de/kontakt/">Kontakt</a></p><!-- /wp:paragraph -->
                <!-- wp:image --><figure class="wp-block-image"><img src="https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg" alt="Wartezimmer"/><figcaption>Unser Wartezimmer</figcaption></figure><!-- /wp:image -->
                <!-- wp:list --><ul><li>Vorsorge</li><li>Impfungen</li></ul><!-- /wp:list -->
                <h5>Kleine Überschrift</h5>
                """);

        assertThat(this.types(result)).containsExactly("heading", "text", "image", "text", "heading");
        final JsonNode blocks = result.blocks();
        assertThat(blocks.get(0).at("/data/text/de").asString()).isEqualTo("Unser Team");
        assertThat(blocks.get(0).at("/data/level").asInt()).isEqualTo(2);
        // links to the old site become addresses of this site
        assertThat(blocks.get(1).at("/data/text/de").asString()).contains("<strong>für Sie</strong>").contains("href=\"/kontakt/\"");
        assertThat(blocks.get(2).at("/data/image").asString()).isEqualTo("m1");
        assertThat(blocks.get(2).at("/data/alt/de").asString()).isEqualTo("Wartezimmer");
        assertThat(blocks.get(2).at("/data/caption/de").asString()).isEqualTo("Unser Wartezimmer");
        assertThat(blocks.get(3).at("/data/text/de").asString()).contains("<li>Vorsorge</li>");
        // h5 → the deepest level CaYu offers
        assertThat(blocks.get(4).at("/data/level").asInt()).isEqualTo(4);
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void classicContentGetsParagraphsLikeWordPressShowsThem() {
        final HtmlToBlocks.Result result = this.convert("Ab März gelten neue Sprechzeiten.\nMontag bis Freitag.\n\nZweiter Absatz.");

        assertThat(this.types(result)).containsExactly("text");
        assertThat(result.blocks().get(0).at("/data/text/de").asString())
                .isEqualTo("<p>Ab März gelten neue Sprechzeiten.<br>Montag bis Freitag.</p><p>Zweiter Absatz.</p>");
    }

    @Test
    void shortcodesEmbedsAndMissingImagesAreLeftOutAndReported() {
        final HtmlToBlocks.Result result = this.convert("""
                <p>Vorher [gallery ids="1,2"] nachher [caption]Text[/caption]</p>
                <figure><iframe src="https://www.youtube.com/embed/abc"></iframe></figure>
                <p><img src="https://anderswo.de/bild.jpg" alt="x"></p>
                <table><tr><th>Tag</th><th>Zeit</th></tr><tr><td>Montag</td><td>8–12 Uhr</td></tr></table>
                <hr>
                <script>alert(1)</script>
                """);

        assertThat(this.types(result)).containsExactly("text", "text", "divider");
        assertThat(result.blocks().get(0).at("/data/text/de").asString()).isEqualTo("<p>Vorher  nachher Text</p>");
        assertThat(result.blocks().get(1).at("/data/text/de").asString()).isEqualTo("<p>Tag – Zeit</p><p>Montag – 8–12 Uhr</p>");
        assertThat(result.warnings()).containsExactly(
                ImportWarning.SHORTCODE_REMOVED.with(Map.of(ImportWarning.NAME, "gallery")),
                ImportWarning.SHORTCODE_REMOVED.with(Map.of(ImportWarning.NAME, "caption")),
                ImportWarning.EMBED_REMOVED_FROM.with(Map.of(ImportWarning.ELEMENT, "iframe", ImportWarning.HOST, "www.youtube.com")),
                ImportWarning.IMAGE_NOT_TAKEN.with(Map.of(ImportWarning.ADDRESS, "https://anderswo.de/bild.jpg")),
                ImportWarning.TABLE_AS_TEXT.with(Map.of()),
                ImportWarning.EMBED_REMOVED.with(Map.of(ImportWarning.ELEMENT, "script")));
    }

    @Test
    void textInsideOtherElementsQuotesAndImagesInTextAreKept() {
        final HtmlToBlocks.Result result = this.convert("""
                <div>Lose Zeile im Kasten</div>
                <img src="https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg" alt="Wartezimmer">
                <blockquote><p>Sehr freundlich.</p><p>Gern wieder.</p></blockquote>
                <address>Hauptstraße 1, Musterstadt</address>
                <p>Vorher <a href="https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg"><img
                    src="https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg" alt="groß"></a> nachher
                    <iframe src="https://maps.example/x"></iframe> und <a href="https://alte-praxis.de/kontakt/#weg">Kontakt</a>.</p>
                <h3>   </h3>
                <p><img src=""></p>
                """);

        assertThat(this.types(result)).containsExactly("text", "image", "text", "image");
        assertThat(result.blocks().get(0).at("/data/text/de").asString()).isEqualTo("<p>Lose Zeile im Kasten</p>");
        assertThat(result.blocks().get(1).at("/data/alt/de").asString()).isEqualTo("Wartezimmer");
        // a quote keeps its paragraphs, an address becomes one; the image in the text is a block of its own, its empty
        // link to the large version goes, a link within the old site becomes an address here
        assertThat(result.blocks().get(2).at("/data/text/de").asString())
                .startsWith("<p>Sehr freundlich.</p><p>Gern wieder.</p><p>Hauptstraße 1, Musterstadt</p>")
                .contains("Vorher").contains("nachher").contains("<a href=\"/kontakt/#weg\">Kontakt</a>")
                .doesNotContain("<img").doesNotContain("iframe").doesNotContain("uploads");
        assertThat(result.blocks().get(3).at("/data/alt/de").asString()).isEqualTo("groß");
        assertThat(result.warnings()).containsExactly(ImportWarning.EMBED_REMOVED_FROM.with(Map.of(ImportWarning.ELEMENT, "iframe", ImportWarning.HOST, "maps.example")));
    }
}
