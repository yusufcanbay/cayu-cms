package de.cayu.cms.core.wordpress;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.wordpress.control.WxrExport;
import de.cayu.cms.core.wordpress.control.WxrParser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WxrParserTest {

    private WxrExport sample() {
        final InputStream in = this.getClass().getResourceAsStream("/wordpress/export.xml");
        return WxrParser.parse(in);
    }

    @Test
    void readsPagesPostsAndAttachments() {
        final WxrExport export = this.sample();

        assertThat(export.siteUrl()).isEqualTo("http://localhost:8091");
        assertThat(export.items()).extracting(WxrExport.Item::type)
                .containsExactly("page", "post", "page", "page", "nav_menu_item", "attachment");
        final WxrExport.Item about = export.items().get(0);
        assertThat(about.title()).isEqualTo("Über uns");
        assertThat(about.slug()).isEqualTo("%c3%bcber-uns");
        assertThat(about.status()).isEqualTo("publish");
        assertThat(about.content()).contains("<h2 class=\"wp-block-heading\">Unser Team</h2>").doesNotContain("Toll!");
        final WxrExport.Item post = export.items().get(1);
        assertThat(post.date()).isEqualTo(LocalDate.of(2024, 2, 20));
        assertThat(post.thumbnailId()).isEqualTo(10L);
        assertThat(post.content()).startsWith("Ab März").doesNotContain("Kurz: neue Zeiten.");
        // never published: no date
        assertThat(export.items().get(2).date()).isNull();
        final WxrExport.Item image = export.items().get(5);
        assertThat(image.attachmentUrl()).isEqualTo("http://localhost:8091/wp-content/uploads/2024/01/praxis.png");
        assertThat(image.altText()).isEqualTo("Wartezimmer mit hellen Stühlen");
    }

    /** Newer WordPress names its namespaces with https (e.g. the official theme test data) — found with a real export. */
    @Test
    void exportsOfNewerWordPressAreRead() {
        final String newer = """
                <?xml version="1.0"?>
                <rss xmlns:excerpt="https://wordpress.org/export/1.2/excerpt/" xmlns:content="http://purl.org/rss/1.0/modules/content/"
                     xmlns:wp="https://wordpress.org/export/1.2/"><channel><wp:base_site_url>https://example.org</wp:base_site_url>
                <item><title>Über uns</title><wp:post_type>page</wp:post_type><wp:status>publish</wp:status>
                <content:encoded><![CDATA[<p>Hallo</p>]]></content:encoded><excerpt:encoded><![CDATA[Kurz]]></excerpt:encoded></item></channel></rss>""";

        final WxrExport export = WxrParser.parse(new ByteArrayInputStream(newer.getBytes(StandardCharsets.UTF_8)));

        assertThat(export.siteUrl()).isEqualTo("https://example.org");
        assertThat(export.items()).extracting(WxrExport.Item::title).containsExactly("Über uns");
        assertThat(export.items().getFirst().content()).isEqualTo("<p>Hallo</p>");
    }

    @Test
    void externalEntitiesAreNotRead() {
        final String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE rss [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <rss xmlns:wp="http://wordpress.org/export/1.2/"><channel><item><title>&secret;</title>
                <wp:post_type>page</wp:post_type></item></channel></rss>""";

        assertThatThrownBy(() -> WxrParser.parse(new ByteArrayInputStream(xxe.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void otherFilesAreRefused() {
        assertThatThrownBy(() -> WxrParser.parse(new ByteArrayInputStream("<rss><channel/></rss>".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> WxrParser.parse(new ByteArrayInputStream("kein xml".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BadRequestException.class);
    }

    /** A date of spaces, or one too short once they are gone, is no date — the import goes on. */
    @Test
    void aDateOfSpacesIsNoDate() {
        assertThat(this.dateOf("                   ")).isNull();
        assertThat(this.dateOf("   2024-03   ")).isNull();
        assertThat(this.dateOf("  2024-03-01 09:30:00")).isEqualTo(LocalDate.of(2024, 3, 1));
        assertThat(this.dateOf("2024-03-01")).isEqualTo(LocalDate.of(2024, 3, 1));
    }

    private LocalDate dateOf(final String written) {
        final String export = "<rss xmlns:wp=\"http://wordpress.org/export/1.2/\"><channel><wp:base_site_url>https://example.org</wp:base_site_url>"
                + "<item><title>T</title><wp:post_date>" + written
                + "</wp:post_date></item></channel></rss>";
        return WxrParser.parse(new ByteArrayInputStream(export.getBytes(StandardCharsets.UTF_8))).items().getFirst().date();
    }
}
