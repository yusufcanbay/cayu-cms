package de.cayu.cms.core.sitetemplate.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.publish.control.PreviewAssets;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.publish.control.SiteRenderer;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.sitetemplate.control.SiteTemplateExport;
import de.cayu.cms.core.sitetemplate.control.SiteTemplatePreview;
import de.cayu.cms.core.sitetemplate.control.SiteTemplateService;
import de.cayu.cms.core.sitetemplate.control.SiteTemplates;
import de.cayu.cms.core.sitetemplate.control.TemplateArchive;
import de.cayu.cms.core.sitetemplate.control.TemplateEditing;
import de.cayu.cms.core.sitetemplate.control.TemplateJson;
import de.cayu.cms.core.sitetemplate.control.TemplatePhotos;

/**
 * Whole websites to start from — the built-in ones and the website saved as a template; shown before, applied while
 * the website is still empty. Admins only.
 */
@Path("/api/admin/site-templates")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class SiteTemplateAdminResource {

    private static final String KEY = "{key: [a-z0-9-]{1,40}}";
    private static final String CACHE_CONTROL = "Cache-Control";
    /** The stylesheet of the preview made from the template's design (theme.css: its theme). */
    private static final String DESIGN_CSS = "design.css";

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    SiteTemplateService siteTemplateService;

    @Inject
    SiteTemplateExport siteTemplateExport;

    @Inject
    SiteTemplatePreview siteTemplatePreview;

    @Inject
    SiteRenderer siteRenderer;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    SiteLaunch siteLaunch;

    @Inject
    AuditService auditService;

    @Inject
    CurrentTemplate currentTemplate;

    @Inject
    TemplateEditing templateEditing;

    @Inject
    TemplateArchive templateArchive;

    /** A template on its tile: own ones bring their name and description (the built-in ones are in the admin's texts). */
    public record TemplateDto(String key, boolean own, String name, String description, boolean photo) {
    }

    /**
     * The templates, whether one can still be applied (no page yet) and {@code current}: the own template the website
     * belongs to (saved as it or made from it; null if none) — saving again can bring that one up to date.
     */
    @GET
    public Uni<Map<String, Object>> list() {
        final List<TemplateDto> templates = this.siteTemplates.all().entrySet().stream()
                .map(entry -> this.toDto(entry.getKey(), entry.getValue()))
                .toList();
        final Uni<Optional<String>> current = this.currentTemplate.find();
        return current.flatMap(key -> this.siteTemplateService.available().map(available -> {
            final Map<String, Object> result = new LinkedHashMap<>();
            result.put("available", available);
            result.put("current", key.orElse(null));
            result.put("templates", templates);
            return result;
        }));
    }

    /** Saves the website — as it is now in the editor — as an own template. */
    @POST
    public Uni<TemplateDto> save(@NotNull @Valid final TemplateSaveDto dto) {
        final Uni<String> saved = this.siteTemplateExport.save(dto.name(), dto.description());
        return saved
                .call(key -> this.auditService.record(AuditAction.CREATED, AuditEntity.SITE_TEMPLATE, key, dto.name().strip()))
                .map(this::savedDto);
    }

    /** Brings an own template up to date with the website as it is now (also its name and description). */
    @PUT
    @Path("/" + KEY)
    public Uni<TemplateDto> update(@PathParam("key") final String key, @NotNull @Valid final TemplateSaveDto dto) {
        if (!this.siteTemplates.isOwn(key) || this.siteTemplates.find(key).isEmpty()) {
            throw new NotFoundException();
        }
        final Uni<String> updated = this.siteTemplateExport.update(key, dto.name(), dto.description());
        return updated
                .invoke(this.siteTemplatePreview::forget)
                .call(ignored -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_TEMPLATE, key, dto.name().strip()))
                .map(this::savedDto);
    }

    /**
     * The template as a ZIP to take to another CaYu. {@code name}/{@code description}: what the admin calls a built-in
     * one (an own one has its own).
     */
    @GET
    @Path("/" + KEY + "/download")
    @Produces("application/zip")
    public Uni<Response> download(@PathParam("key") final String key, @QueryParam("name") final String name,
                                  @QueryParam("description") final String description) {
        if (this.siteTemplates.find(key).isEmpty()) {
            throw new NotFoundException();
        }
        final Uni<TemplateArchive.Archive> written = Uni.createFrom().item(() -> this.templateArchive.write(key, name, description))
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
        return written.map(this::sent);
    }

    /** A template from a ZIP (made by "download") into the collection — checked like everything typed and uploaded. */
    @POST
    @Path("/import")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Uni<TemplateDto> upload(@RestForm("file") final FileUpload file) {
        if (file == null) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        final Context context = Vertx.currentContext();
        final Uni<String> read = Uni.createFrom().item(() -> this.templateArchive.read(file.uploadedFile()))
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                .emitOn(runnable -> context.runOnContext(ignored -> runnable.run()));
        return read
                .call(key -> this.auditService.record(AuditAction.CREATED, AuditEntity.SITE_TEMPLATE, key,
                        this.siteTemplates.find(key).map(found -> found.path(TemplateJson.NAME).asText()).orElse(key)))
                .map(this::savedDto);
    }

    /** Removes an own template (those that come with CaYu stay). */
    @DELETE
    @Path("/" + KEY)
    public Uni<Void> delete(@PathParam("key") final String key) {
        final String name = this.siteTemplates.find(key).filter(_ -> this.siteTemplates.isOwn(key))
                .map(found -> found.path(TemplateJson.NAME).asText()).orElseThrow(NotFoundException::new);
        final Context context = Vertx.currentContext();
        final Uni<Boolean> deleted = Uni.createFrom().item(() -> this.siteTemplates.delete(key))
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                .emitOn(runnable -> context.runOnContext(ignored -> runnable.run()));
        return deleted
                .invoke(ignored -> this.siteTemplatePreview.forget(key))
                .invoke(ignored -> Log.infof("site template %s deleted", key))
                .call(ignored -> this.auditService.record(AuditAction.DELETED, AuditEntity.SITE_TEMPLATE, key, name))
                .replaceWithVoid();
    }

    /** The photo shown on a template's tile. */
    @GET
    @Path("/" + KEY + "/photo")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    public Response photo(@PathParam("key") final String key) {
        final String file = this.siteTemplates.find(key).map(template -> template.path(TemplateJson.PHOTO).asText(""))
                .filter(name -> !name.isEmpty()).orElseThrow(NotFoundException::new);
        final String type = TemplatePhotos.mimeType(file);
        final byte[] bytes = this.siteTemplates.bytes(key, file);
        return Response.ok(bytes, type).header(CACHE_CONTROL, "private, max-age=86400").build();
    }

    /** The pages of the preview, in the order of the template. */
    @GET
    @Path("/" + KEY + "/preview/pages")
    public Uni<List<SiteTemplatePreview.Page>> previewPages(@PathParam("key") final String key) {
        return this.siteTemplatePreview.pages(key);
    }

    /** One page of the template as the website would show it ({@code path} = its address there, e.g. {@code /team/}). */
    @GET
    @Path("/" + KEY + "/preview")
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> preview(@PathParam("key") final String key, @QueryParam("path") final String path) {
        final String base = "/api/admin/site-templates/" + key + "/preview/";
        final Uni<Optional<String>> page = this.siteTemplatePreview.render(key, path == null ? "/" : path, base);
        return page.map(found -> found.orElseThrow(NotFoundException::new));
    }

    /** Stylesheets of the preview: the template's design and theme, tokens and fonts. */
    @GET
    @Path("/" + KEY + "/preview/assets/{path: .+}")
    @Produces({"text/css", "font/woff2", "text/javascript"})
    public Response previewAsset(@PathParam("key") final String key, @PathParam("path") final String path) {
        if (DESIGN_CSS.equals(path) || "theme.css".equals(path)) {
            final DesignDto design = this.siteTemplatePreview.design(key).orElseThrow(NotFoundException::new);
            final Object css = DESIGN_CSS.equals(path) ? this.siteRenderer.designCss(design) : this.siteRenderer.themeCss(design.theme());
            return Response.ok(css, PreviewAssets.css()).build();
        }
        return PreviewAssets.asset(path);
    }

    /** A photo of the preview — {@code media/<key in the template>/<any name>}, as the renderer writes it. */
    @GET
    @Path("/" + KEY + "/preview/media/{media: [a-z0-9-]{1,40}}/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    public Response previewMedia(@PathParam("key") final String key, @PathParam("media") final String media) {
        final SiteTemplatePreview.Photo photo = this.siteTemplatePreview.photo(key, media).orElseThrow(NotFoundException::new);
        return Response.ok(photo.bytes(), photo.mimeType()).header(CACHE_CONTROL, "private, max-age=3600").build();
    }

    /** Builds the website from the template — only while it has no page yet. */
    @POST
    @Path("/" + KEY + "/apply")
    public Uni<SiteTemplateService.Applied> apply(@PathParam("key") final String key, @NotNull @Valid final SiteBasicsDto basics) {
        return this.siteTemplateService.apply(key, basics).call(this.siteGenerator::generate);
    }

    /**
     * Opens a template to work on it: the website is kept first (its own template brought up to date, or a new one),
     * then becomes the template with its example basics.
     */
    @POST
    @Path("/" + KEY + "/edit")
    public Uni<TemplateEditing.Opened> edit(@PathParam("key") final String key, @NotNull @Valid final OpenTemplateDto dto) {
        return this.templateEditing.open(key, dto.backupName()).call(this.siteGenerator::generate);
    }

    /** A website from a template that is not online yet: its legal pages and whether they are filled in. */
    @GET
    @Path("/launch")
    public Uni<SiteLaunch.Status> launchStatus() {
        return this.siteLaunch.status();
    }

    /**
     * Puts the website online — every complete page — once legal notice and privacy policy are filled in and the person
     * confirmed being responsible for them.
     */
    @POST
    @Path("/launch")
    public Uni<Map<String, Integer>> launch(@NotNull final LaunchDto launch) {
        if (!launch.legalConfirmed()) {
            throw ApiErrors.badRequest("siteTemplate.legalNotConfirmed");
        }
        return this.siteLaunch.launch().call(this.siteGenerator::generate).map(published -> Map.of("published", published));
    }

    /** The temporary ZIP goes away once it is sent. */
    private Response sent(final TemplateArchive.Archive archive) {
        try {
            final InputStream in = Files.newInputStream(archive.file(), StandardOpenOption.DELETE_ON_CLOSE);
            return Response.ok(in, "application/zip")
                    .header("Content-Disposition", "attachment; filename=\"" + archive.fileName() + "\"")
                    .header(CACHE_CONTROL, "no-store")
                    .build();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private TemplateDto savedDto(final String key) {
        final JsonNode template = this.siteTemplates.find(key).orElseThrow();
        return this.toDto(key, template);
    }

    private TemplateDto toDto(final String key, final JsonNode template) {
        final boolean own = this.siteTemplates.isOwn(key);
        return new TemplateDto(key, own, own ? template.path(TemplateJson.NAME).asText() : null,
                own ? template.path(TemplateJson.DESCRIPTION).asText("") : null, !template.path(TemplateJson.PHOTO).asText("").isEmpty());
    }
}
