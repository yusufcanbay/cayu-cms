package de.cayu.cms.core.component.boundary;

import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.auth.entity.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;
import java.util.Map;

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

    /** The icons components may show: name → inner SVG (drawn by the admin in its icon choice). */
    @GET
    @Path("/icons")
    public Map<String, String> icons() {
        return SiteIcons.all();
    }
}
