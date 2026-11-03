package de.cayu.cms.core.navigation.boundary;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * Main menu and footer menu, saved as a whole. Every change rebuilds the website.
 * Access control follows with the login (phase 3).
 */
@Path("/api/admin/menus/{menu}")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class MenuAdminResource {

    @Inject
    MenuService menuService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<List<MenuItemDto>> get(@PathParam("menu") final Menu menu) {
        return this.menuService.find(menu);
    }

    @PUT
    public Uni<List<MenuItemDto>> replace(@PathParam("menu") final Menu menu,
                                          @NotNull final List<@NotNull @Valid MenuItemDto> items) {
        return this.menuService.replace(menu, items).call(this.siteGenerator::generate);
    }
}
