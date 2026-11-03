package de.cayu.cms.core.auth.control;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.RowDelete;

@ApplicationScoped
public class AppUserRepository implements RowDelete<AppUser> {

    /** Admins who can actually sign in, apart from the given person. */
    public Uni<Long> countOtherAdminsWithPasskey(final UUID except) {
        return this.count("from AppUser u where u.role = ?1 and u.id <> ?2 and exists (from WebAuthnCredential c where c.user = u)",
                Role.ADMIN, except);
    }

    /** Admins who can actually sign in (have at least one passkey). */
    public Uni<Long> countAdminsWithPasskey() {
        return this.count("from AppUser u where u.role = ?1 and exists (from WebAuthnCredential c where c.user = u)", Role.ADMIN);
    }

    /** The admin of this name (any case), or null. */
    public Uni<AppUser> findAdminByName(final String name) {
        return this.find("role = ?1 and lower(name) = lower(?2)", Role.ADMIN, name).firstResult();
    }

    /** The names of these people by id — who changed something (people deleted since are missing). */
    public Uni<Map<UUID, String>> namesById(final Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Uni.createFrom().item(Map.of());
        }
        return this.list("id in ?1", ids).map(users -> users.stream().collect(Collectors.toMap(AppUser::getId, AppUser::getName)));
    }
}
