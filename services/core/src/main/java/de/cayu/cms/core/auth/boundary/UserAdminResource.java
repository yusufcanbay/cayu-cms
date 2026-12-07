package de.cayu.cms.core.auth.boundary;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.PasskeyService;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.Role;

/**
 * People who may sign in, with invitation links and their devices. Admins only; every change needs a fresh passkey
 * confirmation.
 */
@Path("/api/admin/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class UserAdminResource {

    /** The code of an invitation in the answer (the admin passes the link on). */
    private static final String INVITE_TOKEN = "inviteToken";

    @Inject
    UserService userService;

    @Inject
    PasskeyService passkeyService;

    @Inject
    SessionService sessionService;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<UserDto>> getAll() {
        return this.userService.findAll(this.me());
    }

    /** New person; the invitation token is returned only here, once. */
    @POST
    @Confirmed
    public Uni<Response> create(@NotNull @Valid final UserCreateDto dto) {
        return this.userService.create(dto, this.me())
                .map(invited -> Response.status(Response.Status.CREATED)
                        .entity(Map.of("user", invited.user(), INVITE_TOKEN, invited.inviteToken())).build());
    }

    @POST
    @Confirmed
    @Path("/{id}/invite")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, String>> invite(@PathParam("id") final UUID id) {
        return this.userService.invite(id, this.me()).map(token -> Map.of(INVITE_TOKEN, token));
    }

    /** The owner hands over to another admin (only the owner may). */
    @POST
    @Confirmed
    @Path("/{id}/owner")
    @Consumes(MediaType.WILDCARD)
    public Uni<Response> handOverOwner(@PathParam("id") final UUID id) {
        return this.userService.handOverOwner(id, this.me()).map(_ -> Response.noContent().build());
    }

    @PUT
    @Confirmed
    @Path("/{id}")
    public Uni<UserDto> update(@PathParam("id") final UUID id, @NotNull @Valid final UserCreateDto dto) {
        return this.userService.update(id, dto, this.me());
    }

    /** The areas of a person of the editorial team (ticket #34): only these pages and their sub-pages; none = the whole website. */
    @PUT
    @Confirmed
    @Path("/{id}/areas")
    public Uni<UserDto> setAreas(@PathParam("id") final UUID id, @NotNull @Valid final AreasDto dto) {
        return this.userService.setAreas(id, dto.pages(), this.me());
    }

    @DELETE
    @Confirmed
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        return this.userService.delete(id, this.me()).map(ignored -> Response.noContent().build());
    }

    @GET
    @Path("/{id}/passkeys")
    public Uni<List<PasskeyDto>> getPasskeys(@PathParam("id") final UUID id) {
        return this.passkeyService.list(id);
    }

    /** E.g. a lost phone: that device cannot sign in any more. */
    @DELETE
    @Confirmed
    @Path("/{id}/passkeys/{credentialId}")
    public Uni<Response> removePasskey(@PathParam("id") final UUID id, @PathParam("credentialId") final String credentialId,
                                       final RoutingContext context) {
        final UUID me = this.me();
        return this.passkeyService.remove(id, credentialId, me)
                // the person's sessions end; an admin removing a device of their own stays signed in here
                .invoke(generation -> {
                    if (id.equals(me)) {
                        this.sessionService.keep(me, generation, context);
                    }
                })
                .map(_ -> Response.noContent().build());
    }

    private UUID me() {
        return UserIds.parse(this.identity.getPrincipal().getName());
    }
}
