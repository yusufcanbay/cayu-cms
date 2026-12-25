package de.cayu.cms.core.mail.control;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.quarkus.runtime.LaunchMode;

import de.cayu.cms.core.common.ApiErrors;

/**
 * Seals secrets kept in the database (the password of the mail server) with AES-GCM, so a backup or a look into the
 * database does not show them. The key comes from CAYU_SESSION_KEY (install.sh and docker.sh write a random one) — a
 * new key makes sealed secrets unreadable: they are then typed in again. Without a key (dev, tests) a fixed one is used;
 * in production nothing is sealed without a key.
 */
@ApplicationScoped
public class SecretBox {

    /** Longest password or key of a service typed in the admin (mail server, OIDC provider, AI service) — long API keys fit. */
    public static final int MAX_SECRET = 500;

    /** AES in GCM mode: encrypted and protected against changes. */
    private static final String CIPHER = "AES/GCM/NoPadding";

    private static final String PREFIX = "v1:";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    @ConfigProperty(name = "quarkus.http.auth.session.encryption-key")
    Optional<String> sessionKey;

    /** Whether a stored text is sealed here — else it is still plain (written before it was sealed). */
    public static boolean isSealed(final String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    /** Refused (mail.noKey) when there is no key to seal with (CAYU_SESSION_KEY). */
    public String seal(final String secret) {
        final SecretKeySpec key = this.key();
        if (key == null) {
            throw ApiErrors.badRequest("mail.noKey");
        }
        try {
            final byte[] nonce = new byte[NONCE_LENGTH];
            RANDOM.nextBytes(nonce);
            final Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            final byte[] sealed = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            final byte[] joined = ByteBuffer.allocate(nonce.length + sealed.length).put(nonce).put(sealed).array();
            return PREFIX + Base64.getEncoder().encodeToString(joined);
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException("sealing failed", exception);
        }
    }

    /**
     * A secret as typed in the admin, which never shows the stored one: null keeps the stored one ({@code stored}, sealed as it is kept), empty removes
     * it, anything else is sealed anew. Taken as it is — whoever must not keep spaces at its ends strips before.
     */
    public String resealed(final String given, final String stored) {
        if (given == null) {
            return stored;
        }
        if (given.isEmpty()) {
            return null;
        }
        return this.seal(given);
    }

    /** The secret — or null if it cannot be opened (another key, damaged). */
    public String open(final String sealed) {
        final SecretKeySpec key = this.key();
        if (key == null || sealed == null || !sealed.startsWith(PREFIX)) {
            return null;
        }
        try {
            final byte[] joined = Base64.getDecoder().decode(sealed.substring(PREFIX.length()));
            final Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, joined, 0, NONCE_LENGTH));
            final byte[] secret = cipher.doFinal(joined, NONCE_LENGTH, joined.length - NONCE_LENGTH);
            return new String(secret, StandardCharsets.UTF_8);
        } catch (final GeneralSecurityException | IllegalArgumentException _) {
            Log.warnf("a sealed secret could not be opened (was CAYU_SESSION_KEY changed?)");
            return null;
        }
    }

    private SecretKeySpec key() {
        final String configured = this.sessionKey.filter(value -> !value.isBlank()).orElse(null);
        final String base = configured != null ? configured
                : LaunchMode.current() == LaunchMode.NORMAL ? null : "cayu-dev-only-not-secret";
        if (base == null) {
            return null;
        }
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256").digest(("cayu-secret-box:" + base).getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(digest, "AES");
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
