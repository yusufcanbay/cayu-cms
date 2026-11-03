package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord;
import io.quarkus.security.webauthn.WebAuthnSecurity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.common.ApiErrors;

/**
 * Sessions of people signed in with a passkey: signing in (instead of the extension's login endpoint, so the session
 * carries the person's session generation) and ending all sessions of a person — e.g. after a lost device.
 */
@ApplicationScoped
public class SessionService {

    /** Signing in did not work — the same answer whatever the reason, so nobody learns which passkeys exist. */
    private static final String SIGN_IN_FAILED = "auth.signInFailed";

    @Inject
    WebAuthnSecurity webAuthnSecurity;

    @Inject
    CayuWebAuthnUserProvider userProvider;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    UserService userService;

    /** Checks the passkey (body = JSON of webauthn.js loginClientSteps()) and starts a session in this browser. */
    public Uni<Void> signIn(final JsonObject assertion, final RoutingContext context) {
        final Uni<WebAuthnCredentialRecord> checked = this.webAuthnSecurity.login(assertion, context);
        return checked
                .onFailure().transform(failure -> {
                    Log.infof("sign-in refused: %s", failure.getMessage());
                    return ApiErrors.badRequest(SIGN_IN_FAILED);
                })
                .call(record -> this.userProvider.update(record.getCredentialID(), record.getCounter()))
                .flatMap(record -> this.start(UserIds.parse(record.getUsername()), context));
    }

    /** A session for this person in this browser, with the current generation. */
    private Uni<Void> start(final UUID userId, final RoutingContext context) {
        final Uni<AppUser> user = this.userService.findForSession(userId);
        return user
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(SIGN_IN_FAILED))
                .invoke(found -> this.keep(found.getId(), found.getSessionGeneration(), context))
                .replaceWithVoid();
    }

    /** Ends all sessions of the person; returns the new generation. */
    @WithTransaction
    public Uni<Integer> endAll(final UUID userId) {
        final Uni<AppUser> user = this.appUserRepository.findById(userId);
        return user
                .onItem().ifNull().failWith(NotFoundException::new)
                .invoke(AppUser::endSessions)
                .invoke(_ -> Log.infof("user %s: all sessions ended", userId))
                .map(AppUser::getSessionGeneration);
    }

    /** Ends all other sessions of the person — this browser stays signed in. */
    public Uni<Void> endOthers(final UUID userId, final RoutingContext context) {
        return this.endAll(userId).invoke(generation -> this.keep(userId, generation, context)).replaceWithVoid();
    }

    /** This browser goes on with the given generation (after the person's sessions were ended from here). */
    public void keep(final UUID userId, final int generation, final RoutingContext context) {
        final String principal = UserIds.principal(userId, generation);
        this.webAuthnSecurity.rememberUser(principal, context);
    }
}
