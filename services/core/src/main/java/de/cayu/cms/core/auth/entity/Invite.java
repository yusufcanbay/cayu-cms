package de.cayu.cms.core.auth.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.MainEntity;

/**
 * One-time invitation to set up a passkey — one-time also when two requests redeem it at once: the version of MainEntity lets only the first mark it used.
 * Only the SHA-256 hash of the token is stored — a database leak gives no usable links.
 */
@Entity
@Table(name = "invite")
public class Invite extends MainEntity {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    public static Invite of(final String tokenHash, final AppUser user, final Instant expiresAt) {
        final Invite invite = new Invite();
        invite.tokenHash = tokenHash;
        invite.user = user;
        invite.expiresAt = expiresAt;
        return invite;
    }

    public boolean isUsable() {
        return this.usedAt == null && Instant.now().isBefore(this.expiresAt);
    }

    public AppUser getUser() { return this.user; }
    public Instant getExpiresAt() { return this.expiresAt; }
    public void markUsed() { this.usedAt = Instant.now(); }
}
