package de.cayu.cms.core.setting.boundary;

import java.util.List;
import java.util.Map;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.publish.control.ThemeRegistry;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Site settings. Every change rebuilds the website. Access control follows with the login (phase 3).
 */
@Path("/api/admin/settings")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class SettingsAdminResource {

    @Inject
    ThemeRegistry themeRegistry;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    @Path("/site")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<SiteSettingsDto> getSite() {
        return this.siteSettingsService.getSite();
    }

    @PUT
    @Path("/site")
    public Uni<SiteSettingsDto> saveSite(@NotNull @Valid final SiteSettingsDto dto) {
        return this.siteSettingsService.saveSite(dto).call(this.siteGenerator::generate);
    }

    @GET
    @Path("/design")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<DesignDto> getDesign() {
        return this.siteSettingsService.getDesign();
    }

    @PUT
    @Path("/design")
    public Uni<DesignDto> saveDesign(@NotNull @Valid final DesignDto dto) {
        return this.siteSettingsService.saveDesign(dto).call(this.siteGenerator::generate);
    }

    /** Themes that come with CaYu, the default first. */
    @GET
    @Path("/design/themes")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public List<String> getThemes() {
        return this.themeRegistry.ids();
    }

    /** Keys of the checked colour palettes, in display order. */
    @GET
    @Path("/design/colors")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public List<String> getColors() {
        return this.siteSettingsService.paletteKeys();
    }

    /** Languages that can be switched on, and those with an easy-language variant. */
    @GET
    @Path("/languages")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Map<String, List<String>> getLanguages() {
        return Map.of("supported", Languages.SUPPORTED, "easySupported", Languages.EASY_SUPPORTED);
    }

    @GET
    @Path("/home-page")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<HomePageDto> getHomePage() {
        return this.siteSettingsService.getHomePage();
    }

    @PUT
    @Path("/home-page")
    public Uni<HomePageDto> saveHomePage(@NotNull final HomePageDto dto) {
        return this.siteSettingsService.saveHomePage(dto).call(this.siteGenerator::generate);
    }
}
