package de.cayu.cms.core.auth.control;

import java.util.Collection;
import java.util.List;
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

    private static final String HAS_PASSKEY = "exists (from WebAuthnCredential c where c.user = u)";
    private static final String HAS_PASSWORD = "exists (from PasswordLogin p where p.user = u)";
    private static final String HAS_OIDC = "exists (from OidcLogin o where o.user = u)";
    private static final String OR = " or ";

    /** Admins who can sign in, apart from the given person — asked through {@link WhoCanSignIn}, like the two below. */
    Uni<Long> countOtherAdminsWhoCanSignIn(final UUID except, final SignInWays.Ways ways) {
        return this.count("from AppUser u where ?1 member of u.roles and u.id <> ?2 and " + canSignIn(ways), Role.ADMIN, except);
    }

    /** Admins who can sign in. */
    Uni<Long> countAdminsWhoCanSignIn(final SignInWays.Ways ways) {
        return this.count("from AppUser u where ?1 member of u.roles and " + canSignIn(ways), Role.ADMIN);
    }

    /** Whether this person can sign in at all (1) or not yet (0). */
    Uni<Long> countIfCanSignIn(final UUID id, final SignInWays.Ways ways) {
        return this.count("from AppUser u where u.id = ?1 and " + canSignIn(ways), id);
    }

    /** The condition for someone who can sign in: a passkey always counts, the other ways only while they are on. */
    private static String canSignIn(final SignInWays.Ways ways) {
        final StringBuilder condition = new StringBuilder(HAS_PASSKEY);
        if (ways.password()) {
            condition.append(OR).append(HAS_PASSWORD);
        }
        if (ways.oidc()) {
            condition.append(OR).append(HAS_OIDC);
        }
        return "(" + condition + ")";
    }

    /** The admin of this name (any case), or null. */
    public Uni<AppUser> findAdminByName(final String name) {
        return this.find("from AppUser u where ?1 member of u.roles and lower(u.name) = lower(?2)", Role.ADMIN, name).firstResult();
    }

    /** The owner, or null (only before the first admin, or after an emergency left nobody). */
    public Uni<AppUser> findOwner() {
        return this.find("from AppUser u where ?1 member of u.roles", Role.OWNER).firstResult();
    }

    /** Everybody with their roles, always in the same order (two people of the same name keep their places) — one query, not one per person. */
    public Uni<List<AppUser>> listWithRoles() {
        return this.list("select distinct u from AppUser u left join fetch u.roles order by u.id");
    }

    /** The names of these people by id — who changed something (people deleted since are missing). */
    public Uni<Map<UUID, String>> namesById(final Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Uni.createFrom().item(Map.of());
        }
        // any order: a map by id
        return this.list("id in ?1", ids).map(users -> users.stream().collect(Collectors.toMap(AppUser::getId, AppUser::getName)));
    }
}
