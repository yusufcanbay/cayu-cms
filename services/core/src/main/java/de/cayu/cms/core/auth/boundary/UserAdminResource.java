package de.cayu.cms.core.auth.boundary;

import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import de.cayu.cms.core.auth.control.AdminChange;
import de.cayu.cms.core.auth.control.AdminChangeMail;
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

    public record MailDto(String address) {
    }

    public record ReviewerDto(Boolean reviewer) {

        /** Left out: no reviewer — Jackson 3 refuses a missing primitive, so this is a wrapper, never null after this. */
        public ReviewerDto {
            reviewer = Boolean.TRUE.equals(reviewer);
        }
    }

    @Inject
    UserService userService;

    @Inject
    PasskeyService passkeyService;

    @Inject
    SessionService sessionService;

    @Inject
    SecurityIdentity identity;

    @Inject
    AdminChangeMail adminChangeMail;

    @GET
    public Uni<List<UserDto>> getAll() {
        return this.userService.findAll(this.me());
    }

    /** New person; the invitation token is returned only here, once. */
    @POST
    @Confirmed
    public Uni<Response> create(@NotNull @Valid final UserCreateDto dto) {
        final UUID me = this.me();
        return this.userService.create(dto, me)
                // after the transaction: the warning address hears only of what is saved
                .call(invited -> this.mailIf(invited.user().role() == Role.ADMIN, AdminChange.Kind.BECAME_ADMIN, invited.user().name(), me))
                .map(invited -> Response.status(Response.Status.CREATED)
                        .entity(Map.of("user", invited.user(), INVITE_TOKEN, invited.inviteToken())).build());
    }

    @POST
    @Confirmed
    @Path("/{id}/invite")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, String>> invite(@PathParam("id") final UUID id) {
        final UUID me = this.me();
        return this.userService.invite(id, me)
                .call(invitation -> this.adminChangeMail.send(invitation.change(), me))
                .map(invitation -> Map.of(INVITE_TOKEN, invitation.inviteToken()));
    }

    /** The open invitation withdrawn (ticket #3) — the link no longer works; the person stays. */
    @DELETE
    @Confirmed
    @Path("/{id}/invite")
    public Uni<UserDto> withdrawInvite(@PathParam("id") final UUID id) {
        return this.userService.withdrawInvite(id, this.me());
    }

    /** The owner hands over to another admin (only the owner may). */
    @POST
    @Confirmed
    @Path("/{id}/owner")
    @Consumes(MediaType.WILDCARD)
    public Uni<Response> handOverOwner(@PathParam("id") final UUID id) {
        final UUID me = this.me();
        return this.userService.handOverOwner(id, me)
                .call(change -> this.adminChangeMail.send(Optional.of(change), me))
                .map(_ -> Response.noContent().build());
    }

    @PUT
    @Confirmed
    @Path("/{id}")
    public Uni<UserDto> update(@PathParam("id") final UUID id, @NotNull @Valid final UserCreateDto dto) {
        final UUID me = this.me();
        return this.userService.update(id, dto, me)
                .call(updated -> this.adminChangeMail.send(updated.change(), me))
                .map(UserService.Updated::user);
    }

    /** The areas of a person of the editorial team (ticket #34): only these pages and their sub-pages; none = the whole website. */
    @PUT
    @Confirmed
    @Path("/{id}/areas")
    public Uni<UserDto> setAreas(@PathParam("id") final UUID id, @NotNull @Valid final AreasDto dto) {
        return this.userService.setAreas(id, dto.pages(), this.me());
    }

    /** The categories of dates of a person of the editorial team (ticket #32): only these dates; none = all dates. */
    @PUT
    @Confirmed
    @Path("/{id}/event-categories")
    public Uni<UserDto> setEventCategories(@PathParam("id") final UUID id, @NotNull @Valid final EventCategoriesDto dto) {
        return this.userService.setEventCategories(id, dto.categories(), this.me());
    }

    /** Their own mail address for the mails of the review (ticket #8); empty: none. */
    @PUT
    @Confirmed
    @Path("/{id}/mail")
    public Uni<UserDto> setMail(@PathParam("id") final UUID id, @NotNull final MailDto dto) {
        return this.userService.setMail(id, dto.address(), this.me());
    }

    /** Whether a person of the editorial team may review (ticket #8). */
    @PUT
    @Confirmed
    @Path("/{id}/reviewer")
    public Uni<UserDto> setReviewer(@PathParam("id") final UUID id, @NotNull final ReviewerDto dto) {
        return this.userService.setReviewer(id, dto.reviewer(), this.me());
    }

    @DELETE
    @Confirmed
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final UUID me = this.me();
        return this.userService.delete(id, me)
                .call(change -> this.adminChangeMail.send(change, me))
                .map(_ -> Response.noContent().build());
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

    private Uni<Void> mailIf(final boolean admin, final AdminChange.Kind kind, final String name, final UUID me) {
        if (!admin) {
            return Uni.createFrom().voidItem();
        }
        return this.adminChangeMail.send(Optional.of(new AdminChange(kind, name)), me);
    }

    private UUID me() {
        return UserIds.parse(this.identity.getPrincipal().getName());
    }
}
