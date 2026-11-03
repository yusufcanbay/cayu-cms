package de.cayu.cms.core.auth.control;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Invite;

@ApplicationScoped
public class InviteRepository implements PanacheRepositoryBase<Invite, String> {

    public Uni<Invite> findWithUser(final String tokenHash) {
        return this.find("from Invite i join fetch i.user where i.tokenHash = ?1", tokenHash).firstResult();
    }
}
