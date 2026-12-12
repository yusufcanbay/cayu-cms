package de.cayu.cms.core.wordpress.control;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** How many latest posts a list of posts from WordPress becomes: 3, 6 or 9 — the next that shows them all, at most 9. */
class PostListCountTest {

    /** The number in the marker: data-count="6" ✓ → 6, data-count="" ✗. */
    private static final Pattern MARKER = Pattern.compile("data-count=\"(\\d+)\"");

    @Test
    void theNextChoiceThatShowsThemAll() {
        // each step of 3, 6, 9 at it and one above it
        assertThat(this.countFor(3)).isEqualTo(3);
        assertThat(this.countFor(4)).isEqualTo(6);
        assertThat(this.countFor(6)).isEqualTo(6);
        assertThat(this.countFor(7)).isEqualTo(9);
        assertThat(this.countFor(9)).isEqualTo(9);
        assertThat(this.countFor(10)).as("more than CaYu shows: the most").isEqualTo(9);
    }

    @Test
    void withoutANumberAsWordPressShowsThem() {
        // latest posts: WordPress shows 5 → 6; a query: one row of 3; broken settings count as none
        assertThat(this.count("<!-- wp:latest-posts /-->")).isEqualTo(6);
        assertThat(this.count("<!-- wp:latest-posts {kaputt} /-->")).isEqualTo(6);
        assertThat(this.count("<!-- wp:query --><p>x</p><!-- /wp:query -->")).isEqualTo(3);
    }

    private int countFor(final int shown) {
        return this.count("<!-- wp:latest-posts {\"postsToShow\":" + shown + "} /-->");
    }

    private int count(final String html) {
        final Matcher marker = MARKER.matcher(HtmlToBlocks.postLists(html));
        assertThat(marker.find()).isTrue();
        // the number in the marker
        final int number = 1;
        return Integer.parseInt(marker.group(number));
    }
}
