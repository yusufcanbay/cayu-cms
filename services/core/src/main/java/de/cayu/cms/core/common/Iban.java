package de.cayu.cms.core.common;

import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

/** An IBAN as people type it, checked after ISO 13616: country, check digits, account; spaces do not count. The admin checks the same way (shared/utils/iban.js). */
public final class Iban {

    /** Longest IBAN as typed: 34 letters and digits (ISO 13616) in groups of four, with the 8 spaces between them. */
    public static final int TYPED_LENGTH = 42;
    /**
     * Two letters of the country, two check digits, 11 to 30 letters or digits (ISO 13616: at most 34 in all). "DE02120300000000202051" ✓,
     * "DE02 1203" ✗ (space, too short), "0212030000000020" ✗ (no country).
     */
    private static final Pattern FORM = Pattern.compile("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}");
    /** Any space, also the one that does not break a line: "DE02 1203" ✓ (the space), "DE021203" ✗ (none). */
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00a0]+");
    /** The place after each four characters, but not at the end: "DE02|1203|00" ✓, "DE02" ✗ (nothing after it). */
    private static final Pattern GROUP_END = Pattern.compile("(?<=\\G.{4})(?!$)");
    /** Country and check digits move to the end before counting (ISO 7064 MOD 97-10). */
    private static final int HEAD = 4;
    private static final BigInteger MOD = BigInteger.valueOf(97);
    /** A right IBAN leaves this rest. */
    private static final BigInteger REST = BigInteger.ONE;
    /** Digits for letters: A = 10 … Z = 35 (Character.digit in base 36). */
    private static final int LETTER_RADIX = 36;

    private Iban() {
    }

    /** Without spaces, in capitals: "de02 1203…" → "DE021203…". */
    public static String normalized(final String typed) {
        return SPACES.matcher(typed).replaceAll("").toUpperCase(Locale.ROOT);
    }

    /** Form and check digits right, however it is typed. */
    public static boolean isValid(final String typed) {
        final String iban = normalized(typed);
        if (!FORM.matcher(iban).matches()) {
            return false;
        }
        final String moved = iban.substring(HEAD) + iban.substring(0, HEAD);
        final StringBuilder digits = new StringBuilder();
        for (final char sign : moved.toCharArray()) {
            digits.append(Character.digit(sign, LETTER_RADIX));
        }
        return new BigInteger(digits.toString()).mod(MOD).equals(REST);
    }

    /** For the eye, in groups of four as banks print it: "DE02 1203 0000 0000 2020 51". */
    public static String grouped(final String iban) {
        return GROUP_END.matcher(iban).replaceAll(" ");
    }
}
