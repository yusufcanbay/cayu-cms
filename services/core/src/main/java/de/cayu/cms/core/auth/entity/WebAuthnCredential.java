package de.cayu.cms.core.auth.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import io.quarkus.security.webauthn.WebAuthnCredentialRecord;

/**
 * A passkey: public key and signature counter. The private key never leaves the person's device.
 */
@Entity
@Table(name = "webauthn_credential")
public class WebAuthnCredential {

    @Id
    @Column(name = "credential_id", length = 1024)
    private String credentialId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "public_key", nullable = false)
    private byte[] publicKey;

    @Column(name = "public_key_algorithm", nullable = false)
    private long publicKeyAlgorithm;

    @Column(nullable = false)
    private long counter;

    private UUID aaguid;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    public static WebAuthnCredential of(final WebAuthnCredentialRecord record, final AppUser user) {
        final WebAuthnCredentialRecord.RequiredPersistedData data = record.getRequiredPersistedData();
        final WebAuthnCredential credential = new WebAuthnCredential();
        credential.credentialId = data.credentialId();
        credential.user = user;
        credential.publicKey = data.publicKey();
        credential.publicKeyAlgorithm = data.publicKeyAlgorithm();
        credential.counter = data.counter();
        credential.aaguid = data.aaguid();
        credential.dateCreated = Instant.now();
        return credential;
    }

    /** Record for the WebAuthn extension; the user name is the user's id. */
    public WebAuthnCredentialRecord toRecord(final String username) {
        return WebAuthnCredentialRecord.fromRequiredPersistedData(new WebAuthnCredentialRecord.RequiredPersistedData(
                username, this.credentialId, this.aaguid, this.publicKey, this.publicKeyAlgorithm, this.counter));
    }

    public String getCredentialId() { return this.credentialId; }
    public AppUser getUser() { return this.user; }
    public UUID getAaguid() { return this.aaguid; }
    public Instant getDateCreated() { return this.dateCreated; }
    public long getCounter() { return this.counter; }
    public void setCounter(final long counter) { this.counter = counter; }
    public Instant getLastUsedAt() { return this.lastUsedAt; }
    public void setLastUsedAt(final Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
}
