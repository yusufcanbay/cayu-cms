package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The posts of a view as an Atom feed (RFC 4287, ticket #10): a feed app picks up the newest posts of the website. Pure — made with the website
 * from what it shows anyway, the same file as long as no post changes (no time of making in it).
 */
final class AtomFeed {

    /** How many posts the feed holds: the newest; a feed app keeps what it fetched before anyway. */
    static final int MAX_ENTRIES = 20;
    /** Date and time with seconds and offset, as RFC 3339 (section 5.6) asks for in Atom: 2026-12-01T00:00:00+01:00. */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    /** Below it only tab, line feed and carriage return are allowed in XML 1.0 (section 2.2). */
    private static final int FIRST_PRINTABLE = 0x20;
    /** Elements of the feed and of each entry, and how far each is indented. */
    private static final String TITLE = "title";
    private static final String ID = "id";
    private static final String UPDATED = "updated";
    private static final String FEED_INDENT = "  ";
    private static final String ENTRY_INDENT = "    ";

    /**
     * What the feed of a view says about itself: its title, language, address of the feed and of the page with all posts, the site's address and
     * the zone the days of the posts are in.
     */
    record Feed(String title, String language, String selfUrl, String pageUrl, String baseUrl, ZoneId zone) {
    }

    private AtomFeed() {
    }

    /**
     * The feed of {@code listed} (newest first, as the website lists them); null without a post — no empty feed. A post without a day (only from a
     * file made by hand) stays out: an entry needs its time (RFC 4287 section 4.1.2).
     */
    static String of(final List<SiteModel.PostLink> listed, final Feed feed, final String author) {
        final List<SiteModel.PostLink> posts = listed.stream().filter(post -> post.date() != null).toList();
        if (posts.isEmpty()) {
            return null;
        }
        final StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        xml.append("<feed xmlns=\"http://www.w3.org/2005/Atom\" xml:lang=\"").append(text(feed.language())).append("\">\n");
        element(xml, FEED_INDENT, TITLE, feed.title());
        element(xml, FEED_INDENT, ID, feed.selfUrl());
        xml.append("  <link rel=\"self\" type=\"application/atom+xml\" href=\"").append(text(feed.selfUrl())).append("\"/>\n");
        xml.append("  <link rel=\"alternate\" type=\"text/html\" href=\"").append(text(feed.pageUrl())).append("\"/>\n");
        // the feed changed when its newest post did — the list is newest first
        element(xml, FEED_INDENT, UPDATED, time(posts.getFirst().date(), feed.zone()));
        xml.append("  <author><name>").append(text(author)).append("</name></author>\n");
        for (final SiteModel.PostLink post : posts.subList(0, Math.min(posts.size(), MAX_ENTRIES))) {
            final String url = feed.baseUrl() + post.href();
            xml.append("  <entry>\n");
            element(xml, ENTRY_INDENT, TITLE, post.title());
            // the address of the post stays the same as long as the post does: its id (RFC 4287 section 4.2.6)
            element(xml, ENTRY_INDENT, ID, url);
            xml.append("    <link rel=\"alternate\" type=\"text/html\" href=\"").append(text(url)).append("\"/>\n");
            element(xml, ENTRY_INDENT, UPDATED, time(post.date(), feed.zone()));
            if (post.description() != null && !post.description().isBlank()) {
                element(xml, ENTRY_INDENT, "summary", post.description());
            }
            xml.append("  </entry>\n");
        }
        xml.append("</feed>\n");
        return xml.toString();
    }

    /** One element on its own line: {@code <title>Fest &amp; Feier</title>}. */
    private static void element(final StringBuilder xml, final String indent, final String name, final String value) {
        xml.append(indent).append('<').append(name).append('>').append(text(value)).append("</").append(name).append(">\n");
    }

    /** The start of the post's day in the zone of the website. */
    static String time(final LocalDate day, final ZoneId zone) {
        return TIME.format(day.atStartOfDay(zone));
    }

    /** Text for XML: escaped, without the control characters XML 1.0 does not allow. */
    static String text(final String value) {
        final StringBuilder kept = new StringBuilder();
        value.codePoints()
                .filter(character -> character >= FIRST_PRINTABLE || character == '\t' || character == '\n' || character == '\r')
                .forEach(kept::appendCodePoint);
        return SiteViews.attr(kept.toString());
    }
}
