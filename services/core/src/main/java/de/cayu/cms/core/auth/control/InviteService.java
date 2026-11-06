package de.cayu.cms.core.auth.control;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;

/**
 * One-time invitations (7 days). The raw token is only returned once; the database keeps its SHA-256 hash.
 */
@ApplicationScoped
public class InviteService {

    static final Duration VALIDITY = Duration.ofDays(7);
    private final SecureRandom random = new SecureRandom();

    @Inject
    InviteRepository inviteRepository;

    /** Creates an invitation and returns the raw token (for the link). Call inside a transaction. */
    public Uni<String> create(final AppUser user) {
        final byte[] bytes = new byte[32];
        this.random.nextBytes(bytes);
        final String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return this.inviteRepository.persist(Invite.of(hash(token), user, Instant.now().plus(VALIDITY))).replaceWith(token);
    }

    /** The usable invitation for a token (not used, not expired), or null — in the caller's session or its own. */
    @WithSession
    public Uni<Invite> findUsable(final String token) {
        if (token == null || token.length() < 20 || token.length() > 100) {
            return Uni.createFrom().nullItem();
        }
        final Uni<Invite> found = this.inviteRepository.findWithUser(hash(token));
        return found.map(InviteService::usable);
    }

    /** Used or expired: as if there were none. */
    private static Invite usable(final Invite invite) {
        if (invite != null && invite.isUsable()) {
            return invite;
        }
        return null;
    }

    static String hash(final String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
