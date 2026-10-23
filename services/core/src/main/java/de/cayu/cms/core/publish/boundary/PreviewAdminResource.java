package de.cayu.cms.core.publish.boundary;

import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.publish.control.SiteModelLoader;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Theme assets and media for the editor preview ({@code GET /api/admin/pages/{id}/preview}) — core serves them
 * itself, so the preview also works without Caddy. Access control follows with the login.
 */
@Path("/api/admin/preview")
public class PreviewAdminResource {

    /** Only the design-system files the theme uses — nothing else from the classpath. */
    private static final Pattern DESIGN_SYSTEM_ASSET =
            Pattern.compile("^design-system/(css/tokens\\.css|fonts/[A-Za-z0-9._-]+\\.woff2)$");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "css", "text/css; charset=utf-8",
            "woff2", "font/woff2");

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaConfig mediaConfig;

    @GET
    @Path("/assets/{path: .+}")
    @WithSession
    public Uni<Response> asset(@PathParam("path") final String path) {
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

    @GET
    @Path("/media/{id}/{name}")
    @WithSession
    public Uni<Response> media(@PathParam("id") final UUID id, @PathParam("name") final String name) {
        return this.mediaRepository.findById(id)
                .onItem().ifNull().failWith(NotFoundException::new)
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(medium -> {
                    final java.nio.file.Path file = this.mediaConfig.dir().toAbsolutePath().resolve(id.toString());
                    if (!Files.isRegularFile(file)) {
                        throw new NotFoundException();
                    }
                    try {
                        return Response.ok(Files.readAllBytes(file), medium.getMimeType()).build();
                    } catch (final IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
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
