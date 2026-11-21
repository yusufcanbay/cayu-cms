package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.RecoveryCode;

@ApplicationScoped
public class RecoveryCodeRepository implements PanacheRepositoryBase<RecoveryCode, String> {

    /** The codes of one person. */
    private static final String OF_USER = "user.id = ?1";

    public Uni<Long> countByUser(final UUID userId) {
        return this.count(OF_USER, userId);
    }

    /** Uses up the code if it belongs to this person: 1 = it did (and is gone now), 0 = no such code. */
    public Uni<Long> deleteOfUser(final String codeHash, final UUID userId) {
        return this.delete("codeHash = ?1 and user.id = ?2", codeHash, userId);
    }

    public Uni<Long> deleteByUser(final UUID userId) {
        return this.delete(OF_USER, userId);
    }
}
