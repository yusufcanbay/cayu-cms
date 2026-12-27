package de.cayu.cms.core.auth.control;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Invite;

@ApplicationScoped
public class InviteRepository implements PanacheRepositoryBase<Invite, String> {

    public Uni<Invite> findWithUser(final String tokenHash) {
        return this.find("from Invite i join fetch i.user where i.tokenHash = ?1", tokenHash).firstResult();
    }

    /** The invitations not used and not expired yet, with their person — for the list of people (one query for all). */
    public Uni<List<Invite>> listOpen(final Instant now) {
        // any order: a map by person
        return this.find("from Invite i join fetch i.user where i.usedAt is null and i.expiresAt > ?1", now).list();
    }

    /** Removes the person's invitations not used yet — expired ones too, they are worthless anyway. */
    public Uni<Long> deleteOpenOfUser(final UUID userId) {
        return this.delete("user.id = ?1 and usedAt is null", userId);
    }
}
