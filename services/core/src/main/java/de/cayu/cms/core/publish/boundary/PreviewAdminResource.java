package de.cayu.cms.core.publish.boundary;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Uninterrupted;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.control.ImageCrops;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.publish.control.PreviewAssets;
import de.cayu.cms.core.publish.control.PreviewDesigns;
import de.cayu.cms.core.publish.control.SiteAssets;
import de.cayu.cms.core.publish.control.SiteLayout;
import de.cayu.cms.core.publish.control.SiteRenderer;
import de.cayu.cms.core.publish.control.SiteThemes;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.CustomCss;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Theme assets and media for the editor preview ({@code GET /api/admin/pages/{id}/preview}) — core serves them
 * itself, so the preview also works without Caddy. Access control follows with the login.
 */
@Path("/api/admin/preview")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class PreviewAdminResource {

    /** A stored size of an image: name, "-", width (group 1: 2 to 5 digits), ending. "foto-480.webp" → 480, "foto.jpg" ✗. */
    private static final Pattern VARIANT = Pattern.compile("^.+-(\\d{2,5})\\.[a-z]{3,4}$");

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MediaService mediaService;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    ImageCrops imageCrops;

    @Inject
    SiteRenderer siteRenderer;

    @Inject
    SiteThemes siteThemes;

    @Inject
    SiteLayout siteLayout;

    @Inject
    PreviewDesigns previewDesigns;

    /** {@code version}: as the page links its stylesheets — a design tried out on the design page is found by it, else the saved one counts. */
    @GET
    @Path("/assets/{path: .+}")
    public Uni<Response> asset(@PathParam("path") final String path, @QueryParam("v") final String version) {
        if (SiteAssets.DESIGN_CSS.equals(path) || SiteAssets.THEME_CSS.equals(path)) {
            final Optional<DesignDto> triedOut = this.previewDesigns.find(version);
            if (triedOut.isPresent()) {
                return Uni.createFrom().item(() -> this.stylesheet(path, triedOut.get()));
            }
            // the setting is read in its own session (SiteSettingsService.find) — finished even if the browser drops the preview
            final Uni<SiteSetting> lookup = this.siteSettingsService.find(SiteSettingsService.DESIGN);
            final Uni<SiteSetting> found = Uninterrupted.of(lookup);
            return found.map(setting -> this.stylesheet(path, this.siteSettingsService.toDesign(setting)));
        }
        if (SiteAssets.CUSTOM_CSS.equals(path)) {
            final Uni<SiteSetting> lookup = this.siteSettingsService.find(CustomCss.KEY);
            final Uni<SiteSetting> found = Uninterrupted.of(lookup);
            return found.map(PreviewAdminResource::customStylesheet);
        }
        return Uni.createFrom().item(() -> PreviewAssets.asset(path));
    }

    /** The own CSS of the experts as stored, while switched on — else empty (the preview links it only then, a page open since may still ask). */
    private static Response customStylesheet(final SiteSetting setting) {
        final String css = CustomCss.active(setting);
        return Response.ok(css != null ? css : "", PreviewAssets.css()).build();
    }

    /** design.css of the chosen design, or theme.css of the chosen theme (known themes only — the design falls back otherwise) with its base. */
    private Response stylesheet(final String path, final DesignDto design) {
        if (SiteAssets.DESIGN_CSS.equals(path)) {
            final String css = this.siteLayout.designCss(design);
            return Response.ok(css, PreviewAssets.css()).build();
        }
        final byte[] css = this.siteThemes.themeCss(design.theme());
        return Response.ok(css, PreviewAssets.css()).build();
    }

    /**
     * Same file names as on the website: {@code <name>.jpg} = original, {@code <name>-960.jpg} = version,
     * {@code <name>-crop-40-25-150.jpg} = a section chosen in the editor (made when first asked for).
     */
    @GET
    @Path("/media/{id}/{name}")
    public Uni<Response> media(@PathParam("id") final UUID id, @PathParam("name") final String name) {
        final ImageCrops.Crop crop = ImageCrops.Crop.ofName(name);
        if (crop != null) {
            return this.crop(id, crop, name.endsWith(".webp"));
        }
        final Matcher variant = VARIANT.matcher(name);
        // the width in the name of a stored size: foto-480.webp → 480; the original has none
        final int widthInName = 1;
        final Integer width;
        if (variant.matches()) {
            width = Integer.valueOf(variant.group(widthInName));
        } else {
            width = null;
        }
        // the medium is found first (its session closes on this thread), then the file is looked up on a worker thread
        final Uni<MediaDto> lookup = this.mediaService.findById(id);
        final Uni<MediaDto> found = Uninterrupted.of(lookup);
        return found
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(medium -> this.mediaStorage.file(id, width)
                        .map(stored -> Response.ok(stored.toFile(), medium.mimeType()).build())
                        .orElseThrow(NotFoundException::new));
    }

    private Uni<Response> crop(final UUID id, final ImageCrops.Crop crop, final boolean webp) {
        final Uni<MediaDto> lookup = this.mediaService.findById(id);
        final Uni<MediaDto> found = Uninterrupted.of(lookup);
        return found
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .map(medium -> this.cropResponse(id, crop, webp, medium.mimeType()));
    }

    private Response cropResponse(final UUID id, final ImageCrops.Crop crop, final boolean webp, final String mimeType) {
        final ImageCrops.Made made = this.imageCrops.ensure(id, crop);
        if (made == null) {
            throw new NotFoundException();
        }
        final java.nio.file.Path file = webp ? made.webp() : made.file();
        if (file == null) {
            throw new NotFoundException();
        }
        return Response.ok(file.toFile(), webp ? "image/webp" : mimeType).build();
    }
}
