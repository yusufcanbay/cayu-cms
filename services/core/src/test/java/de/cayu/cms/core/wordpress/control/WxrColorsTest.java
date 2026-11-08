package de.cayu.cms.core.wordpress.control;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The colour of the old website from "wp_global_styles" — palettes as in real exports (Twenty Twenty-Five, a café shop). */
class WxrColorsTest {

    private static WxrExport.Item styles(final String status, final String json) {
        return new WxrExport.Item(1, "wp_global_styles", status, "Custom Styles", "", json, null, null, null, null, null, null);
    }

    @Test
    void theMostColourfulOfThePaletteNotWhiteBlackOrGrey() {
        final String json = """
                {"settings":{"color":{"palette":{"theme":[{"slug":"base","color":"#F8F7F5"},{"slug":"contrast","color":"#191919"},
                 {"slug":"accent-1","color":"#FFFFFF"},{"slug":"accent-2","color":"#F5B684"},{"slug":"accent-4","color":"#5F5F5F"}]}}},
                 "styles":{"color":{"text":"var(--wp--preset--color--accent-4)"}}}""";

        assertThat(WxrColors.of(List.of(styles("publish", json)))).isEqualTo("#f5b684");
    }

    @Test
    void theColourOfLinksComesFirstAlsoByItsSlug() {
        final String json = """
                {"settings":{"color":{"palette":{"custom":[{"slug":"rosa","color":"#EE797C"},{"slug":"blau","color":"#1d4ed8"}]}}},
                 "styles":{"elements":{"link":{"color":{"text":"var(--wp--preset--color--blau)"}}}}}""";

        assertThat(WxrColors.of(List.of(styles("publish", json)))).isEqualTo("#1d4ed8");
    }

    @Test
    void withoutAColourOfItsOwnThereIsNone() {
        final String grey = """
                {"settings":{"color":{"palette":{"theme":[{"slug":"a","color":"#fff"},{"slug":"b","color":"#333"},{"slug":"c","color":"rgb(1,2,3)"}]}}}}""";

        assertThat(WxrColors.of(List.of(styles("publish", grey)))).isNull();
        assertThat(WxrColors.of(List.of(styles("publish", "{}")))).isNull();
        assertThat(WxrColors.of(List.of(styles("publish", "kein json")))).isNull();
        // a draft was never shown
        assertThat(WxrColors.of(List.of(styles("draft", "{\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"x\",\"color\":\"#e11d48\"}]}}}}"))))
                .isNull();
        assertThat(WxrColors.hex("#ABC")).isEqualTo("#aabbcc");
    }
}
