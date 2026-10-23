package de.cayu.cms.core.auth.control;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class AppUserRepository implements PanacheRepositoryBase<AppUser, UUID> {

    /** Admins who can actually sign in, apart from the given person. */
    public Uni<Long> countOtherAdminsWithPasskey(final UUID except) {
        return this.count("from AppUser u where u.role = ?1 and u.id <> ?2 and exists (from WebAuthnCredential c where c.user = u)",
                Role.ADMIN, except);
    }

    /** Admins who can actually sign in (have at least one passkey). */
    public Uni<Long> countAdminsWithPasskey() {
        return this.count("from AppUser u where u.role = ?1 and exists (from WebAuthnCredential c where c.user = u)", Role.ADMIN);
    }
}
