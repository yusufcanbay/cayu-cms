package de.cayu.cms.core.auth.control;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;

/**
 * Role and name of a signed-in person come from the database on every request — a removed person or a changed role
 * takes effect immediately, whatever the session cookie says. Identities that already carry roles (admin token, tests)
 * stay as they are.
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
        final UUID userId = UserIds.parse(identity.getPrincipal().getName());
        if (userId == null) {
            return Uni.createFrom().item(identity);
        }
        // a person who no longer exists (removed, or a database reset) keeps a session without any role
        return Panache.withSession(() -> this.appUserRepository.findById(userId))
                .map(user -> user == null ? identity : QuarkusSecurityIdentity.builder(identity)
                        .addRole(user.getRole().name())
                        .addAttribute(NAME_ATTRIBUTE, user.getName())
                        .addAttribute(PASSKEY_ATTRIBUTE, Boolean.TRUE)
                        .build());
    }
}
