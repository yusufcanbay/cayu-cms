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
 * A person connected with the login of the installation's OIDC provider: the provider ({@code issuer}) and the person's fixed id there
 * ({@code subject}, the "sub" of the ID token). One per person, only for those who connected.
 */
@Entity
@Table(name = "oidc_login")
public class OidcLogin {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "issuer", length = 255, nullable = false)
    private String issuer;

    @Column(name = "subject", length = 255, nullable = false)
    private String subject;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    public static OidcLogin of(final AppUser user, final String issuer, final String subject) {
        final OidcLogin login = new OidcLogin();
        login.user = user;
        login.issuer = issuer;
        login.subject = subject;
        login.dateCreated = Instant.now();
        return login;
    }

    public UUID getUserId() { return this.userId; }
    public AppUser getUser() { return this.user; }
    public String getIssuer() { return this.issuer; }
    public String getSubject() { return this.subject; }
    public Instant getDateCreated() { return this.dateCreated; }
}
