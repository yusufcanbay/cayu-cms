package de.cayu.cms.core.media.boundary;

import java.util.List;
import java.util.UUID;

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
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;

import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.area.control.ChangeableMedia;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Uninterrupted;
import de.cayu.cms.core.media.control.FileKind;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.review.control.ReviewService;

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

    @Inject
    AreaService areaService;

    @Inject
    ReviewService reviewService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<MediaDto>> getAll() {
        return this.mediaService.findAll();
    }

    /** Which files the person asking may change and delete: all, or only their own uploads (people with areas). */
    @GET
    @Path("/changeable")
    public Uni<ChangeableMedia> changeable() {
        return this.areaService.changeableMedia(this.identity);
    }

    @GET
    @Path("/{id}")
    public Uni<MediaDto> getById(@PathParam("id") final UUID id) {
        return this.mediaService.findById(id);
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Uni<Response> upload(@RestForm("file") final FileUpload file, @RestForm("raster") final FileUpload raster) {
        if (file == null) {
            throw ApiErrors.badRequest("media.noFile");
        }
        // an SVG comes with the picture the browser drew of it — the server draws no SVG itself
        final java.nio.file.Path picture = raster == null ? null : raster.uploadedFile();
        return this.mediaService.upload(file.uploadedFile(), picture, file.fileName())
                // who uploaded it: people with areas change and delete only their own
                .call(created -> this.areaService.uploaded(this.identity, created.id()))
                .map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    /** Description and file name: on the website at once if it shows the medium — then with the four-eyes principle only for reviewers. */
    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<MediaDto> update(@PathParam("id") final UUID id, @NotNull @Valid final MediaUpdateDto dto) {
        final Uni<Void> own = this.areaService.requireOwnMedia(this.identity, id);
        return own.flatMap(_ -> this.mediaService.isOnline(id)).flatMap(online -> {
            if (!online) {
                return this.mediaService.update(id, dto);
            }
            return this.updateOnline(id, dto);
        });
    }

    private Uni<MediaDto> updateOnline(final UUID id, final MediaUpdateDto dto) {
        final Uni<Void> allowed = this.reviewService.requireMayChangeLive(this.identity);
        return allowed.flatMap(_ -> this.mediaService.update(id, dto)).call(this.siteGenerator::generate);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> own = this.areaService.requireOwnMedia(this.identity, id);
        return own
                .flatMap(_ -> this.mediaService.delete(id))
                .call(() -> this.mediaService.deleteFiles(id))
                .map(ignored -> Response.noContent().build());
    }

    /** File for the admin (thumbnails, preview): the variant of width {@code w} if there is one, else the original. */
    @GET
    @Path("/{id}/file")
    @Produces(MediaType.WILDCARD)
    public Uni<Response> file(@PathParam("id") final UUID id, @QueryParam("w") final Integer width) {
        // thumbnails: the browser drops them when the list changes
        final Uni<MediaDto> lookup = this.mediaService.findById(id);
        final Uni<MediaDto> found = Uninterrupted.of(lookup);
        return found
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(media -> this.mediaStorage.file(id, width)
                        .map(stored -> Response.ok(stored.toFile(), this.typeOf(media, id, stored))
                                .header("Content-Disposition", "inline")
                                .header("Cache-Control", "private, max-age=3600")
                                .build())
                        .orElseThrow(NotFoundException::new));
    }

    /** The type of the file sent: the medium's — but a version of a drawing (SVG) is the PNG the browser drew of it. */
    private String typeOf(final MediaDto media, final UUID id, final java.nio.file.Path stored) {
        final boolean version = !stored.getFileName().toString().equals(id.toString());
        if (version && FileKind.SVG.mimeType().equals(media.mimeType())) {
            return FileKind.PNG.mimeType();
        }
        return media.mimeType();
    }
}
