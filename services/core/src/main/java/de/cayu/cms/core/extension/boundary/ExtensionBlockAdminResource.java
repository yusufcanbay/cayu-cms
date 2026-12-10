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
import de.cayu.cms.core.extension.control.ExtensionBlocks;

/** The blocks programs next to CaYu bring for the pages, for the editor — none while the frame for other programs is off. */
@Path("/api/admin/extension-blocks")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
public class ExtensionBlockAdminResource {

    @Inject
    ExtensionBlocks extensionBlocks;

    @GET
    public Uni<List<ExtensionBlocks.Block>> list() {
        return this.extensionBlocks.blocks();
    }
}
