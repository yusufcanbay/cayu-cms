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
}
