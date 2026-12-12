package de.cayu.cms.core.wordpress.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Texts from WordPress that are too long for CaYu: exactly at the limit kept as they are, one more cut to the limit with "…". */
class HtmlToBlocksCutTest {

    private static final String ELLIPSIS = "…";

    @Test
    void headingUpToTheLimit() {
        assertCut(HtmlToBlocks.HEADING_LENGTH);
    }

    @Test
    void imageDescriptionUpToTheLimit() {
        assertCut(HtmlToBlocks.ALT_LENGTH);
    }

    private static void assertCut(final int limit) {
        final String longest = "x".repeat(limit);
        assertThat(HtmlToBlocks.cut(longest, limit)).isEqualTo(longest);
        assertThat(HtmlToBlocks.cut(longest + "x", limit)).hasSize(limit).endsWith(ELLIPSIS);
    }
}
