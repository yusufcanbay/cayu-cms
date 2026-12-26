package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;

/**
 * Id of the signed-in person for revisions and the audit log; null for the admin token, tests or no request.
 */
@ApplicationScoped
public class CurrentUser {

    @Inject
    CurrentIdentityAssociation identityAssociation;

    private static UUID idOf(final SecurityIdentity identity) {
        if (identity.isAnonymous() || identity.getRoles().isEmpty()) {
            return null;
        }
        return UserIds.parse(identity.getPrincipal().getName());
    }

    /**
     * A sign-in that is no longer valid is nobody, that is common. Anything else (the database does not answer) also counts as nobody, the safe side — but
     * then the audit log lacks who it was, so it is logged. The kind only: the message could name what was sent to sign in.
     */
    private static void logUnknown(final Throwable failure) {
        if (!(failure instanceof SecurityException)) {
            Log.warnf("who is signed in could not be read (%s)", failure.getClass().getSimpleName());
        }
    }

    public Uni<UUID> id() {
        try {
            return this.identityAssociation.getDeferredIdentity()
                    // without a role the person no longer exists (see RoleAugmentor) — their id must not end up in the
                    // log or in versions, the database would refuse it
                    .map(CurrentUser::idOf)
                    .onFailure().recoverWithItem(failure -> {
                        logUnknown(failure);
                        return null;
                    });
        } catch (final RuntimeException _) {
            // outside a request (startup, a background job) there is no signed-in person
            return Uni.createFrom().nullItem();
        }
    }

    /** The signed-in person is an admin (the admin token counts as one). */
    public Uni<Boolean> isAdmin() {
        try {
            return this.identityAssociation.getDeferredIdentity()
                    .map(identity -> !identity.isAnonymous() && identity.hasRole(Role.ADMIN_NAME))
                    .onFailure().recoverWithItem(failure -> {
                        logUnknown(failure);
                        return false;
                    });
        } catch (final RuntimeException _) {
            // outside a request (startup, a background job) there is no signed-in person
            return Uni.createFrom().item(false);
        }
    }
}
