package de.cayu.cms.core.ai.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The instruction for the AI (resources/ai/prompt.txt, the easy-language part in prompt-easy.txt) and the reading of
 * its answer — tolerant of a model that wraps the JSON in a code fence or adds a sentence, strict about what is kept:
 * at most {@link #MAX_HINTS} hints, short texts, only blocks of the page.
 */
public final class AiPrompt {

    /** The list of hints in the answer of the AI. */
    private static final String HINTS = "hints";

    static final int MAX_HINTS = 15;
    private static final int TEXT_LENGTH = 120;
    private static final int ADVICE_LENGTH = 600;
    private static final String PROMPT = read("ai/prompt.txt");
    private static final String EASY = read("ai/prompt-easy.txt");

    /** The answer could not be read as hints. */
    public static final class Unreadable extends RuntimeException {
        Unreadable(final String message) {
            super(message);
        }
    }

    private AiPrompt() {
    }

    /** The instruction; {@code easy}: the page is in easy-to-read language; {@code language}: of the answer, e.g. "German". */
    public static String system(final boolean easy, final String language) {
        return PROMPT.replace("{easy}", easy ? EASY : "")
                .replace("{max}", String.valueOf(MAX_HINTS))
                .replace("{language}", language);
    }

    /** The hints in the answer; a block the page does not have becomes the page as a whole. */
    public static List<AiHint> hints(final String answer, final List<String> blockIds, final ObjectMapper objectMapper) {
        final int start = answer == null ? -1 : answer.indexOf('{');
        final int end = answer == null ? -1 : answer.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new Unreadable("no JSON in the answer");
        }
        final JsonNode found;
        try {
            found = objectMapper.readTree(answer.substring(start, end + 1));
        } catch (final JacksonException _) {
            // without its message: that quotes the answer, and with it the page
            throw new Unreadable("answer is no valid JSON");
        }
        if (!found.path(HINTS).isArray()) {
            throw new Unreadable("answer without hints");
        }
        // the same words twice (models do that now and then): one hint saying both
        final Map<String, AiHint> hints = new LinkedHashMap<>();
        for (final JsonNode hint : found.path(HINTS)) {
            final String problem = hint.path("problem").asString("").strip();
            if (problem.isEmpty()) {
                continue;
            }
            final String block = hint.path("block").asString(null);
            // a block the AI made up: the hint stays, without its place
            final String known;
            if (block != null && blockIds.contains(block)) {
                known = block;
            } else {
                known = null;
            }
            final String text = hint.path("text").asString("").strip();
            final String suggestion = hint.path("suggestion").asString("").strip();
            final String key = known + "\n" + text;
            final AiHint before = hints.get(key);
            if (before != null) {
                hints.put(key, new AiHint(known, before.text(), joined(before.problem(), problem),
                        joined(before.suggestion(), suggestion)));
            } else if (hints.size() < MAX_HINTS) {
                hints.put(key, new AiHint(known, text, problem, suggestion));
            }
        }
        return hints.values().stream()
                .map(hint -> new AiHint(hint.blockId(), cut(hint.text(), TEXT_LENGTH), cut(hint.problem(), ADVICE_LENGTH),
                        cut(hint.suggestion(), ADVICE_LENGTH)))
                .toList();
    }

    private static String joined(final String first, final String second) {
        if (first.isEmpty()) {
            return second;
        }
        if (second.isEmpty()) {
            return first;
        }
        return first + " " + second;
    }

    private static String cut(final String text, final int length) {
        final String stripped = text.strip();
        return stripped.length() > length ? stripped.substring(0, length - 1).strip() + "…" : stripped;
    }

    private static String read(final String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
