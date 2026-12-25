package de.cayu.cms.core.common;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Rules for typed text, written once and explained here — used by the checks of the DTOs ({@code @Pattern(regexp =
 * TextRules.ONE_LINE)}) and by the services. Each rule says what it lets through, with an example that passes (✓) and
 * one that does not (✗).
 */
public final class TextRules {

    /**
     * One line: no line break anywhere. "Praxis Dr. Muster" ✓, "Praxis⏎Bcc: x" ✗ — a line break in a name could start
     * a header of its own in a mail.
     */
    public static final String ONE_LINE = "^[^\\r\\n]*$";

    /**
     * One line without {@code [ ] < >}: "Grundschule am Park" ✓, "[[Name]]" ✗ (looks like a placeholder of a template),
     * "&lt;b&gt;Park" ✗ (looks like HTML).
     */
    public static final String PLAIN_ONE_LINE = "^[^\\r\\n\\[\\]<>]*$";

    /** Like {@link #PLAIN_ONE_LINE}, but line breaks are fine (a description of several lines). */
    public static final String PLAIN_TEXT = "^[^\\[\\]<>]*$";

    /** No space anywhere: "praxis@example.de" ✓, "praxis@example.de Bcc" ✗. */
    public static final String NO_SPACE = "^\\S+$";

    /** Like {@link #NO_SPACE}, or nothing at all. */
    public static final String NO_SPACE_OR_EMPTY = "^\\S*$";

    /** Longest e-mail address: the limit of a path in SMTP (RFC 5321, 4.5.3.1.3) less the angle brackets. */
    public static final int EMAIL_LENGTH = 254;

    /** Longest phone number as people type it, with spaces, "+", "/" and "-". */
    public static final int PHONE_LENGTH = 30;

    /** Longest web address typed in the admin (link, webhook, AI service) — far more than real ones need, well below what browsers take. */
    public static final int URL_LENGTH = 1000;

    /**
     * A mail address, checked simply on purpose (the mail server does the real check): up to 64 characters without
     * "@" or space, "@", a domain with at least one dot and two characters after the last one.
     * "praxis@example.de" ✓, "praxis@localhost" ✗, "pra xis@example.de" ✗, "a@b@c.de" ✗.
     */
    public static final String EMAIL = "^[^@\\s]{1,64}@[^@\\s]{1,189}\\.[^@\\s]{2,}$";

    /** Like {@link #EMAIL}, or nothing at all (the field may stay empty): "praxis@example.de" ✓, "" ✓, "praxis@localhost" ✗. */
    public static final String EMAIL_OR_EMPTY = "^([^@\\s]{1,64}@[^@\\s]{1,189}\\.[^@\\s]{2,})?$";

    /**
     * A phone number as people write it anywhere: an optional "+" at the start, then 3 to 30 digits, spaces, brackets,
     * "/", "." or "-". "+49 (0)30 / 123-45" ✓, "030 1234567" ✓, "555.123.4567" ✓ (USA), "030 abc" ✗, "12" ✗.
     */
    public static final String PHONE = "^\\+?[0-9 ()/.-]{3,30}$";

    /** Like {@link #PHONE}, or nothing at all (the field may stay empty). */
    public static final String PHONE_OR_EMPTY = "^(\\+?[0-9 ()/.-]{3,30})?$";

    /** A colour as {@code #rrggbb}: "#1a73e8" ✓, "#1A73E8" ✓, "#fff" ✗, "blue" ✗. */
    public static final String HEX_COLOR = "^#[0-9a-fA-F]{6}$";

    /** {@link #EMAIL} for the services. */
    public static final Pattern EMAIL_PATTERN = Pattern.compile(EMAIL);

    /** {@link #PHONE} for the services. */
    public static final Pattern PHONE_PATTERN = Pattern.compile(PHONE);

