package de.cayu.cms.core.auth.control;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Codes of an authenticator app (TOTP, RFC 6238): HMAC-SHA1, 6 digits, a new code every 30 seconds — what every app (Google Authenticator,
 * Microsoft Authenticator, FreeOTP, 1Password …) understands. The code of the step before and after counts too (clocks a little off).
 */
public final class Totp {

    static final int STEP_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final int MODULO = 1_000_000;
    private static final int SECRET_BYTES = 20;
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int BITS_PER_CHAR = 5;
    /** Characters of a secret handed out ({@value #SECRET_BYTES} bytes in Base32) — a shorter one would be easier to guess. */
    public static final int SECRET_CHARS = SECRET_BYTES * Byte.SIZE / BITS_PER_CHAR;
    private static final String HMAC = "HmacSHA1";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Totp() {
    }

    /** A new shared secret, Base32 as the apps expect it (32 characters). */
    public static String newSecret() {
        final byte[] bytes = new byte[SECRET_BYTES];
        RANDOM.nextBytes(bytes);
        return base32(bytes);
    }

    /** The link the QR code carries: the app takes name and secret from it. */
    public static String uri(final String issuer, final String account, final String secret) {
        final String label = encode(issuer + ":" + account);
        return "otpauth://totp/" + label + "?secret=" + secret + "&issuer=" + encode(issuer) + "&digits=" + DIGITS + "&period=" + STEP_SECONDS;
    }

    /** The time step of this moment. */
    public static long step(final Instant now) {
        return Math.floorDiv(now.getEpochSecond(), STEP_SECONDS);
    }

    /**
     * The step the code belongs to (the one before, now or after), or -1 if it is none of them. Only steps after {@code lastUsed} count: a code
     * someone saw over the shoulder is worthless once used. Spaces do not count: many apps show and copy "123 456".
     */
    public static long matchingStep(final String secret, final String code, final Instant now, final long lastUsed) {
        final String digits = code == null ? "" : code.replace(" ", "");
        if (digits.length() != DIGITS || !digits.chars().allMatch(Character::isDigit)) {
            return -1;
        }
        final int wanted = Integer.parseInt(digits);
        final long current = step(now);
        final byte[] key = decode(secret);
        for (long candidate = current - 1; candidate <= current + 1; candidate++) {
            if (candidate > lastUsed && code(key, candidate) == wanted) {
                return candidate;
            }
        }
        return -1;
    }

    /** The code of a step, as a number (shown with leading zeros). */
    static int code(final byte[] key, final long step) {
        try {
            final Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            final byte[] counter = ByteBuffer.allocate(Long.BYTES).putLong(step).array();
            final byte[] hash = mac.doFinal(counter);
            // dynamic truncation (RFC 4226, 5.3): 4 bytes from the offset in the last nibble, without the sign bit
            final int offset = hash[hash.length - 1] & 0x0f;
            final int binary = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7fffffff;
            return binary % MODULO;
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static String base32(final byte[] bytes) {
        final StringBuilder text = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (final byte value : bytes) {
            buffer = (buffer << Byte.SIZE) | (value & 0xff);
            bits += Byte.SIZE;
            while (bits >= BITS_PER_CHAR) {
                bits -= BITS_PER_CHAR;
                text.append(BASE32.charAt((buffer >> bits) & 0x1f));
            }
        }
        if (bits > 0) {
            text.append(BASE32.charAt((buffer << (BITS_PER_CHAR - bits)) & 0x1f));
        }
        return text.toString();
    }

    static byte[] decode(final String secret) {
        final ByteBuffer bytes = ByteBuffer.allocate(secret.length() * BITS_PER_CHAR / Byte.SIZE);
        int buffer = 0;
        int bits = 0;
        for (final char character : secret.toCharArray()) {
            final int value = BASE32.indexOf(character);
            if (value < 0) {
                throw new IllegalArgumentException("not Base32");
            }
            buffer = (buffer << BITS_PER_CHAR) | value;
            bits += BITS_PER_CHAR;
            if (bits >= Byte.SIZE) {
                bits -= Byte.SIZE;
                bytes.put((byte) (buffer >> bits));
            }
        }
        return bytes.array();
    }

    private static String encode(final String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
