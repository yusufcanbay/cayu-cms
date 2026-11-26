package de.cayu.cms.core.auth.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Signing in without a passkey: login name, password (hashed) and the secret of an authenticator app — for people whose
 * computer has no passkey store (e.g. Linux). One per person, only for those who chose it.
 */
@Entity
@Table(name = "password_login")
public class PasswordLogin {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "login_name", length = 50, nullable = false, unique = true)
    private String loginName;

    @Column(name = "password_hash", length = 200, nullable = false)
    private String passwordHash;

    @Column(name = "totp_secret", length = 64, nullable = false)
    private String totpSecret;

    @Column(name = "last_totp_step", nullable = false)
    private long lastTotpStep;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    public static PasswordLogin of(final AppUser user, final String loginName, final String passwordHash, final String totpSecret) {
        final PasswordLogin login = new PasswordLogin();
        login.user = user;
        login.loginName = loginName;
        login.passwordHash = passwordHash;
        login.totpSecret = totpSecret;
        login.dateCreated = Instant.now();
        return login;
    }

    /** A new password and app for the same person (after a new invitation, e.g. a lost phone). */
    public void replace(final String loginName, final String passwordHash, final String totpSecret) {
        this.loginName = loginName;
        this.passwordHash = passwordHash;
        this.totpSecret = totpSecret;
        this.lastTotpStep = 0;
        this.dateCreated = Instant.now();
    }

    public UUID getUserId() { return this.userId; }
    public AppUser getUser() { return this.user; }
    public String getLoginName() { return this.loginName; }
    public String getPasswordHash() { return this.passwordHash; }
    /** Sealed (SecretBox); plain only in rows from before V5, until their next sign-in. */
    public String getTotpSecret() { return this.totpSecret; }
    public void setTotpSecret(final String totpSecret) { this.totpSecret = totpSecret; }
    public long getLastTotpStep() { return this.lastTotpStep; }
    public void setLastTotpStep(final long lastTotpStep) { this.lastTotpStep = lastTotpStep; }
    public Instant getDateCreated() { return this.dateCreated; }
}
