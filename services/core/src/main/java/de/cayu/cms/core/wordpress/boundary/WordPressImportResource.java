package de.cayu.cms.core.wordpress.boundary;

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

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.wordpress.control.WordPressImportService;

/**
 * Moving over from WordPress: the export file (Tools → Export, an XML file) becomes drafts. Admins only.
 */
@Path("/api/admin/import/wordpress")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class WordPressImportResource {

    @Inject
    WordPressImportService importService;

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Uni<ImportReportDto> importExport(@RestForm("file") final FileUpload file) {
        if (file == null) {
            throw ApiErrors.badRequest("import.noFile");
        }
        return this.importService.importFile(file.uploadedFile());
    }
}
