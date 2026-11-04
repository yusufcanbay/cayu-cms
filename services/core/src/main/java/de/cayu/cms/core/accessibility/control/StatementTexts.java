package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.nodes.Entities;

import de.cayu.cms.core.common.Resources;

/**
 * The texts of the accessibility statement (resource {@code accessibility-statement/de.json}) — German, as the laws
 * it follows. {@code {name}} is filled in, escaped unless the value is already HTML.
 */
final class StatementTexts {

    /** A value to fill in: "{", its name (group 1: letters, digits, "_"), "}". "{organisation}" ✓, "{ x }" ✗. */
    private static final Pattern VALUE = Pattern.compile("\\{(\\w+)}");

    private final JsonNode texts;

    StatementTexts(final ObjectMapper mapper) {
        this.texts = Resources.readJson(mapper, "accessibility-statement/de.json", new TypeReference<>() {
        });
    }

    /** The text at a path like {@code status/partial}. */
    String text(final String path) {
        final JsonNode text = this.texts.at("/" + path);
        if (!text.isTextual()) {
            throw new IllegalStateException("statement text missing: " + path);
        }
        return text.asText();
    }

    /** The text with its values; plain values are escaped, those in {@code html} go in as they are. */
    String text(final String path, final Map<String, String> plain, final Map<String, String> html) {
        return fill(this.text(path), plain, html);
    }

    /** Any text with its values (a text of the country's law too); plain values are escaped, those in {@code html} not. */
    static String fill(final String text, final Map<String, String> plain, final Map<String, String> html) {
        final Matcher value = VALUE.matcher(text);
        final StringBuilder result = new StringBuilder();
        while (value.find()) {
            final String name = value.group(1);
            final String filled = html.containsKey(name) ? html.get(name) : Entities.escape(plain.getOrDefault(name, ""));
            value.appendReplacement(result, Matcher.quoteReplacement(filled));
        }
        value.appendTail(result);
        return result.toString();
    }

    boolean has(final String path) {
        return this.texts.at("/" + path).isTextual();
    }
}
