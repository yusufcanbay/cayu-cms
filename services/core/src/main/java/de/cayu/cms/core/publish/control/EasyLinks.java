package de.cayu.cms.core.publish.control;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Leichte Sprache: a link that leaves it is told — "So geht die Krank-Meldung (in Alltags-Sprache)". A page in easy
 * language links a page of the website that has no easy version: the reader knows before that the next page is harder
 * to read. Only links within the website (beginning with "/") outside the easy-language part; phone, mail, other
 * websites and files stay as they are. Not in the editor: the note would be saved into the text.
 */
final class EasyLinks {

    /**
     * A link to an address of this website: group 1 the opening tag ({@code <a … href="/…" …>}), group 2 the address
     * (starts with "/"), group 3 the linked text (shortest, over line breaks), group 4 {@code </a>}.
     * {@code <a href="/kontakt/">Kontakt</a>} ✓, {@code <a href="https://x.de">x</a>} ✗.
     */
    private static final Pattern LINK = Pattern.compile("(<a\\b[^>]*\\bhref=\"(/[^\"]*)\"[^>]*>)(.*?)(</a>)", Pattern.DOTALL);
    private static final String MEDIA = "/media/";

    private EasyLinks() {
    }

    /** The block's HTML with every link out of the easy-language part ({@code easyHome}, e.g. "/leichte-sprache/") marked. */
    static String marked(final String html, final String easyHome, final String note) {
        if (!html.contains("<a")) {
            return html;
        }
        final Matcher link = LINK.matcher(html);
        final StringBuilder result = new StringBuilder();
        while (link.find()) {
            final String href = link.group(2);
            final boolean leaves = !href.startsWith("//") && !href.startsWith(easyHome) && !href.startsWith(MEDIA);
            final String replaced = leaves
                    ? link.group(1) + link.group(3) + " <span class=\"" + CoreClasses.LINK_NOTE + "\">" + note + "</span>" + link.group(4)
                    : link.group(0);
            link.appendReplacement(result, Matcher.quoteReplacement(replaced));
        }
        link.appendTail(result);
        return result.toString();
    }
}
