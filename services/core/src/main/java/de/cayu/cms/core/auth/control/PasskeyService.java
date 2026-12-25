package de.cayu.cms.core.auth.control;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.webauthn.WebAuthnCredentialRecord;
import io.quarkus.security.webauthn.WebAuthnSecurity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.boundary.PasskeyDto;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import de.cayu.cms.core.common.ApiErrors;

/**
 * The devices (passkeys) of a person: list, add another one while signed in, remove one — e.g. a lost phone.
 * Nobody removes their own last passkey (they could not sign in any more), and the last admin who can sign in keeps
 * theirs.
 */
@ApplicationScoped
public class PasskeyService {

    /** The passkey the browser sent is not valid; the invitation is unknown, used or too old. */
    private static final String INVALID_PASSKEY = "auth.invalidPasskey";
    private static final String INVITE_INVALID = "auth.inviteInvalid";


    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    WhoCanSignIn whoCanSignIn;

    @Inject
    SignInWays signInWays;

    @Inject
    PasswordLoginRepository passwordLoginRepository;

    @Inject
    WebAuthnSecurity webAuthnSecurity;

    @Inject
    AuditService auditService;

    @Inject
    UserService userService;

    @Inject
    InviteService inviteService;

    @WithTransaction
    public Uni<List<PasskeyDto>> list(final UUID userId) {
        final Uni<AppUser> user = this.findUser(userId);
        return user.flatMap(_ -> this.credentialRepository.findByUser(userId))
                .map(credentials -> credentials.stream()
                        .sorted(Comparator.comparing(WebAuthnCredential::getDateCreated))
                        .map(PasskeyService::toDto)
                        .toList());
    }

    /** Another device for the signed-in person; body = JSON of webauthn.js registerClientSteps(). */
    public Uni<PasskeyDto> add(final UUID userId, final JsonObject credential, final RoutingContext context) {
        final Uni<AppUser> user = userId == null ? Uni.createFrom().nullItem() : this.userService.findForSession(userId);
        return user.onItem().ifNull().failWith(NotFoundException::new)
                .flatMap(_ -> this.webAuthnSecurity.register(userId.toString(), credential, context))
                .onFailure(failure -> !(failure instanceof NotFoundException)).transform(failure -> {
                    Log.infof("passkey registration refused: %s", failure.getMessage());
                    return ApiErrors.badRequest(INVALID_PASSKEY);
                })
                .flatMap(this::store);
    }

    /**
     * The first (or a new) passkey of the person invited; body = JSON of webauthn.js registerClientSteps(). The
     * invitation is used up with it. Returns the person (to sign them in).
     */
    public Uni<AppUser> addWithInvite(final String token, final JsonObject credential, final RoutingContext context) {
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .flatMap(found -> this.webAuthnSecurity.register(found.getUser().getId().toString(), credential, context))
                .onFailure(failure -> !(failure instanceof BadRequestException)).transform(failure -> {
                    Log.infof("passkey registration refused: %s", failure.getMessage());
                    return ApiErrors.badRequest(INVALID_PASSKEY);
                })
                .flatMap(record -> this.redeem(token, record));
    }

    /** Checked passkey and invitation: stored, and the invitation used — once (checked again in the transaction). */
    @WithTransaction
    Uni<AppUser> redeem(final String token, final WebAuthnCredentialRecord record) {
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .call(usable -> this.credentialRepository.persist(WebAuthnCredential.of(record, usable.getUser())))
                .invoke(Invite::markUsed)
                .call(usable -> this.auditService.record(AuditAction.CREATED, AuditEntity.PASSKEY, usable.getUser().getId(), usable.getUser().getName()))
                .invoke(usable -> Log.infof("user %s: passkey set up with an invitation", usable.getUser().getId()))
                .map(Invite::getUser);
    }

    /**
     * Removes a passkey of the person; {@code me} = who is asking (their own last passkey always stays). All sessions of
     * the person end — one may be open on the lost device; returns the new session generation.
     */
    @WithTransaction
    public Uni<Integer> remove(final UUID userId, final String credentialId, final UUID me) {
        final Uni<WebAuthnCredential> credential = this.credentialRepository.findOfUser(userId, credentialId);
        return credential
                .onItem().ifNull().failWith(NotFoundException::new)
                .invoke(found -> UserService.requireNotOthersOwner(found.getUser(), me))
                .call(found -> this.requireAnotherWayIn(found.getUser(), me))
                .call(_ -> this.credentialRepository.deleteRow(credentialId))
                .call(found -> this.auditService.record(AuditAction.DELETED, AuditEntity.PASSKEY, userId, found.getUser().getName()))
                .invoke(found -> found.getUser().endSessions())
                .invoke(_ -> Log.infof("user %s: passkey removed, sessions ended", userId))
                .map(found -> found.getUser().getSessionGeneration());
    }

    /** The checked passkey into the database — its own transaction, after the check (which needs none). */
    @WithTransaction
    Uni<PasskeyDto> store(final WebAuthnCredentialRecord record) {
        final UUID userId = UserIds.parse(record.getUsername());
        return this.findUser(userId)
                .flatMap(user -> this.credentialRepository.persist(WebAuthnCredential.of(record, user)))
                .call(saved -> this.auditService.record(AuditAction.CREATED, AuditEntity.PASSKEY, userId, saved.getUser().getName()))
                .invoke(_ -> Log.infof("user %s: another passkey added", userId))
                .map(PasskeyService::toDto);
    }

    /**
     * The last passkey goes only if the person has password + code (and that way is on), or is not the one asking and no admin who can sign in is lost.
     */
    private Uni<Void> requireAnotherWayIn(final AppUser user, final UUID me) {
        final Uni<Long> passkeys = this.credentialRepository.countByUser(user.getId());
        return passkeys.flatMap(count -> this.hasPasswordThatWorks(user.getId()).flatMap(password -> {
            if (count > 1 || password) {
                return Uni.createFrom().voidItem();
            }
            if (Objects.equals(user.getId(), me)) {
                return Uni.createFrom().failure(ApiErrors.conflict("passkeys.last"));
            }
            if (!user.isAdmin()) {
                return Uni.createFrom().voidItem();
            }
            return this.whoCanSignIn.requireOtherAdmin(user.getId());
        }));
    }

    /** Password + code set up and not switched off for the whole installation. */
    private Uni<Boolean> hasPasswordThatWorks(final UUID userId) {
        final Uni<Boolean> allowed = this.signInWays.passwordAllowed();
        return allowed.flatMap(on -> this.passwordLoginRepository.findById(userId).map(login -> on && login != null));
    }

    private Uni<AppUser> findUser(final UUID userId) {
        if (userId == null) {
            // the admin token is nobody with devices
            return Uni.createFrom().failure(new NotFoundException());
        }
        return this.appUserRepository.findById(userId).onItem().ifNull().failWith(NotFoundException::new);
    }

    private static PasskeyDto toDto(final WebAuthnCredential credential) {
        final String kind = PasskeyKinds.of(credential.getAaguid());
        return new PasskeyDto(credential.getCredentialId(), kind, credential.getDateCreated(), credential.getLastUsedAt());
    }
}
