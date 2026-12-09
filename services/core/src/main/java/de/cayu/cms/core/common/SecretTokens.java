package de.cayu.cms.core.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Secrets for links in mails (invitation, registration for a date): random, URL-safe, and kept only as their SHA-256 hash — whoever reads the database
 * cannot click the links.
 */
public final class SecretTokens {

    /** 256 bits of chance: never guessed. */
    private static final int BYTES = 32;
    /** Shorter or longer than any token made here (43 characters) — not looked up at all. */
    private static final int MIN_LENGTH = 20;
    private static final int MAX_LENGTH = 100;
    private static final SecureRandom RANDOM = new SecureRandom();

    private SecretTokens() {
    }

    /** A new secret for a link. */
    public static String newToken() {
        final byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Could be a token made here — anything else is not looked up. */
    public static boolean plausible(final String token) {
        return token != null && token.length() >= MIN_LENGTH && token.length() <= MAX_LENGTH;
    }

    /** The SHA-256 of the token as 64 hex digits — what the database keeps. */
    public static String hash(final String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
