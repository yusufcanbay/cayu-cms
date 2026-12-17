package de.cayu.cms.core.publish.control;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterTone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The website stays online whatever happens while a new one is made: a failure while rendering writes nothing, one while writing leaves the
 * one before online — visitors see the old website or the complete new one, never half of one. A failed attempt leaves nothing behind that could
 * push a good release out of the kept ones.
 */
class WebsiteStaysOnlineTest {

    private static final String PAGE = "index.html";

    @TempDir
    Path dir;

    private SiteWriter writer;

    @BeforeEach
    void writer() {
        this.writer = new SiteWriter();
        this.writer.siteConfig = new SiteConfig() {
            @Override
            public Path dir() {
                return WebsiteStaysOnlineTest.this.dir;
            }

            @Override
            public String baseUrl() {
                return "http://localhost";
            }
        };
    }

    @Test
    void aNewWebsiteReplacesTheOldOneAtOnce() throws IOException {
        this.writer.write(this.site("alt"));
        this.writer.write(this.site("neu"));

        assertThat(this.online()).isEqualTo("neu");
        assertThat(this.releases()).hasSize(2);
    }

    @Test
    void aFailureWhileRenderingWritesNothing() throws IOException {
        this.writer.write(this.site("alt"));
        final SiteGenerator generator = new SiteGenerator();
        generator.siteWriter = this.writer;
        generator.siteRenderer = new SiteRenderer() {
            @Override
            public SiteFiles render(final SiteModel model) {
                throw new IllegalStateException("a template that cannot be rendered");
            }
        };
        final SiteModel model = new SiteModel(1, null, null, true, null, null, null, null, null, null, null, null, null, null, null, null, null, false, Map.of(), List.of(), null, Map.of(), List.of(), List.of(), List.of(), FooterColumns.NONE, FooterTone.LIGHT);

        assertThatThrownBy(() -> generator.renderAndWrite(model)).isInstanceOf(IllegalStateException.class);

        assertThat(this.online()).isEqualTo("alt");
        assertThat(this.releases()).hasSize(1);
    }

    @Test
    void aFailureWhileWritingPagesKeepsTheOldWebsiteOnline() throws IOException {
        this.writer.write(this.site("alt"));
        final Path before = this.current();
        // the first page is written, then one that would leave the release stops it half-way
        final Map<String, byte[]> pages = new LinkedHashMap<>();
        pages.put(PAGE, this.bytes("neu"));
        pages.put("../outside.html", this.bytes("böse"));

        assertThatThrownBy(() -> this.writer.write(new SiteFiles(pages, Map.of()))).isInstanceOf(IllegalArgumentException.class);

        assertThat(this.online()).isEqualTo("alt");
        assertThat(this.current()).isEqualTo(before);
        assertThat(this.releases()).containsExactly(before);
        assertThat(this.dir.resolve("outside.html")).doesNotExist();
    }

    @Test
    void aMissingMediumKeepsTheOldWebsiteOnline() throws IOException {
        this.writer.write(this.site("alt"));
        final Path before = this.current();
        final SiteFiles broken = new SiteFiles(Map.of(PAGE, this.bytes("neu")), Map.of("media/x/foto.jpg", this.dir.resolve("gibt-es-nicht.jpg")));

        assertThatThrownBy(() -> this.writer.write(broken)).isInstanceOf(UncheckedIOException.class);

        assertThat(this.online()).isEqualTo("alt");
        assertThat(this.releases()).containsExactly(before);
    }

    @Test
    void manyFailuresNeverPushOutAGoodRelease() throws IOException {
        this.writer.write(this.site("eins"));
        this.writer.write(this.site("zwei"));
        final List<Path> good = this.releases();
        for (int attempt = 0; attempt < SiteWriter.KEEP_RELEASES + 1; attempt++) {
            final SiteFiles broken = new SiteFiles(Map.of(PAGE, this.bytes("kaputt")), Map.of("media/x/foto.jpg", this.dir.resolve("fehlt.jpg")));
            assertThatThrownBy(() -> this.writer.write(broken)).isInstanceOf(UncheckedIOException.class);
        }

        assertThat(this.online()).isEqualTo("zwei");
        assertThat(this.releases()).containsExactlyInAnyOrderElementsOf(good);
    }

    @Test
    void theLastReleasesStayTheCurrentAmongThem() throws IOException {
        for (int run = 1; run <= SiteWriter.KEEP_RELEASES + 2; run++) {
            this.writer.write(this.site("stand " + run));
        }

        assertThat(this.online()).isEqualTo("stand " + (SiteWriter.KEEP_RELEASES + 2));
        assertThat(this.releases()).hasSize(SiteWriter.KEEP_RELEASES).contains(this.current());
    }

    private SiteFiles site(final String text) {
        return new SiteFiles(Map.of(PAGE, this.bytes(text)), Map.of());
    }

    private byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** What a visitor gets: the page in the release current points to. */
    private String online() throws IOException {
        return Files.readString(this.dir.resolve(SiteWriter.CURRENT).resolve(PAGE));
    }

    private Path current() throws IOException {
        return this.dir.resolve(SiteWriter.CURRENT).toRealPath();
    }

    private List<Path> releases() throws IOException {
        try (Stream<Path> list = Files.list(this.dir.resolve(SiteWriter.RELEASES))) {
            return list.map(this::real).sorted().toList();
        }
    }

    private Path real(final Path path) {
        try {
            return path.toRealPath();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
