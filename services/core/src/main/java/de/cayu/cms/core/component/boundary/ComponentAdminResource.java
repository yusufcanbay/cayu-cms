package de.cayu.cms.core.component.boundary;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.SiteIcons;

/**
 * Component schemas for the editor (which fields, which options). Access control follows with the login (phase 3).
 */
@Path("/api/admin/components")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class ComponentAdminResource {

    @Inject
    ComponentRegistry componentRegistry;

    @GET
    public List<ComponentSchema> getAll() {
        return List.copyOf(this.componentRegistry.all());
    }

    /** The components of the footer (ticket #45) — only admins edit the footer. */
    @GET
    @Path("/footer")
    @RolesAllowed(Role.ADMIN_NAME)
    public List<ComponentSchema> getFooter() {
        return List.copyOf(this.componentRegistry.allOfFooter());
    }

    /** The icons components may show: {@code {"groups": {"general": [names], …}, "icons": {name: inner SVG}}}. */
    @GET
    @Path("/icons")
    public SiteIcons.IconSet icons() {
        return SiteIcons.all();
    }
}
