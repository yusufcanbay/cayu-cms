package de.cayu.cms.core.accessibility.control;

import java.util.Locale;
import java.util.regex.Pattern;

/** The two lists of words the check uses; {@code key} is their name in the files and in the setting. */
public enum WordKind {

    /** Link texts that do not say where they lead ("hier", "mehr") — also with "!", "…" or an arrow after them. */
    VAGUE_LINKS("vagueLinks"),
    /** Image descriptions that describe nothing ("Bild", "Foto"). */
    EMPTY_ALTS("emptyAlts");

    /** Spaces, punctuation and arrows at the end, however many: "Weiter →" → "Weiter", "Mehr …" → "Mehr", "Hier!" → "Hier". */
    private static final Pattern TRAILING = Pattern.compile("[\\s.:!?…»›→>]+$");

    private final String key;

    WordKind(final String key) {
        this.key = key;
    }

    public String key() {
        return this.key;
    }

    /** How a word is compared: small letters, no space or punctuation at the end (links: "Hier!" → "hier"). */
    public String normalize(final String word) {
        final String lower = word.strip().toLowerCase(Locale.ROOT);
        return switch (this) {
            case VAGUE_LINKS -> TRAILING.matcher(lower).replaceAll("");
            case EMPTY_ALTS -> lower;
        };
    }
}
