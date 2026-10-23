package de.cayu.cms.core.auth.control;

import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;

/**
 * Id of the signed-in person for revisions and the audit log; null for the admin token, tests or no request.
 */
@ApplicationScoped
public class CurrentUser {

    @Inject
    CurrentIdentityAssociation identityAssociation;

    public Uni<UUID> id() {
        try {
            return this.identityAssociation.getDeferredIdentity()
                    .map(identity -> identity.isAnonymous() ? null : UserIds.parse(identity.getPrincipal().getName()))
                    .onFailure().recoverWithNull();
        } catch (final RuntimeException e) {
            return Uni.createFrom().nullItem();
        }
    }
}
