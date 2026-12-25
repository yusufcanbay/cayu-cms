package de.cayu.cms.core.sitetemplate.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** An own template is brought up to date by moving two directories — whatever goes wrong in between, it is never gone. */
class TemplateSwapTest {

    /** The key of an own template: any UUID. */
    private static final String KEY = "019a0000-0000-7000-8000-000000000001";

    @TempDir
    Path directory;

    private Path current;
    private Path old;
    private Path written;

    @BeforeEach
    void paths() {
        this.current = this.directory.resolve(KEY);
        this.old = this.directory.resolve("." + KEY + "-old");
        this.written = this.directory.resolve("." + KEY + "-new");
    }

    @Test
    void theNewOneTakesThePlaceAndTheOldOneIsKeptBeside() throws IOException {
        this.template(this.current, "alt");
        this.template(this.written, "neu");

        SiteTemplates.swap(this.written, this.current, this.old);

        assertThat(this.current.resolve("site.json")).hasContent("neu");
        assertThat(this.old.resolve("site.json")).hasContent("alt");
        assertThat(this.written).doesNotExist();
    }

    /** The new one cannot be moved (here: it is not there) — after the old one was moved away. */
    @Test
    void theOldOneIsBackWhenTheNewOneCannotTakeItsPlace() throws IOException {
        this.template(this.current, "alt");

        assertThatThrownBy(() -> SiteTemplates.swap(this.written, this.current, this.old)).isInstanceOf(IOException.class);

        assertThat(this.current.resolve("site.json")).hasContent("alt");
        assertThat(this.old).doesNotExist();
    }

    /** The server stopped between the two moves: only the hidden old one is left. */
    @Test
    void aTemplateLeftHiddenComesBack() throws IOException {
        this.template(this.old, "alt");

        SiteTemplates.bringBackLeftOver(this.directory);

        assertThat(this.current.resolve("site.json")).hasContent("alt");
        assertThat(this.old).doesNotExist();
    }

    /** The server stopped after both moves: the new one counts. */
    @Test
    void aTemplateInItsPlaceIsNotReplacedByTheOldOne() throws IOException {
        this.template(this.current, "neu");
        this.template(this.old, "alt");

        SiteTemplates.bringBackLeftOver(this.directory);

        assertThat(this.current.resolve("site.json")).hasContent("neu");
    }

    /** A new installation has no directory of own templates yet. */
    @Test
    void withoutOwnTemplatesThereIsNothingToBringBack() {
        final Path missing = this.directory.resolve("site-templates");

        SiteTemplates.bringBackLeftOver(missing);

        assertThat(missing).doesNotExist();
    }

    private void template(final Path place, final String content) throws IOException {
        Files.createDirectories(place);
        Files.writeString(place.resolve("site.json"), content);
    }
}
