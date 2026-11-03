package de.cayu.cms.core.auth.control;

import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class WebAuthnCredentialRepository implements PanacheRepositoryBase<WebAuthnCredential, String> {

    public Uni<List<WebAuthnCredential>> findByUser(final UUID userId) {
        return this.find("user.id", userId).list();
    }

    /** The passkey with its person — for signing in. */
    public Uni<WebAuthnCredential> findWithUser(final String credentialId) {
        return this.find("from WebAuthnCredential c join fetch c.user where c.credentialId = ?1", credentialId).firstResult();
    }

    /** All passkeys with their people. */
    public Uni<List<WebAuthnCredential>> listWithUsers() {
        return this.find("from WebAuthnCredential c join fetch c.user").list();
    }

    public Uni<Long> countByUser(final UUID userId) {
        return this.count("user.id", userId);
    }

    /** This passkey, only if it belongs to this person (with the person). */
    public Uni<WebAuthnCredential> findOfUser(final UUID userId, final String credentialId) {
        return this.find("from WebAuthnCredential c join fetch c.user where c.credentialId = ?1 and c.user.id = ?2",
                credentialId, userId).firstResult();
    }

    /** Deleted by a statement, like RowDelete (the id is a string here). */
    public Uni<Long> deleteRow(final String credentialId) {
        return this.delete("credentialId = ?1", credentialId);
    }
}
