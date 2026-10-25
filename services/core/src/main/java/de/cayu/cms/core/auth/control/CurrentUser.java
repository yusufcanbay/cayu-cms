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
                    // without a role the person no longer exists (see RoleAugmentor) — their id must not end up in the
                    // log or in versions, the database would refuse it
                    .map(identity -> identity.isAnonymous() || identity.getRoles().isEmpty()
                            ? null : UserIds.parse(identity.getPrincipal().getName()))
                    .onFailure().recoverWithNull();
        } catch (final RuntimeException e) {
            return Uni.createFrom().nullItem();
        }
    }
}
