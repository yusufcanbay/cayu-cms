package de.cayu.cms.core.address.boundary;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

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

import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.review.control.ReviewService;

/**
 * The addresses of the website, edited in the contact box that shows one (they are content, so editors too). Every change rebuilds the website: an
 * address applies at once wherever it is shown, like the name of the website — so with the four-eyes principle only reviewers change one that shows on
 * the website.
 */
@Path("/api/admin/addresses")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AddressAdminResource {

    @Inject
    AddressService addressService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    AreaService areaService;

    @Inject
    ReviewService reviewService;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<AddressDto>> getAll() {
        return this.addressService.findAll();
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final AddressDto dto) {
        final Uni<Void> allowed = this.requireAllowed(this.addressService::newOneIsOnline);
        return allowed.flatMap(_ -> this.addressService.create(dto))
                .call(this.siteGenerator::generate)
                .map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @PUT
    @Path("/{id}")
    public Uni<AddressDto> update(@PathParam("id") final UUID id, @NotNull @Valid final AddressDto dto) {
        final Uni<Void> allowed = this.requireAllowed(() -> this.addressService.isOnline(id));
        return allowed.flatMap(_ -> this.addressService.update(id, dto)).call(this.siteGenerator::generate);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> allowed = this.requireAllowed(() -> this.addressService.isOnline(id));
        return allowed.flatMap(_ -> this.addressService.delete(id))
                .call(this.siteGenerator::generate)
                .map(ignored -> Response.noContent().build());
    }

    /** The addresses are the whole website's: not for people with areas. One on the website: with the four-eyes principle only for reviewers. */
    private Uni<Void> requireAllowed(final Supplier<Uni<Boolean>> online) {
        final Uni<Void> whole = this.areaService.requireWhole(this.identity);
        return whole.flatMap(_ -> online.get()).flatMap(shown -> {
            if (!shown) {
                return Uni.createFrom().voidItem();
            }
            return this.reviewService.requireMayChangeLive(this.identity);
        });
    }
}