    /**
     * Control characters that have no place in a typed text: everything below the space (code 0 to 31) except tab (9)
     * and line feed (10), and DEL (127). "Zeile⏎Zeile" ✓, a NUL byte ✗, a carriage return ✗ (13, for mail headers).
     */
    public static final Pattern CONTROL_CHARACTERS = Pattern.compile("[\\x00-\\x08\\x0B-\\x1F\\x7F]");

    /** Everything that is not a small letter or a digit, in a row: "Mein Foto (1)" → "mein-foto-1" (see slug). */
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^a-z0-9]+");

    /** The marks over letters after splitting them off ("é" = "e" + "´"): removed, "é" becomes "e". */
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}");

    private static final int UUID_LENGTH = 36;
    private static final int LAST_HEADING = 6;

    private TextRules() {
    }

    /** A date of the calendar as {@code yyyy-mm-dd}: "2026-11-14" ✓, "2026-02-30" ✗, "14.11.2026" ✗. */
    public static boolean isDate(final String text) {
        try {
            LocalDate.parse(text);
            return true;
        } catch (final DateTimeParseException _) {
            // not a date of the calendar: that is the answer
            return false;
        }
    }

    /**
     * An id in its usual written form: 36 characters, small letters. "0190f5c4-1234-7000-8000-000000000001" ✓,
     * "0190F5C4-…" ✗ (capitals), "1-2-3-4-5" ✗ (Java's UUID would take that, so it is compared with its own text).
     */
    public static boolean isUuid(final String text) {
        if (text == null || text.length() != UUID_LENGTH) {
            return false;
        }
        try {
            return UUID.fromString(text).toString().equals(text);
        } catch (final IllegalArgumentException _) {
            // not of the form of an id: that is the answer
            return false;
        }
    }

    /**
     * The id written in the text, null if the text is none ({@link #isUuid}): for ids from the database, a setting or a request, where a broken one means "none"
     * and the caller goes on as if nothing were there.
     */
    public static UUID uuidOrNull(final String text) {
        return isUuid(text) ? UUID.fromString(text) : null;
    }

    /** A heading tag: "h1" to "h6" ✓, "h7" ✗, "hr" ✗, "header" ✗. */
    public static boolean isHeadingTag(final String tag) {
        return tag != null && tag.length() == 2 && tag.charAt(0) == 'h'
                && tag.charAt(1) >= '1' && tag.charAt(1) <= (char) ('0' + LAST_HEADING);
    }

    /**
     * A part of a web address or file name from any text: small letters, digits and "-", at most {@code max}
     * characters, no "-" at the start or the end. "Schöne Grüße!" → "schoene-gruesse", "Café Élysée" → "cafe-elysee",
     * "!!!" → "" (the caller decides what to use then).
     */
    public static String slug(final String text, final int max) {
        final String german = text.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        final String split = Normalizer.normalize(german, Normalizer.Form.NFD);
        final String withoutAccents = ACCENTS.matcher(split).replaceAll("");
        final String dashed = NOT_LETTER_OR_DIGIT.matcher(withoutAccents).replaceAll("-");
        final String trimmed = stripDashes(dashed);
        return stripDashes(trimmed.substring(0, Math.min(trimmed.length(), max)));
    }

    /** Without "-" at the start and the end: "-a-b-" → "a-b". */
    private static String stripDashes(final String text) {
        int start = 0;
        int end = text.length();
        while (start < end && text.charAt(start) == '-') {
            start++;
        }
        while (end > start && text.charAt(end - 1) == '-') {
            end--;
        }
        return text.substring(start, end);
    }

    /** The text without spaces at its ends — null if there is none or only spaces: " Anna " → "Anna", "  " → null. */
    public static String strippedOrNull(final String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.strip();
    }

    /** Without this character at the end, however often: "https://x.de//" with '/' → "https://x.de". */
    public static String stripTrailing(final String text, final char character) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == character) {
            end--;
        }
        return text.substring(0, end);
    }
}
