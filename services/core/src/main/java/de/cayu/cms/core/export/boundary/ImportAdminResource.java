package de.cayu.cms.core.export.boundary;

import java.util.Optional;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.export.control.ImportArchive;
import de.cayu.cms.core.export.control.ImportService;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.version.control.ParkedSite;

/**
 * An export brought back (see {@link ImportService}): replaces the website — protected like the export itself, admins only with a fresh passkey.
 */
@Path("/api/admin/import/cayu")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class ImportAdminResource {

    @Inject
    ImportService importService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    ParkedSite parkedSite;

    @POST
    @Confirmed
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Uni<ImportService.Report> importExport(@RestForm("file") final FileUpload file) {
        if (file == null) {
            throw ApiErrors.badRequest(ImportArchive.BAD_FILE);
        }
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked
                .invoke(found -> {
                    // the export kept for the website online would no longer fit the website it comes back to
                    if (found.isPresent()) {
                        throw ApiErrors.conflict("version.started");
                    }
                })
                .chain(() -> this.importService.importFile(file.uploadedFile()))
                .call(this.siteGenerator::generate);
    }
}
