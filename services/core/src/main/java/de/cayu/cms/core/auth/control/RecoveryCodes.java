package de.cayu.cms.core.auth.control;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One-time recovery codes like {@code k7mq-2xpa}: {@value #COUNT} per person, 8 characters from 32 (40 bits each — with the limit on attempts
 * nobody guesses one). No 0/o, 1/l/i: they are typed from paper.
 */
public final class RecoveryCodes {

    static final int COUNT = 10;
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final int HALF = 4;
    private static final char DASH = '-';
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {
    }

    public static List<String> create() {
        final List<String> codes = new ArrayList<>();
        for (int index = 0; index < COUNT; index++) {
            final StringBuilder code = new StringBuilder();
            for (int position = 0; position < HALF * 2; position++) {
                if (position == HALF) {
                    code.append(DASH);
                }
                code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            codes.add(code.toString());
        }
        return codes;
    }

    /** As typed (spaces, capitals, without the dash) → the stored form; null if it cannot be a recovery code. */
    public static String normalized(final String typed) {
        if (typed == null) {
            return null;
        }
        final StringBuilder plain = new StringBuilder();
        for (final char character : typed.toLowerCase(Locale.ROOT).toCharArray()) {
            if (ALPHABET.indexOf(character) >= 0) {
                plain.append(character);
            } else if (character != DASH && !Character.isWhitespace(character)) {
                return null;
            }
        }
        if (plain.length() != HALF * 2) {
            return null;
        }
        return plain.substring(0, HALF) + DASH + plain.substring(HALF);
    }

    /** What the database keeps. */
    public static String hash(final String normalized) {
        return InviteService.hash(normalized);
    }
}
