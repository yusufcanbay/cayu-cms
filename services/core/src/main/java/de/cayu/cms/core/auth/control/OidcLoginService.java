package de.cayu.cms.core.auth.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.common.ApiErrors;

/**
 * Who a person signed in at the provider is in CaYu (#33): only someone connected — by an invitation or from "Meine Anmeldung" — never matched by
 * the mail address. Logs only the provider and CaYu's ids, never the id at the provider or a mail address.
 */
@ApplicationScoped
public class OidcLoginService {

    private static final String INVITE_INVALID = "auth.inviteInvalid";
    /** The owner always keeps a passkey (or password + code) as the way back: they connect from "Meine Anmeldung", not by an invitation. */
    private static final String OWNER_FIRST_OTHER_WAY = "oidc.ownerNeedsPasskey";
    /** Separating would leave no way in. */
    private static final String LAST_WAY = "oidc.lastWay";

    @Inject
    OidcLoginRepository oidcLoginRepository;

    @Inject
    InviteService inviteService;

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    WhoCanSignIn whoCanSignIn;

    @Inject
    AuditService auditService;

    /** The person connected with this id at this provider, or null. */
    @WithSession
    public Uni<AppUser> person(final String issuer, final String subject) {
        final Uni<OidcLogin> login = this.oidcLoginRepository.findWithUser(issuer, subject);
        return login.map(found -> {
            if (found == null) {
                Log.infof("oidc sign-in refused: nobody connected (provider %s)", issuer);
                return null;
            }
            Log.infof("user %s signed in over oidc", found.getUserId());
            return found.getUser();
        });
    }

    /** Before sending the browser to the provider: the invitation is usable and not the owner's. */
    @WithSession
    public Uni<Void> requireInviteConnectable(final String token) {
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .invoke(OidcLoginService::requireNotOwner)
                .replaceWithVoid();
    }

    /** Back from the provider with an invitation: its person is connected and the invitation used — checked again, it may have gone meanwhile. */
    @WithTransaction
    public Uni<AppUser> connectWithInvite(final String token, final String issuer, final String subject) {
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        return invite
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .invoke(OidcLoginService::requireNotOwner)
                .call(usable -> this.connect(usable.getUser(), issuer, subject))
                .invoke(Invite::markUsed)
                .map(Invite::getUser);
    }

    /** Back from the provider, signed in in CaYu before: this person is connected (a connection of before is replaced). */
    @WithTransaction
    public Uni<AppUser> connectUser(final UUID userId, final String issuer, final String subject) {
        final Uni<AppUser> user = this.appUserRepository.findById(userId);
        return user
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest(INVITE_INVALID))
                .call(found -> this.connect(found, issuer, subject));
    }

    /** Whether the person is connected with the login of the provider. */
    @WithSession
    public Uni<Boolean> isConnected(final UUID userId) {
        final Uni<OidcLogin> login = this.oidcLoginRepository.findByUser(userId);
        return login.map(found -> found != null);
    }

    /** Separated from the login — only while another way that works is left. */
    @WithTransaction
    public Uni<Void> disconnect(final UUID userId) {
        final Uni<OidcLogin> login = this.oidcLoginRepository.findByUser(userId);
        return login.flatMap(found -> {
            if (found == null) {
                return Uni.createFrom().voidItem();
            }
            // removed first, then asked what is left: refused, the transaction takes the removal back
            return this.oidcLoginRepository.deleteRow(userId)
                    .chain(() -> this.whoCanSignIn.canSignIn(userId))
                    .flatMap(canSignIn -> {
                        if (!canSignIn) {
                            return Uni.createFrom().failure(ApiErrors.conflict(LAST_WAY));
                        }
                        return this.auditService.record(AuditAction.DELETED, AuditEntity.OIDC_LOGIN, userId);
                    })
                    .invoke(_ -> Log.infof("user %s: oidc connection removed", userId));
        });
    }

    /** The id at the provider belongs to this person from now on — refused if it is another person's already. */
    private Uni<Void> connect(final AppUser user, final String issuer, final String subject) {
        final Uni<OidcLogin> taken = this.oidcLoginRepository.findWithUser(issuer, subject);
        return taken.flatMap(found -> {
            if (found != null && !found.getUserId().equals(user.getId())) {
                Log.warnf("oidc connection refused for user %s: the login is connected with user %s", user.getId(), found.getUserId());
                return Uni.createFrom().failure(ApiErrors.conflict("oidc.taken"));
            }
            if (found != null) {
                return Uni.createFrom().voidItem();
            }
            return this.oidcLoginRepository.deleteRow(user.getId())
                    .chain(() -> this.oidcLoginRepository.persist(OidcLogin.of(user, issuer, subject)))
                    .call(_ -> this.auditService.record(AuditAction.CREATED, AuditEntity.OIDC_LOGIN, user.getId(), user.getName()))
                    .invoke(_ -> Log.infof("user %s connected with the oidc login (provider %s)", user.getId(), issuer))
                    .replaceWithVoid();
        });
    }

    private static void requireNotOwner(final Invite invite) {
        if (invite.getUser().isOwner()) {
            throw ApiErrors.conflict(OWNER_FIRST_OTHER_WAY);
        }
    }
}
