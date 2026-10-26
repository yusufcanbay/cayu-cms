package de.cayu.cms.core.auth.control;

import io.quarkus.logging.Log;
import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord;
import io.quarkus.security.webauthn.WebAuthnUserProvider;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Passkey storage for the WebAuthn extension (login). Registration does not go through here — it is only possible
 * with an invitation ({@code AuthResource}), the extension's own registration endpoint is switched off.
 * The WebAuthn user name is the user's id.
 */
@ApplicationScoped
public class CayuWebAuthnUserProvider implements WebAuthnUserProvider {

    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Override
    @WithTransaction
    public Uni<List<WebAuthnCredentialRecord>> findByUsername(final String username) {
        final UUID userId = UserIds.parse(username);
        if (userId == null) {
            return Uni.createFrom().item(List.of());
        }
        return this.credentialRepository.findByUser(userId)
                .map(list -> list.stream().map(credential -> credential.toRecord(username)).toList());
    }

    @Override
    @WithTransaction
    public Uni<WebAuthnCredentialRecord> findByCredentialId(final String credentialId) {
        return this.credentialRepository.find("from WebAuthnCredential c join fetch c.user where c.credentialId = ?1", credentialId)
                .firstResult()
                .onItem().ifNull().failWith(() -> new IllegalArgumentException("unknown credential"))
                .map(credential -> credential.toRecord(credential.getUser().getId().toString()));
    }

    /** After each login: the signature counter (detects cloned authenticators) and when it was last used. */
    @Override
    @WithTransaction
    public Uni<Void> update(final String credentialId, final long counter) {
        return this.credentialRepository.findById(credentialId)
                .invoke(credential -> {
                    if (credential != null) {
                        credential.setCounter(counter);
                        credential.setLastUsedAt(Instant.now());
                        Log.infof("signed in with a passkey: user %s", credential.getUser().getId());
                    } else {
                        Log.warnf("sign-in with an unknown passkey");
                    }
                })
                .replaceWithVoid();
    }

    /** Never used: registration only with an invitation (the extension's endpoint is off). */
    @Override
    public Uni<Void> store(final WebAuthnCredentialRecord record) {
        return Uni.createFrom().failure(new UnsupportedOperationException("registration only with an invitation"));
    }

    // roles come from the database via RoleAugmentor (reactive), not from here
}
