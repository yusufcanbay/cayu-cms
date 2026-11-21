package de.cayu.cms.core.auth.control;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Passwords as PBKDF2-HMAC-SHA256 with a random salt (in Java itself, no extra library). Stored as {@code pbkdf2-sha256$<rounds>$<salt>$<hash>}, so
 * more rounds later still read the old ones. Slow on purpose (a few hundred milliseconds): call on a worker thread.
 */
public final class PasswordHashing {

    /** OWASP recommendation for PBKDF2-HMAC-SHA256 (2023). */
    static final int ROUNDS = 600_000;
    private static final String PREFIX = "pbkdf2-sha256";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String SEPARATOR = "$";
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final int PARTS = 4;
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Checked against when the login name is unknown: the answer takes as long as for a real one. */
    private static final String UNKNOWN = hash("unknown login name", ROUNDS);

    private PasswordHashing() {
    }

    public static String hash(final char[] password) {
        return hash(new String(password), ROUNDS);
    }

    static String hash(final String password, final int rounds) {
        final byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        final byte[] derived = derive(password.toCharArray(), salt, rounds);
        final Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return String.join(SEPARATOR, PREFIX, String.valueOf(rounds), encoder.encodeToString(salt), encoder.encodeToString(derived));
    }

    /** Whether the password matches; a stored text that is no hash of ours never matches. */
    public static boolean matches(final char[] password, final String stored) {
        // split at a literal "$": ✓ "pbkdf2-sha256$600000$c2FsdA$aGFzaA" → 4 parts, ✗ "plain" → 1 part (no hash of ours)
        final String[] parts = stored.split(Pattern.quote(SEPARATOR));
        if (parts.length != PARTS || !PREFIX.equals(parts[0])) {
            return false;
        }
        try {
            final int rounds = Integer.parseInt(parts[1]);
            final byte[] salt = Base64.getDecoder().decode(parts[2]);
            final byte[] expected = Base64.getDecoder().decode(parts[3]);
            final byte[] actual = derive(password, salt, rounds);
            return MessageDigest.isEqual(expected, actual);
        } catch (final IllegalArgumentException damaged) {
            // not a number or no Base64: a damaged entry never lets anybody in
            return false;
        }
    }

    /** Takes as long as {@link #matches} with a real login — for a login name that does not exist. */
    public static void spendTime(final char[] password) {
        matches(password, UNKNOWN);
    }

    private static byte[] derive(final char[] password, final byte[] salt, final int rounds) {
        final PBEKeySpec spec = new PBEKeySpec(password, salt, rounds, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        } finally {
            spec.clearPassword();
        }
    }

}
