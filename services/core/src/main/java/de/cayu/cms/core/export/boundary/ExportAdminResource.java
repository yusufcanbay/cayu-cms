package de.cayu.cms.core.export.boundary;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.export.control.ExportService;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * Download of all content as a ZIP (see {@link ExportService}). Admins only.
 */
@Path("/api/admin/export")
@RolesAllowed(Role.ADMIN_NAME)
public class ExportAdminResource {

    @Inject
    ExportService exportService;

    @Inject
    SiteClock siteClock;

    /** {@code revisions}: with the earlier versions of the pages — for an own backup, not for a file given to others. */
    @GET
    @Confirmed
    @Produces("application/zip")
    public Uni<Response> download(@QueryParam("revisions") final boolean revisions) {
        // the day of the website in the name of the file, as people there see it
        final String name = "cayu-export-" + this.siteClock.today() + ".zip";
        return this.exportService.export(revisions).map(file -> {
            try {
                // the temporary file goes away once it is sent
                final InputStream in = Files.newInputStream(file, StandardOpenOption.DELETE_ON_CLOSE);
                return Response.ok(in, "application/zip")
                        .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                        .header("Cache-Control", "no-store")
                        .build();
            } catch (final IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }
}
