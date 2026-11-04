package de.cayu.cms.core.country.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.country.control.BuiltInCountries;
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * The country of the website: edited in a form, taken from one that comes with CaYu, or passed on as a file (download,
 * upload). Every change makes the website anew — phone links and addresses follow the country.
 */
@Path("/api/admin/settings/country")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class CountryAdminResource {

    @Inject
    CountryService countryService;

    @Inject
    BuiltInCountries builtInCountries;

    @Inject
    SiteGenerator siteGenerator;

    /** A country that comes with CaYu, for the choice. */
    public record BuiltInDto(String code, Map<String, String> name) {
    }

    @GET
    public Uni<CountryDto> get() {
        return this.countryService.current();
    }

    @PUT
    public Uni<CountryDto> save(@NotNull @Valid final CountryDto dto) {
        return this.countryService.save(dto).call(this.siteGenerator::generate);
    }

    @GET
    @Path("/built-in")
    public List<BuiltInDto> builtIn() {
        return this.builtInCountries.all().values().stream().map(country -> new BuiltInDto(country.code(), country.name())).toList();
    }

    @PUT
    @Path("/built-in/{code}")
    public Uni<CountryDto> takeBuiltIn(@PathParam("code") final String code) {
        return this.countryService.takeBuiltIn(code).call(this.siteGenerator::generate);
    }

    /** The country as a file ({@code cayu-country-de.json}) — to pass on, or to start another country from. */
    @GET
    @Path("/file")
    public Uni<Response> download() {
        final Uni<ObjectNode> file = this.countryService.file();
        return file.map(content -> Response.ok(content)
                .header("Content-Disposition", "attachment; filename=\"cayu-country-" + content.path("code").asText().toLowerCase(Locale.ROOT) + ".json\"")
                .build());
    }

    /** A country file: checked like the form, a mistake names the field. */
    @POST
    @Path("/file")
    public Uni<CountryDto> upload(@NotNull final JsonNode file) {
        return this.countryService.upload(file).call(this.siteGenerator::generate);
    }
}
