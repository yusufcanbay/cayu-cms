package de.cayu.cms.core.auth.control;

import de.cayu.cms.core.auth.entity.Invite;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class InviteRepository implements PanacheRepositoryBase<Invite, String> {

    public Uni<Invite> findWithUser(final String tokenHash) {
        return this.find("from Invite i join fetch i.user where i.tokenHash = ?1", tokenHash).firstResult();
    }
}
