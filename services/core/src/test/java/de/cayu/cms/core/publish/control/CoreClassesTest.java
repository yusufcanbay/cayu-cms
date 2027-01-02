package de.cayu.cms.core.publish.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The classes core writes into the page are styled where CoreClasses says — a class renamed on one side fails here. */
class CoreClassesTest {

    private static final Path KLAR = Path.of("../themes/basis/theme.css");
    private static final Path EDITOR_FRAME = Path.of("../admin-gui/src/css/editor-frame.css");

    /** Every other theme builds on klar: its CSS comes first (SiteRenderer), so the base styles are there for all. */
    @Test
    void theBaseThemeStylesBodyAndHeader() throws IOException {
        final String css = Files.readString(KLAR);
        assertThat(css).contains("." + CoreClasses.BODY).contains("." + CoreClasses.STICKY_HEADER).contains("." + CoreClasses.BRAND_HEADER)
                .contains("." + CoreClasses.HEADER_ON_PHOTO);
    }

    @Test
    void theEditorStylesTheBlockFrame() throws IOException {
        assertThat(Files.readString(EDITOR_FRAME)).contains("." + CoreClasses.EDIT_BLOCK);
    }
}
