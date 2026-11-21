package de.cayu.cms.core.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A one-time code instead of the app code (lost phone); only its SHA-256 hash is stored, the row goes when used. */
@Entity
@Table(name = "recovery_code")
public class RecoveryCode {

    @Id
    @Column(name = "code_hash", length = 64)
    private String codeHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    public static RecoveryCode of(final String codeHash, final AppUser user) {
        final RecoveryCode code = new RecoveryCode();
        code.codeHash = codeHash;
        code.user = user;
        return code;
    }

    public String getCodeHash() { return this.codeHash; }
    public AppUser getUser() { return this.user; }
}
