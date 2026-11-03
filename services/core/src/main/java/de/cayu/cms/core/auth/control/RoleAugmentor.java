package de.cayu.cms.core.auth.control;

import de.cayu.cms.core.auth.entity.AppUser;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;

/**
 * Role and name of a signed-in person come from the database on every request — a removed person, a changed role or
 * "sign out everywhere" takes effect immediately, whatever the session cookie says: such a session counts as not signed
 * in (401, the admin shows the login). Identities that already carry roles (admin token, tests) stay as they are.
 */
@ApplicationScoped
public class RoleAugmentor implements SecurityIdentityAugmentor {

    public static final String NAME_ATTRIBUTE = "cayu.name";
    /** Set for people signed in with a passkey (not for the admin token or tests) — see PasskeyConfirmation. */
    public static final String PASSKEY_ATTRIBUTE = "cayu.passkey";

    @Inject
    AppUserRepository appUserRepository;

    @Override
    public Uni<SecurityIdentity> augment(final SecurityIdentity identity, final AuthenticationRequestContext context) {
        if (identity.isAnonymous() || !identity.getRoles().isEmpty()) {
            return Uni.createFrom().item(identity);
        }
        final String principal = identity.getPrincipal().getName();
        final UUID userId = UserIds.parse(principal);
        if (userId == null) {
            return Uni.createFrom().item(identity);
        }
        final int generation = UserIds.generation(principal);
        final Uni<AppUser> user = Panache.withSession(() -> this.appUserRepository.findById(userId));
        return user.map(found -> withRole(identity, found, generation, userId));
    }

    private static SecurityIdentity withRole(final SecurityIdentity identity, final AppUser user, final int generation,
                                             final UUID userId) {
        if (user == null || user.getSessionGeneration() != generation) {
            return notSignedIn(userId);
        }
        return QuarkusSecurityIdentity.builder(identity)
                .addRole(user.getRole().name())
                .addAttribute(NAME_ATTRIBUTE, user.getName())
                .addAttribute(PASSKEY_ATTRIBUTE, Boolean.TRUE)
                .build();
    }

    /** Removed person (or a database reset) or a session ended by "sign out everywhere". */
    private static SecurityIdentity notSignedIn(final UUID userId) {
        Log.debugf("session of user %s no longer valid", userId);
        // like Quarkus' own anonymous identity: an empty name, never null
        return QuarkusSecurityIdentity.builder().setAnonymous(true).setPrincipal(new QuarkusPrincipal("")).build();
    }
}
