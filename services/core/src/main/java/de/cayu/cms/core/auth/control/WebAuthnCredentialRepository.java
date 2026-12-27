package de.cayu.cms.core.auth.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.WebAuthnCredential;

@ApplicationScoped
public class WebAuthnCredentialRepository implements PanacheRepositoryBase<WebAuthnCredential, String> {

    /** The passkeys of one person. */
    private static final String OF_USER = "user.id";

    public Uni<List<WebAuthnCredential>> findByUser(final UUID userId) {
        // any order: PasskeyService sorts them by date for the list, signing in takes any of them
        return this.find(OF_USER, userId).list();
    }

    /** The passkey with its person — for signing in. */
    public Uni<WebAuthnCredential> findWithUser(final String credentialId) {
        return this.find("from WebAuthnCredential c join fetch c.user where c.credentialId = ?1", credentialId).firstResult();
    }

    /** All passkeys with their people. */
    public Uni<List<WebAuthnCredential>> listWithUsers() {
        // any order: counted per person
        return this.find("from WebAuthnCredential c join fetch c.user").list();
    }

    public Uni<Long> countByUser(final UUID userId) {
        return this.count(OF_USER, userId);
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
