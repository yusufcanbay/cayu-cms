package de.cayu.cms.core.auth.boundary;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.auth.control.CayuWebAuthnUserProvider;
import de.cayu.cms.core.auth.control.InviteService;
import de.cayu.cms.core.auth.control.PasskeyConfirmation;
import de.cayu.cms.core.auth.control.RoleAugmentor;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.SetupCode;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.control.WebAuthnCredentialRepository;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.auth.entity.WebAuthnCredential;
import de.cayu.cms.core.common.ApiErrors;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.webauthn.WebAuthnSecurity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.Cookie;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Map;
import java.util.UUID;

/**
 * Signing in with passkeys, here and not at the WebAuthn extension's endpoint (switched off): the session carries the
 * person's session generation, so "sign out everywhere" can end it. Registering a passkey is only possible here, with a
 * valid invitation (or the setup code for the first admin).
 */
@Path("/api/auth")
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    @Inject
    UserService userService;

    @Inject
    InviteService inviteService;

    @Inject
    SetupCode setupCode;

    @Inject
    WebAuthnCredentialRepository credentialRepository;

    @Inject
    WebAuthnSecurity webAuthnSecurity;

    @Inject
    AuditService auditService;

    @Inject
    SecurityIdentity identity;

    @Inject
    PasskeyConfirmation confirmation;

    @Inject
    CayuWebAuthnUserProvider userProvider;

    @Inject
    SessionService sessionService;

    @GET
    @Path("/status")
    @PermitAll
    public Uni<Map<String, Boolean>> status() {
        return this.userService.setupRequired().map(required -> Map.of("setupRequired", required));
    }

    /** First admin: setup code → person + invitation token for registering the passkey. */
    @POST
    @Path("/setup")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, String>> setup(@NotNull @Valid final SetupDto dto) {
        return this.userService.setup(dto.code(), dto.name())
                .invoke(invited -> Log.infof("first admin %s created", invited.user().id()))
                .map(invited -> Map.of("inviteToken", invited.inviteToken()));
    }

    /** Who the invitation is for: WebAuthn user name (= user id) and display name. */
    @GET
    @Path("/invite/{token}")
    @PermitAll
    public Uni<Map<String, String>> invite(@PathParam("token") final String token) {
        return Panache.withSession(() -> this.inviteService.findUsable(token))
                .onItem().ifNull().failWith(NotFoundException::new)
                .map(invite -> Map.of("username", invite.getUser().getId().toString(), "name", invite.getUser().getName()));
    }

    /**
     * Registers a passkey for the person of a valid invitation; body = JSON of {@code webauthn.js} registerClientSteps().
     * Signs the person in afterwards.
     */
    @POST
    @Path("/register")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> register(@QueryParam("token") final String token, final String body, final RoutingContext context) {
        final JsonObject credential;
        try {
            credential = new JsonObject(body);
        } catch (final DecodeException | NullPointerException _) {
            throw ApiErrors.badRequest("auth.invalidPasskey");
        }
        return Panache.withSession(() -> this.inviteService.findUsable(token))
                .onItem().ifNull().failWith(() -> ApiErrors.badRequest("auth.inviteInvalid"))
                .flatMap(invite -> {
                    final String username = invite.getUser().getId().toString();
                    return this.webAuthnSecurity.register(username, credential, context)
                            .onFailure().transform(failure -> {
                                Log.infof("passkey registration refused: %s", failure.getMessage());
                                return ApiErrors.badRequest("auth.invalidPasskey");
                            })
                            .flatMap(record -> Panache.withTransaction(() -> this.inviteService.findUsable(token)
                                    .onItem().ifNull().failWith(() -> ApiErrors.badRequest("auth.inviteInvalid"))
                                    .call(usable -> this.credentialRepository.persist(WebAuthnCredential.of(record, usable.getUser())))
                                    .invoke(Invite::markUsed)
                                    .call(usable -> this.auditService.record(AuditAction.CREATED, "Passkey", usable.getUser().getId(), usable.getUser().getName()))))
                            .invoke(usable -> {
                                if (usable.getUser().getRole() == Role.ADMIN) {
                                    this.setupCode.close();
                                }
                                this.sessionService.keep(usable.getUser().getId(), usable.getUser().getSessionGeneration(), context);
                            });
                })
                .map(ignored -> Response.noContent().build());
    }

    /** Signing in with a passkey of this device; body = JSON of webauthn.js loginClientSteps(). */
    @POST
    @Path("/login")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> login(final String body, final RoutingContext context) {
        final JsonObject assertion;
        try {
            assertion = new JsonObject(body);
        } catch (final DecodeException | NullPointerException _) {
            throw ApiErrors.badRequest("auth.signInFailed");
        }
        return this.sessionService.signIn(assertion, context).map(_ -> Response.noContent().build());
    }

    @GET
    @Path("/me")
    @Authenticated
    public MeDto me() {
        final String role = this.identity.getRoles().stream().findFirst().orElse(null);
        if (role == null) {
            // signed in, but the person no longer exists
            throw new NotFoundException();
        }
        return new MeDto(UserIds.parse(this.identity.getPrincipal().getName()),
                this.identity.getAttribute(RoleAugmentor.NAME_ATTRIBUTE), role);
    }

    /** Whether a dangerous action would ask for the passkey right now (the admin asks before a plain download). */
    @GET
    @Path("/confirm")
    @Authenticated
    public Map<String, Boolean> confirmStatus(final RoutingContext context) {
        final Cookie cookie = context.request().getCookie(PasskeyConfirmation.COOKIE);
        final String token = cookie == null ? null : cookie.getValue();
        return Map.of("confirmed", this.confirmation.isConfirmed(this.identity, token));
    }

    /**
     * Confirming with the passkey once more (body = JSON of webauthn.js loginClientSteps()); holds for 15 minutes in
     * this browser. Only a passkey of the signed-in person counts.
     */
    @POST
    @Path("/confirm")
    @Authenticated
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> confirm(final String body, final RoutingContext context) {
        final UUID me = UserIds.parse(this.identity.getPrincipal().getName());
        if (me == null) {
            throw new NotFoundException();
        }
        final JsonObject assertion;
        try {
            assertion = new JsonObject(body);
        } catch (final DecodeException | NullPointerException _) {
            throw ApiErrors.badRequest("auth.confirmFailed");
        }
        return this.webAuthnSecurity.login(assertion, context)
                .onFailure().transform(failure -> {
                    Log.infof("passkey confirmation refused: %s", failure.getMessage());
                    return ApiErrors.badRequest("auth.confirmFailed");
                })
                .call(record -> {
                    if (!me.equals(UserIds.parse(record.getUsername()))) {
                        Log.warnf("passkey confirmation with a passkey of someone else: user %s", me);
                        return Uni.createFrom().failure(ApiErrors.badRequest("auth.confirmOtherPerson"));
                    }
                    return this.userProvider.update(record.getCredentialID(), record.getCounter());
                })
                .invoke(_ -> this.confirmation.confirm(me, context))
                .map(_ -> Response.noContent().build());
    }

    @POST
    @Path("/logout")
    @PermitAll
    public Response logout(final RoutingContext context) {
        this.confirmation.forget(context);
        this.webAuthnSecurity.logout(context);
        return Response.noContent().build();
    }
}
