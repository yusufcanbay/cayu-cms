package de.cayu.cms.core.auth.boundary;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.webauthn.WebAuthnSecurity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.Cookie;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.CayuWebAuthnUserProvider;
import de.cayu.cms.core.auth.control.InviteService;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.control.PasskeyConfirmation;
import de.cayu.cms.core.auth.control.PasskeyOnlySettings;
import de.cayu.cms.core.auth.control.PasskeyService;
import de.cayu.cms.core.auth.control.PasswordLoginService;
import de.cayu.cms.core.auth.control.RoleAugmentor;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.SetupCode;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Invite;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;

/**
 * Signing in with passkeys, here and not at the WebAuthn extension's endpoint (switched off): the session carries the
 * person's session generation, so "sign out everywhere" can end it. Registering a passkey is only possible here, with a
 * valid invitation (or the setup code for the first admin). Without a passkey store (Linux): password + app code instead,
 * set up with an invitation too.
 */
@Path("/api/auth")
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    /** Name in the answers: the login people may sign in with (#33). */
    private static final String OIDC = "oidc";

    /** The passkey could not be confirmed again. */
    private static final String CONFIRM_FAILED = "auth.confirmFailed";

    @Inject
    UserService userService;

    @Inject
    InviteService inviteService;

    @Inject
    OidcSettingsService oidcSettingsService;

    @Inject
    SetupCode setupCode;

    @Inject
    WebAuthnSecurity webAuthnSecurity;

    @Inject
    SecurityIdentity identity;

    @Inject
    PasskeyConfirmation confirmation;

    @Inject
    CayuWebAuthnUserProvider userProvider;

    @Inject
    SessionService sessionService;

    @Inject
    PasskeyService passkeyService;

    @Inject
    PasswordLoginService passwordLoginService;

    @Inject
    PasskeyOnlySettings passkeyOnly;

    @ConfigProperty(name = "cayu.product-name", defaultValue = "CaYu CMS")
    String productName;

    /**
     * Before anyone is signed in: whether the first admin is still to be set up, the name the admin shows ({@code cayu.product-name} — neutral for a
     * demo, the final name in one place), how many days an invitation holds, whether password + code is offered (off: only passkeys) and the name of
     * the login people may sign in with ({@code oidc}, #33; empty without one).
     */
    @GET
    @Path("/status")
    @PermitAll
    public Uni<Map<String, Object>> status() {
        final Uni<Boolean> required = this.userService.setupRequired();
        return required.flatMap(setupRequired -> this.passkeyOnly.enabled().flatMap(only -> this.oidcName().map(oidc -> Map.of("setupRequired",
                setupRequired, "productName", this.productName, "inviteDays", this.inviteService.validityDays(), "passwordSignIn", !only, OIDC, oidc))));
    }

    /** The name of the login set up, or "" without one. */
    private Uni<String> oidcName() {
        final Uni<Optional<OidcSettingsService.Provider>> provider = this.oidcSettingsService.active();
        return provider.map(found -> found.map(OidcSettingsService.Provider::name).orElse(""));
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
        final Uni<Invite> invite = this.inviteService.findUsable(token);
        // the owner connects the login only after a passkey (from "Meine Anmeldung"): not offered here
        return invite
                .onItem().ifNull().failWith(NotFoundException::new)
                .flatMap(found -> this.oidcName().map(oidc -> Map.of("username", found.getUser().getId().toString(), "name", found.getUser().getName(),
                        OIDC, found.getUser().isOwner() ? "" : oidc)));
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
        final JsonObject credential = PasskeyBody.parsed(body, "auth.invalidPasskey");
        final Uni<AppUser> registered = this.passkeyService.addWithInvite(token, credential, context);
        return registered
                .invoke(user -> {
                    if (user.isAdmin()) {
                        this.setupCode.close();
                    }
                    this.sessionService.keep(user.getId(), user.getSessionGeneration(), context);
                })
                .map(ignored -> Response.noContent().build());
    }

    /** Without a passkey: a new secret for the authenticator app of the invited person, with QR code (nothing is stored yet). */
    @GET
    @Path("/invite/{token}/totp")
    @PermitAll
    public Uni<TotpSetupDto> totp(@PathParam("token") final String token) {
        return this.passwordLoginService.totpFor(token);
    }

    /**
     * Without a passkey: login name, password and the app (proved by its code) for the person of a valid invitation. Signs the person in;
     * the answer carries the recovery codes — shown this once.
     */
    @POST
    @Path("/register-password")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, List<String>>> registerPassword(@QueryParam("token") final String token, @NotNull @Valid final PasswordSetupDto dto,
                                                           final RoutingContext context) {
        final Uni<PasswordLoginService.Registered> registered = this.passwordLoginService.register(token, dto);
        return registered
                .invoke(done -> {
                    final AppUser user = done.user();
                    if (user.isAdmin()) {
                        this.setupCode.close();
                    }
                    this.sessionService.keep(user.getId(), user.getSessionGeneration(), context);
                })
                .map(done -> Map.of("recoveryCodes", done.recoveryCodes()));
    }

    /** Signing in with login name, password and the app code (or a recovery code). */
    @POST
    @Path("/password-login")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> passwordLogin(@NotNull @Valid final PasswordSignInDto dto, final RoutingContext context) {
        final String client = context.request().remoteAddress().host();
        final Uni<AppUser> user = this.passwordLoginService.signIn(dto, client);
        return user
                .invoke(found -> this.sessionService.keep(found.getId(), found.getSessionGeneration(), context))
                .map(_ -> Response.noContent().build());
    }

    /** Signing in with a passkey of this device; body = JSON of webauthn.js loginClientSteps(). */
    @POST
    @Path("/login")
    @PermitAll
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> login(final String body, final RoutingContext context) {
        final JsonObject assertion = PasskeyBody.parsed(body, "auth.signInFailed");
        return this.sessionService.signIn(assertion, context).map(_ -> Response.noContent().build());
    }

    @GET
    @Path("/me")
    @Authenticated
    public MeDto me() {
        if (this.identity.getRoles().isEmpty()) {
            // signed in, but the person no longer exists
            throw new NotFoundException();
        }
        // the main role (the owner is an admin as well): what the admin shows and allows
        Role role = Role.EDITOR;
        if (this.identity.hasRole(Role.ADMIN_NAME)) {
            role = Role.ADMIN;
        }
        final boolean owner = this.identity.hasRole(Role.OWNER.name());
        return new MeDto(UserIds.parse(this.identity.getPrincipal().getName()), this.identity.getAttribute(RoleAugmentor.NAME_ATTRIBUTE), role.name(), owner);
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
        final JsonObject assertion = PasskeyBody.parsed(body, CONFIRM_FAILED);
        return this.webAuthnSecurity.login(assertion, context)
                .onFailure().transform(failure -> {
                    Log.infof("passkey confirmation refused: %s", failure.getMessage());
                    return ApiErrors.badRequest(CONFIRM_FAILED);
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

    /** Confirming with the app code (or a recovery code) instead of a passkey; holds 15 minutes in this browser, like a passkey. */
    @POST
    @Path("/confirm-code")
    @Authenticated
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> confirmWithCode(@NotNull @Valid final CodeDto dto, final RoutingContext context) {
        final UUID me = UserIds.parse(this.identity.getPrincipal().getName());
        if (me == null) {
            throw new NotFoundException();
        }
        final String client = context.request().remoteAddress().host();
        final Uni<Void> confirmed = this.passwordLoginService.confirm(me, dto.code(), client);
        return confirmed
                .invoke(_ -> this.confirmation.confirm(me, context))
                .map(_ -> Response.noContent().build());
    }

    @POST
    @Path("/logout")
    @PermitAll
    public Response logout(final RoutingContext context) {
        if (!this.identity.isAnonymous()) {
            this.sessionService.signOut(this.identity.getPrincipal().getName());
        }
        this.confirmation.forget(context);
        this.webAuthnSecurity.logout(context);
        return Response.noContent().build();
    }
}
