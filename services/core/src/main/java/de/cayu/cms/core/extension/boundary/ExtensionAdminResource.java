package de.cayu.cms.core.extension.boundary;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.extension.control.Extensions;

/** The entries of other programs next to CaYu for the side bar of the admin — for admins: such a program is run by them. */
@Path("/api/admin/extensions")
@RolesAllowed(Role.ADMIN_NAME)
@Produces(MediaType.APPLICATION_JSON)
public class ExtensionAdminResource {

    @Inject
    Extensions extensions;

    @GET
    public Uni<List<Extensions.Entry>> list() {
        return this.extensions.shown();
    }
}
