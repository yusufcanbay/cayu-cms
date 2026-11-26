package de.cayu.cms.core.auth.control;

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

    /** Removes the person's invitations not used yet — expired ones too, they are worthless anyway. */
    public Uni<Long> deleteOpenOfUser(final UUID userId) {
        return this.delete("user.id = ?1 and usedAt is null", userId);
    }
}
