package de.cayu.cms.core.auth.control;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.UserMail;

@ApplicationScoped
public class UserMailRepository implements PanacheRepositoryBase<UserMail, UUID> {

    /** The addresses of these people (those who gave one). */
    public Uni<List<UserMail>> listOf(final Collection<UUID> users) {
        if (users.isEmpty()) {
            return Uni.createFrom().item(List.of());
        }
        // any order: each address gets its own mail
        return this.list("userId in ?1", users);
    }

    /** The address removed (the field left empty). */
    public Uni<Long> deleteOf(final UUID userId) {
        return this.delete("userId = ?1", userId);
    }
}
