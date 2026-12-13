package de.cayu.cms.core.auth.control;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.common.SecretTokens;

/**
 * One-time invitations — valid {@code cayu.invite.validity-days} days (7; a demo for reviewers may want 30). The raw token is only returned once; the
 * database keeps its SHA-256 hash.
 */
@ApplicationScoped
public class InviteService {

    @ConfigProperty(name = "cayu.invite.validity-days", defaultValue = "7")
    int validityDays;

    @Inject
    InviteRepository inviteRepository;

    /** How many days an invitation holds — the admin says it next to the link. */
    public int validityDays() {
        return this.validityDays;
    }

    /**
     * Creates an invitation and returns the raw token (for the link). Earlier open invitations of the person are void: a link sent before and
     * never used — maybe still in a mail or chat — no longer opens the account. Call inside a transaction.
     */
    public Uni<String> create(final AppUser user) {
        final String token = SecretTokens.newToken();
        final Invite invite = Invite.of(hash(token), user, this.untilFromNow());
        return this.voidOpen(user.getId())
                .call(() -> this.inviteRepository.persist(invite))
                .replaceWith(token);
    }

    /** Until when the person's open invitations are valid, by person — the latest if there are several (there is one: a new one voids the others). */
    public Uni<Map<UUID, Instant>> openUntil() {
        final Uni<List<Invite>> open = this.inviteRepository.listOpen(Instant.now());
        return open.map(found -> found.stream().collect(Collectors.toMap(invite -> invite.getUser().getId(), Invite::getExpiresAt, BinaryOperator.maxBy(Comparator.naturalOrder()))));
    }

    /** Until when a new invitation is valid. */
    public Instant untilFromNow() {
        return Instant.now().plus(Duration.ofDays(this.validityDays));
    }

    /** The person's invitations not used yet are void — after a new one, "sign out everywhere". Call inside a transaction. */
    public Uni<Void> voidOpen(final UUID userId) {
        final Uni<Long> deleted = this.inviteRepository.deleteOpenOfUser(userId);
        return deleted
                .invoke(count -> {
                    if (count > 0) {
                        Log.infof("user %s: %d open invitation(s) void", userId, count);
                    }
                })
                .replaceWithVoid();
    }

    /** The usable invitation for a token (not used, not expired), or null — in the caller's session or its own. */
    @WithSession
    public Uni<Invite> findUsable(final String token) {
        if (!SecretTokens.plausible(token)) {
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
        return SecretTokens.hash(token);
    }
}
