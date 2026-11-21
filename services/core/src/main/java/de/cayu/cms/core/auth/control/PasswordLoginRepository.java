package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.PasswordLogin;

@ApplicationScoped
public class PasswordLoginRepository implements PanacheRepositoryBase<PasswordLogin, UUID> {

    /** The login of this person with the person, or null. */
    public Uni<PasswordLogin> findWithUser(final UUID userId) {
        return this.find("from PasswordLogin p join fetch p.user where p.userId = ?1", userId).firstResult();
    }

    /** The login of this name (stored in lower case) with its person, or null. */
    public Uni<PasswordLogin> findByLoginName(final String loginName) {
        return this.find("from PasswordLogin p join fetch p.user where p.loginName = ?1", loginName).firstResult();
    }
}
