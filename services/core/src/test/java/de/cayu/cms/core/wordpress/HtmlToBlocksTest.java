package de.cayu.cms.core.wordpress;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.wordpress.control.HtmlToBlocks;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

class HtmlToBlocksTest {

    private static final String OLD_SITE = "https://alte-praxis.de";
    private static final Map<String, String> IMAGES = Map.of(
            "https://alte-praxis.de/wp-content/uploads/2024/01/praxis-1024x768.jpg", "m1");

    private HtmlToBlocks.Result convert(final String html) {
        return HtmlToBlocks.convert(html, "de", OLD_SITE, IMAGES::get);
    }

    private List<String> types(final HtmlToBlocks.Result result) {
        return StreamSupport.stream(result.blocks().spliterator(), false).map(block -> block.path("type").asText()).toList();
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
        assertThat(blocks.get(0).at("/data/text/de").asText()).isEqualTo("Unser Team");
        assertThat(blocks.get(0).at("/data/level").asInt()).isEqualTo(2);
        // links to the old site become addresses of this site
        assertThat(blocks.get(1).at("/data/text/de").asText()).contains("<strong>für Sie</strong>").contains("href=\"/kontakt/\"");
        assertThat(blocks.get(2).at("/data/image").asText()).isEqualTo("m1");
        assertThat(blocks.get(2).at("/data/alt/de").asText()).isEqualTo("Wartezimmer");
        assertThat(blocks.get(2).at("/data/caption/de").asText()).isEqualTo("Unser Wartezimmer");
        assertThat(blocks.get(3).at("/data/text/de").asText()).contains("<li>Vorsorge</li>");
        // h5 → the deepest level CaYu offers
        assertThat(blocks.get(4).at("/data/level").asInt()).isEqualTo(4);
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void classicContentGetsParagraphsLikeWordPressShowsThem() {
        final HtmlToBlocks.Result result = this.convert("Ab März gelten neue Sprechzeiten.\nMontag bis Freitag.\n\nZweiter Absatz.");

        assertThat(this.types(result)).containsExactly("text");
        assertThat(result.blocks().get(0).at("/data/text/de").asText())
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
        assertThat(result.blocks().get(0).at("/data/text/de").asText()).isEqualTo("<p>Vorher  nachher Text</p>");
        assertThat(result.blocks().get(1).at("/data/text/de").asText()).isEqualTo("<p>Tag – Zeit</p><p>Montag – 8–12 Uhr</p>");
        assertThat(result.warnings()).containsExactly(
                "Shortcode [gallery] entfernt",
                "Shortcode [caption] entfernt",
                "Eingebetteter Inhalt entfernt (iframe, www.youtube.com)",
                "Bild nicht übernommen: https://anderswo.de/bild.jpg",
                "Tabelle als Text übernommen",
                "Eingebetteter Inhalt entfernt (script)");
    }
}
