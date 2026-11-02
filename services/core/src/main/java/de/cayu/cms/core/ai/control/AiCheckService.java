package de.cayu.cms.core.ai.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.ai.boundary.AiCheckDto;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.publish.control.SiteGenerator;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The AI check of one page, on request: the draft as the website would show it, as text (and its photos, if the
 * admin allowed it) to the service chosen in the settings; its answer becomes hints marked as the AI's view. Nothing is
 * stored — neither what was sent nor what came back.
 */
@ApplicationScoped
public class AiCheckService {

    /** The small version of a photo is enough to see what it shows. */
    static final int PHOTO_WIDTH = 480;
    private static final long MAX_PHOTO_BYTES = 1_500_000;

    @Inject
    AiSettingsService aiSettingsService;

    @Inject
    AiService aiService;

    @Inject
    PageService pageService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    ObjectMapper objectMapper;

    /** {@code language}: of the answer, the admin's ("de", "en"). */
    public Uni<AiCheckDto> check(final UUID pageId, final String view, final String language) {
        return this.aiSettingsService.active().flatMap(active -> {
            if (active.isEmpty()) {
                return Uni.createFrom().failure(ApiErrors.conflict("ai.disabled"));
            }
            final AiSettingsService.Active settings = active.get();
            final Uni<String> html = this.pageService.requireView(pageId, view).flatMap(_ -> this.siteGenerator.forCheck(pageId, view));
            return html.flatMap(rendered -> this.ask(settings, pageId, view, language, rendered == null ? "" : rendered));
        });
    }

    private Uni<AiCheckDto> ask(final AiSettingsService.Active settings, final UUID pageId, final String view,
                                final String language, final String html) {
        final AiPageContent content = AiPageContent.of(html);
        final String system = AiPrompt.system(Languages.isEasy(view), "en".equals(language) ? "English" : "German");
        final Uni<List<AiRequest.Photo>> photos = settings.images()
                ? Uni.createFrom().item(() -> this.photos(content.images())).runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                : Uni.createFrom().item(List.of());
        return photos
                .flatMap(sent -> this.aiService.ask(settings, new AiRequest(system, content.text(), sent)))
                .map(answer -> AiPrompt.hints(answer, content.blockIds(), this.objectMapper))
                .onFailure(AiPrompt.Unreadable.class).transform(_ -> new AiFailure("ai.answerInvalid", null))
                .invoke(hints -> Log.infof("ai check of page %s (%s) by %s: %d hints", pageId, view, settings.provider(), hints.size()))
                .map(hints -> new AiCheckDto(hints, settings.provider(), settings.model()));
    }

    /** The small versions of the page's photos — only JPEG, PNG, WebP and GIF, only up to a size. */
    private List<AiRequest.Photo> photos(final List<AiPageContent.Image> images) {
        final List<AiRequest.Photo> photos = new ArrayList<>();
        for (final AiPageContent.Image image : images) {
            if (photos.size() >= AiPageContent.MAX_IMAGES) {
                break;
            }
            final Optional<Path> file = this.mediaStorage.file(image.mediaId(), PHOTO_WIDTH);
            final AiRequest.Photo photo = file.map(this::photo).orElse(null);
            if (photo != null) {
                photos.add(photo);
            }
        }
        return photos;
    }

    private AiRequest.Photo photo(final Path file) {
        try {
            if (Files.size(file) > MAX_PHOTO_BYTES) {
                return null;
            }
            final byte[] bytes = Files.readAllBytes(file);
            final String type = mediaType(bytes);
            return type == null ? null : new AiRequest.Photo(type, Base64.getEncoder().encodeToString(bytes));
        } catch (final IOException exception) {
            Log.debugf("photo %s not read for the ai check: %s", file.getFileName(), exception.getMessage());
            return null;
        }
    }

    /** The type by the first bytes — never by the file name. */
    static String mediaType(final byte[] bytes) {
        if (bytes.length > 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8) {
            return "image/jpeg";
        }
        if (bytes.length > 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return "image/png";
        }
        if (bytes.length > 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        if (bytes.length > 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') {
            return "image/gif";
        }
        return null;
    }
}
