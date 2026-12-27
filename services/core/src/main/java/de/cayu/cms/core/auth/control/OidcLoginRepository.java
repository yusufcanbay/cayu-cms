package de.cayu.cms.core.auth.control;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.common.RowDelete;

@ApplicationScoped
public class OidcLoginRepository implements RowDelete<OidcLogin> {

    /** The person connected with this id at this provider, with the person, or null. */
    public Uni<OidcLogin> findWithUser(final String issuer, final String subject) {
        return this.find("from OidcLogin o join fetch o.user where o.issuer = ?1 and o.subject = ?2", issuer, subject).firstResult();
    }

    /** The connection of this person, or null. */
    public Uni<OidcLogin> findByUser(final UUID userId) {
        return this.find("from OidcLogin o where o.userId = ?1", userId).firstResult();
    }

    /** The people whose way in is the login and no passkey, with the person — in one query. */
    public Uni<List<OidcLogin>> listWithoutPasskey() {
        // any order: the names are sorted where they are shown (SignInWays)
        return this.find("from OidcLogin o join fetch o.user u where not exists (from WebAuthnCredential c where c.user = u)").list();
    }

    /** Everyone connected with the login — one query for the whole list of people. */
    public Uni<Set<UUID>> listUserIds() {
        // any order: a set of ids
        return this.listAll().map(found -> found.stream().map(OidcLogin::getUserId).collect(Collectors.toSet()));
    }

    /** The key of this table is the person, not an id of its own. */
    @Override
    public Uni<Long> deleteRow(final UUID userId) {
        return this.delete("userId = ?1", userId);
    }
}
