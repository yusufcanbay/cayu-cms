package de.cayu.cms.core.country.boundary;

import java.util.List;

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
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * The country of the website: chosen from all countries with what CaYu suggests, changed where it does not fit. Every
 * change makes the website anew — phone links, addresses, dates and times and the time zone of its day follow the country.
 */
@Path("/api/admin/settings/country")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class CountryAdminResource {

    @Inject
    CountryService countryService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<CountryDto> get() {
        return this.countryService.current();
    }

    @PUT
    public Uni<CountryDto> save(@NotNull @Valid final CountryDto dto) {
        return this.countryService.save(dto).call(this.siteGenerator::generate);
    }

    /** Every country for the choice, with what CaYu suggests (null where it has nothing). */
    @GET
    @Path("/choices")
    public List<CountryService.Choice> choices() {
        return this.countryService.choices();
    }

    /** Every time zone to choose from — those of the chosen country come with the choices. */
    @GET
    @Path("/time-zones")
    public CountryService.TimeZones timeZones() {
        return this.countryService.timeZones();
    }
}
