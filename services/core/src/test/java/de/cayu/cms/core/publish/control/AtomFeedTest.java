package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The Atom feed of the posts: the newest up to the limit, times with offset, text a feed app reads, no feed without posts. */
class AtomFeedTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final AtomFeed.Feed FEED = new AtomFeed.Feed("Schule: Beiträge", "de", "https://schule.example/blog/feed.xml",
            "https://schule.example/blog/", "https://schule.example", BERLIN);
    /** The day of the newest post; each older one a day before. */
    private static final LocalDate NEWEST = LocalDate.of(2026, 12, 10);

    @Test
    void theNewestPostsUpToTheLimit() {
        // exactly the limit: all in; one more: the oldest stays out
        assertThat(entries(AtomFeed.of(posts(AtomFeed.MAX_ENTRIES), FEED, "Schule"))).isEqualTo(AtomFeed.MAX_ENTRIES);
        final String more = AtomFeed.of(posts(AtomFeed.MAX_ENTRIES + 1), FEED, "Schule");
        assertThat(entries(more)).isEqualTo(AtomFeed.MAX_ENTRIES);
        assertThat(more).contains("<title>Beitrag " + AtomFeed.MAX_ENTRIES + "</title>").doesNotContain("<title>Beitrag " + (AtomFeed.MAX_ENTRIES + 1) + "</title>");
    }

    @Test
    void withoutPostsNoFeed() {
        assertThat(AtomFeed.of(List.of(), FEED, "Schule")).isNull();
    }

    /** A post needs its time in a feed (RFC 4287 section 4.1.2); one without a day comes only from a file made by hand. */
    @Test
    void postsWithoutADayStayOut() {
        final SiteModel.PostLink undated = new SiteModel.PostLink("p9", "Ohne Tag", null, "/blog/ohne-tag/", null);
        assertThat(AtomFeed.of(List.of(undated), FEED, "Schule")).isNull();

        final List<SiteModel.PostLink> posts = new ArrayList<>(posts(1));
        posts.addFirst(undated);
        final String xml = AtomFeed.of(posts, FEED, "Schule");
        assertThat(entries(xml)).isEqualTo(1);
        assertThat(xml).contains("<title>Beitrag 1</title>").doesNotContain("Ohne Tag");
    }

    @Test
    void theFeedAndEachPostAsAFeedAppReadsThem() {
        final List<SiteModel.PostLink> posts = List.of(
                new SiteModel.PostLink("p1", "Fest & Feier <heute>", "Kuchen \"frisch\"", "/blog/fest/", NEWEST),
                new SiteModel.PostLink("p2", "Ohne Text", " ", "/blog/ohne/", NEWEST.minusDays(1)));
        final String xml = AtomFeed.of(posts, FEED, "Schule & Hort");
        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<feed xmlns=\"http://www.w3.org/2005/Atom\" xml:lang=\"de\">\n")
                .endsWith("</feed>\n")
                .contains("<id>https://schule.example/blog/feed.xml</id>", "<link rel=\"self\" type=\"application/atom+xml\" href=\"https://schule.example/blog/feed.xml\"/>",
                        "<link rel=\"alternate\" type=\"text/html\" href=\"https://schule.example/blog/\"/>", "<author><name>Schule &amp; Hort</name></author>")
                // the feed changed with its newest post
                .contains("  <updated>2026-12-10T00:00:00+01:00</updated>\n")
                .contains("<title>Fest &amp; Feier &lt;heute&gt;</title>", "<summary>Kuchen &quot;frisch&quot;</summary>",
                        "<id>https://schule.example/blog/fest/</id>", "<link rel=\"alternate\" type=\"text/html\" href=\"https://schule.example/blog/fest/\"/>")
                .contains("    <updated>2026-12-09T00:00:00+01:00</updated>\n");
        // a post without a description: no empty summary
        assertThat(xml.split("<entry>")[2]).doesNotContain("<summary>");
    }

    @Test
    void theDayStartsInTheZoneOfTheWebsiteAlsoInSummer() {
        assertThat(AtomFeed.time(LocalDate.of(2027, 7, 1), BERLIN)).isEqualTo("2027-07-01T00:00:00+02:00");
        assertThat(AtomFeed.time(LocalDate.of(2027, 1, 1), ZoneId.of("UTC"))).isEqualTo("2027-01-01T00:00:00Z");
    }

    @Test
    void controlCharactersXmlDoesNotAllowAreLeftOut() {
        // 0x1F is the last one left out, a space (0x20) the first kept; tab, line feed and carriage return stay
        assertThat(AtomFeed.text("a\u0000b\u001Fc d\te\nf\rg")).isEqualTo("abc d\te\nf\rg");
    }

    private static List<SiteModel.PostLink> posts(final int count) {
        final List<SiteModel.PostLink> posts = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            posts.add(new SiteModel.PostLink("p" + number, "Beitrag " + number, null, "/blog/b" + number + "/", NEWEST.minusDays(number)));
        }
        return posts;
    }

    private static int entries(final String xml) {
        return xml.split("<entry>").length - 1;
    }
}
