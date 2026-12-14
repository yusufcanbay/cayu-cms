package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * The rules of the check. {@code key} is the name the admin knows a rule by (its explanation
 * {@code accessibility.rules.<key>} in the admin texts) and the folder of its text in the accessibility statement
 * ({@code auto/<key>/}). {@code inStatement}: a requirement of the BITV (EN 301 549) — the statement names it as a
 * barrier when the check finds it; the other rules (capitals, Leichte Sprache, buttons, text on photos) are advice
 * for writing, no barriers.
 */
public enum AccessibilityRule {

    /** An image description that is a file name, a camera name or just "Bild". */
    ALT_MEANINGLESS("altMeaningless", true),
    /** A link text that does not say where it leads ("hier", "mehr"). */
    LINK_VAGUE("linkVague", true),
    /** A link text that is only a web address. */
    LINK_ADDRESS("linkAddress", true),
    /** The same link text for different targets. */
    LINK_SAME_TEXT("linkSameText", true),
    /** A link to a PDF. */
    LINK_PDF("linkPdf", true),
    /** A bold paragraph meant as a heading. */
    BOLD_PARAGRAPH("boldParagraph", true),
    /** A heading that skips a level (h2 → h4). */
    HEADING_JUMP("headingJump", true),
    /** A video without captions. */
    VIDEO_WITHOUT_CAPTIONS("videoWithoutCaptions", true),
    /** Several words in capitals in a row. */
    CAPITALS("capitals", false),
    /** Leichte Sprache: a sentence with too many words. */
    EASY_SENTENCE_LONG("easySentenceLong", false),
    /** Leichte Sprache: a long word without a hyphen or middle dot. */
    EASY_WORD_LONG("easyWordLong", false),
    /** A button with a text but nowhere to go. */
    BUTTON_WITHOUT_TARGET("buttonWithoutTarget", false),
    /** Much text on a photo. */
    HERO_TEXT_LONG("heroTextLong", false);

    private final String key;
    private final boolean inStatement;

    @JsonCreator
    AccessibilityRule(final String key, final boolean inStatement) {
        this.key = key;
        this.inStatement = inStatement;
    }

    /** How the rule is written in the JSON for the admin: "linkVague". */
    @JsonValue
    public String key() {
        return this.key;
    }

    public boolean inStatement() {
        return this.inStatement;
    }
}
