package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.Languages;

import java.util.regex.Pattern;

/**
 * The beginning of a page's text as a short description — for search engines, the search and the list of posts, so
 * nobody has to fill in a separate field: the first running text of the page (a text field of a component), without
 * markup, cut at a word after about 160 characters.
 */
public final class TextSummary {

    private static final int LENGTH = 160;
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private TextSummary() {
    }

    /** The summary of the blocks in a view (the easy view falls back to its language), or null without text. */
    public static String of(final JsonNode blocks, final String view) {
        if (blocks == null) {
            return null;
        }
        for (final JsonNode block : blocks) {
            final String text = textIn(block.path("data").path("text"), view);
            if (text != null) {
                return cut(text);
            }
        }
        return null;
    }

    private static String textIn(final JsonNode field, final String view) {
        JsonNode value = field.path(view);
        if (value.isMissingNode() && Languages.isEasy(view)) {
            value = field.path(Languages.base(view));
        }
        if (!value.isTextual()) {
            return null;
        }
        final String withoutTags = TAG.matcher(value.asText()).replaceAll(" ");
        final String plain = SPACE.matcher(unescape(withoutTags)).replaceAll(" ").strip();
        return plain.isEmpty() ? null : plain;
    }

    private static String cut(final String text) {
        if (text.length() <= LENGTH) {
            return text;
        }
        final int space = text.lastIndexOf(' ', LENGTH);
        final String start = text.substring(0, space > LENGTH / 2 ? space : LENGTH).strip();
        return start + " …";
    }

    private static String unescape(final String text) {
        return text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&");
    }
}
