package de.cayu.cms.core.auth.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.PasswordLogin;
import de.cayu.cms.core.common.RowDelete;

@ApplicationScoped
public class PasswordLoginRepository implements RowDelete<PasswordLogin> {

    /** The login of this person with the person, or null. */
    public Uni<PasswordLogin> findWithUser(final UUID userId) {
        return this.find("from PasswordLogin p join fetch p.user where p.userId = ?1", userId).firstResult();
    }

    /** The login of this name (stored in lower case) with its person, or null. */
    public Uni<PasswordLogin> findByLoginName(final String loginName) {
        return this.find("from PasswordLogin p join fetch p.user where p.loginName = ?1", loginName).firstResult();
    }

    /** The people whose only way in is password + code (no passkey), with the person, by name — in one query. */
    public Uni<List<PasswordLogin>> listWithoutPasskey() {
        return this.find("from PasswordLogin p join fetch p.user u where not exists (from WebAuthnCredential c where c.user = u) order by u.name").list();
    }
}
