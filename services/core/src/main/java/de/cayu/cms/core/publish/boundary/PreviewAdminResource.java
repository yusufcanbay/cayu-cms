package de.cayu.cms.core.publish.boundary;

import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.publish.control.SiteModelLoader;
import de.cayu.cms.core.publish.control.SiteRenderer;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import de.cayu.cms.core.auth.entity.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Theme assets and media for the editor preview ({@code GET /api/admin/pages/{id}/preview}) — core serves them
 * itself, so the preview also works without Caddy. Access control follows with the login.
 */
@Path("/api/admin/preview")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class PreviewAdminResource {

    /** Only the design-system files the theme uses — nothing else from the classpath. */
    private static final Pattern DESIGN_SYSTEM_ASSET =
            Pattern.compile("^design-system/(css/tokens\\.css|fonts/[A-Za-z0-9._-]+\\.woff2)$");
    private static final Pattern VARIANT = Pattern.compile("^.+-(\\d{2,5})\\.[a-z]{3,4}$");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "css", "text/css; charset=utf-8",
            "woff2", "font/woff2");

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    SiteRenderer siteRenderer;

    @GET
    @Path("/assets/{path: .+}")
    @WithSession
    public Uni<Response> asset(@PathParam("path") final String path) {
        if ("design.css".equals(path)) {
            return this.siteSettingsService.find(SiteSettingsService.DESIGN)
                    .map(design -> Response.ok(this.siteRenderer.designCss(this.siteSettingsService.toDesign(design)),
                            CONTENT_TYPES.get("css")).build());
        }
        if ("theme.css".equals(path)) {
            return this.siteSettingsService.find(SiteSettingsService.SITE)
                    .map(site -> site != null && site.getValue().hasNonNull("theme")
                            ? site.getValue().get("theme").asText() : SiteModelLoader.DEFAULT_THEME)
                    .map(theme -> theme.matches("^[a-z0-9-]{1,50}$") ? theme : SiteModelLoader.DEFAULT_THEME)
                    .map(theme -> this.classpathAsset("themes/" + theme + "/theme.css", "css"));
        }
        if (!DESIGN_SYSTEM_ASSET.matcher(path).matches()) {
            throw new NotFoundException();
        }
        return Uni.createFrom().item(this.classpathAsset(path, path.substring(path.lastIndexOf('.') + 1)));
    }

    /** Same file names as on the website: {@code <name>.jpg} = original, {@code <name>-960.jpg} = version. */
    @GET
    @Path("/media/{id}/{name}")
    public Uni<Response> media(@PathParam("id") final UUID id, @PathParam("name") final String name) {
        final Matcher variant = VARIANT.matcher(name);
        final Integer width = variant.matches() ? Integer.valueOf(variant.group(1)) : null;
        // the session is closed before the file is looked up on a worker thread (a reactive session must close on
        // the thread that opened it)
        return Panache.withSession(() -> this.mediaRepository.findById(id))
                .onItem().ifNull().failWith(NotFoundException::new)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(medium -> this.mediaStorage.file(id, width)
                        .map(stored -> Response.ok(stored.toFile(), medium.getMimeType()).build())
                        .orElseThrow(NotFoundException::new));
    }

    private Response classpathAsset(final String resource, final String extension) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("site-assets/" + resource)) {
            if (in == null) {
                throw new NotFoundException();
            }
            return Response.ok(in.readAllBytes(), CONTENT_TYPES.getOrDefault(extension, "application/octet-stream")).build();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
