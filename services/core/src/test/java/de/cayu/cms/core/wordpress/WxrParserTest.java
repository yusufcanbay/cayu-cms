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

        assertThat(export.baseSiteUrl()).isEqualTo("http://localhost:8091");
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
}
