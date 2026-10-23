package de.cayu.cms.core.media.boundary;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.media.control.MediaStorage;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import de.cayu.cms.core.auth.entity.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/**
 * Media library. Upload as multipart field {@code file}. Access control follows with the login (phase 3).
 */
@Path("/api/admin/media")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class MediaAdminResource {

    @Inject
    MediaService mediaService;

    @Inject
    MediaStorage mediaStorage;

    @GET
    public Uni<List<MediaDto>> getAll() {
        return this.mediaService.findAll();
    }

    @GET
    @Path("/{id}")
    public Uni<MediaDto> getById(@PathParam("id") final UUID id) {
        return this.mediaService.findById(id);
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Uni<Response> upload(@RestForm("file") final FileUpload file) {
        if (file == null) {
            throw ApiErrors.badRequest("media.noFile");
        }
        final byte[] bytes;
        try {
            if (Files.size(file.uploadedFile()) > MediaProcessor.MAX_BYTES) {
                throw ApiErrors.badRequest("media.tooLarge");
            }
            bytes = Files.readAllBytes(file.uploadedFile());
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        return this.mediaService.upload(bytes, file.fileName())
                .map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<MediaDto> update(@PathParam("id") final UUID id, @NotNull @Valid final MediaUpdateDto dto) {
        return this.mediaService.update(id, dto);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        return this.mediaService.delete(id)
                .call(() -> this.mediaService.deleteFiles(id))
                .map(ignored -> Response.noContent().build());
    }

    /** File for the admin (thumbnails, preview): the variant of width {@code w} if there is one, else the original. */
    @GET
    @Path("/{id}/file")
    @Produces(MediaType.WILDCARD)
    public Uni<Response> file(@PathParam("id") final UUID id, @QueryParam("w") final Integer width) {
        return this.mediaService.findById(id)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(media -> this.mediaStorage.read(id, width)
                        .map(bytes -> Response.ok(bytes, media.mimeType())
                                .header("Content-Disposition", "inline")
                                .header("Cache-Control", "private, max-age=3600")
                                .build())
                        .orElseThrow(NotFoundException::new));
    }
}
