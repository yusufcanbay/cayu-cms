package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;

import org.jsoup.Jsoup;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.control.BlockJson;


/**
 * The beginning of a page's text as a short description — for search engines, the search and the list of posts, so
 * nobody has to fill in a separate field: the first running text of the page (a text field of a component), without
 * markup, cut at a word after about 160 characters.
 */
public final class TextSummary {

    private static final int LENGTH = 160;

    private TextSummary() {
    }

    /** The summary of the blocks in a view (the easy view falls back to its language), or null without text. */
    public static String of(final JsonNode blocks, final String view) {
        if (blocks == null) {
            return null;
        }
        for (final JsonNode block : blocks) {
            final String text = textIn(block.path(BlockJson.DATA).path(Components.FIELD_TEXT), view);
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
        // the text as a browser shows it: without tags, entities read, spaces between paragraphs, no double spaces
        final String plain = Jsoup.parseBodyFragment(value.asText()).text().replace('\u00a0', ' ').strip();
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
}
