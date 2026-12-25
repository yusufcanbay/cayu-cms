package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.ApiErrors;

/**
 * Who can really sign in right now — the one place for this question, before a way in or an admin is taken away: with a passkey, or with password + code
 * or the login of the provider (OIDC) as long as that way is switched on ({@link SignInWays}). A login stored for a way that is off does not count. As
 * there, only the switches count, not whether the provider is set up at the moment. In the session of the caller.
 */
@ApplicationScoped
public class WhoCanSignIn {

    /** The last admin who can sign in would be gone. */
    private static final String LAST_ADMIN = "users.lastAdmin";

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    SignInWays signInWays;

    /** How many admins can sign in. */
    public Uni<Long> countAdmins() {
        final Uni<SignInWays.Ways> ways = this.signInWays.current();
        return ways.flatMap(allowed -> this.appUserRepository.countAdminsWhoCanSignIn(allowed));
    }

    /** Whether this person can sign in at all — an open invitation does not count. */
    public Uni<Boolean> canSignIn(final UUID userId) {
        final Uni<SignInWays.Ways> ways = this.signInWays.current();
        return ways.flatMap(allowed -> this.appUserRepository.countIfCanSignIn(userId, allowed)).map(count -> count > 0);
    }

    /** Fails with {@value #LAST_ADMIN} unless another admin than this one can sign in. */
    public Uni<Void> requireOtherAdmin(final UUID userId) {
        final Uni<SignInWays.Ways> ways = this.signInWays.current();
        return ways.flatMap(allowed -> this.appUserRepository.countOtherAdminsWhoCanSignIn(userId, allowed))
                .invoke(admins -> {
                    if (admins == 0) {
                        throw ApiErrors.conflict(LAST_ADMIN);
                    }
                })
                .replaceWithVoid();
    }
}
