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
     * A link to an address of this website, in four parts (see marked). {@code <a href="/kontakt/">Kontakt</a>} ✓,
     * {@code <a href="https://x.de">x</a>} ✗.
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
        // the four parts of a LINK
        // the opening tag with all its attributes: <a class="x" href="/kontakt/">
        final int openingTag = 1;
        // the address inside it, always beginning with "/": /kontakt/
        final int address = 2;
        // the linked text — the shortest up to </a>, also over line breaks: Kontakt
        final int text = 3;
        // </a>
        final int closingTag = 4;
        // all of it
        final int wholeLink = 0;
        final Matcher link = LINK.matcher(html);
        final StringBuilder result = new StringBuilder();
        while (link.find()) {
            final String href = link.group(address);
            // "//…" is another website, the easy part and media stay where they are
            final boolean leaves = !href.startsWith("//") && !href.startsWith(easyHome) && !href.startsWith(MEDIA);
            final String replaced;
            if (leaves) {
                // the note inside the link, after its text: read together with it, clicked together with it
                final String noted = link.group(text) + " <span class=\"" + CoreClasses.LINK_NOTE + "\">" + note + "</span>";
                replaced = link.group(openingTag) + noted + link.group(closingTag);
            } else {
                replaced = link.group(wholeLink);
            }
            link.appendReplacement(result, Matcher.quoteReplacement(replaced));
        }
        link.appendTail(result);
        return result.toString();
    }
}
