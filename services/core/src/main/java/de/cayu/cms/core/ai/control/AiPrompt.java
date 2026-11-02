package de.cayu.cms.core.ai.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The instruction for the AI (resources/ai/prompt.txt, the easy-language part in prompt-easy.txt) and the reading of
 * its answer — tolerant of a model that wraps the JSON in a code fence or adds a sentence, strict about what is kept:
 * at most {@link #MAX_HINTS} hints, short texts, only blocks of the page.
 */
public final class AiPrompt {

    static final int MAX_HINTS = 10;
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
        } catch (final JsonProcessingException exception) {
            throw new Unreadable("answer is no valid JSON");
        }
        if (!found.path("hints").isArray()) {
            throw new Unreadable("answer without hints");
        }
        final List<AiHint> hints = new ArrayList<>();
        for (final JsonNode hint : found.path("hints")) {
            final String problem = cut(hint.path("problem").asText(""), ADVICE_LENGTH);
            if (hints.size() < MAX_HINTS && !problem.isEmpty()) {
                final String block = hint.path("block").asText(null);
                hints.add(new AiHint(block != null && blockIds.contains(block) ? block : null, cut(hint.path("text").asText(""), TEXT_LENGTH),
                        problem, cut(hint.path("suggestion").asText(""), ADVICE_LENGTH)));
            }
        }
        return hints;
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
