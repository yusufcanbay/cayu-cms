package de.cayu.cms.core.media.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.github.f4b6a3.uuid.UuidCreator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.boundary.MediaUpdateDto;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.pinboard.control.PinboardNoteRepository;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Upload (check, prepare, store), alt texts, delete. Image work and file I/O run on a worker thread; the database
 * work on the request's Vert.x context.
 */
@ApplicationScoped
public class MediaService {

    private static final String IN_USE = "media.inUse";

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    PageRepository pageRepository;

    @Inject
    PinboardNoteRepository pinboardNoteRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithTransaction
    public Uni<List<MediaDto>> findAll() {
        return this.mediaRepository.listNewestFirst().map(list -> list.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<MediaDto> findById(final UUID id) {
        return this.find(id).map(this::toDto);
    }

    /** The uploaded file (temporary, deleted after the request); videos are copied without loading them. */
    public Uni<MediaDto> upload(final Path upload, final String fileName) {
        return this.upload(upload, null, fileName);
    }

    /** An upload; an SVG with the picture the browser drew of it (may be null). */
    public Uni<MediaDto> upload(final Path upload, final Path raster, final String fileName) {
        return this.store(() -> MediaProcessor.prepare(upload, raster), fileName);
    }

    /** A picture made by CaYu CMS itself (e.g. a map) with its alt texts — checked and prepared like an upload. */
    public Uni<MediaDto> create(final byte[] bytes, final String fileName, final Map<String, String> altTexts) {
        return this.store(() -> MediaProcessor.prepare(bytes), fileName, altTexts);
    }

    private Uni<MediaDto> store(final Supplier<MediaProcessor.Prepared> preparation, final String fileName) {
        return this.store(preparation, fileName, Map.of());
    }

    /** The file prepared and written (an MP4 without its metadata) — blocking, on a worker thread. */
    private MediaProcessor.Prepared written(final UUID id, final Supplier<MediaProcessor.Prepared> preparation) {
        final MediaProcessor.Prepared prepared = preparation.get();
        this.mediaStorage.write(id, prepared);
        if (FileKind.MP4.mimeType().equals(prepared.mimeType())) {
            this.scrubMetadata(id);
        }
        return prepared;
    }

    /**
     * A medium of an export (an import) under its id there — pages name it by that id. Checked and prepared like an upload (metadata gone, a real
     * picture, video or PDF, or refused).
     */
    public Uni<MediaDto> imported(final UUID id, final Path file, final String fileName, final Map<String, String> altTexts) {
        return this.store(id, () -> MediaProcessor.prepare(file), fileName, altTexts);
    }

    private Uni<MediaDto> store(final Supplier<MediaProcessor.Prepared> preparation, final String fileName,
                                final Map<String, String> altTexts) {
        final UUID id = UuidCreator.getTimeOrderedEpoch();
        return this.store(id, preparation, fileName, altTexts);
    }

    private Uni<MediaDto> store(final UUID id, final Supplier<MediaProcessor.Prepared> preparation, final String fileName,
                                final Map<String, String> altTexts) {
        return Workers.blocking(() -> this.written(id, preparation))
                .flatMap(prepared -> this.saved(id, fileName, prepared, altTexts))
                .onFailure().call(_ -> Uni.createFrom().item(() -> {
                    this.mediaStorage.delete(id);
                    return null;
                }).runSubscriptionOn(Infrastructure.getDefaultWorkerPool()))
                .invoke(media -> Log.infof("medium %s uploaded (%s)", id, media.getMimeType()))
                .map(this::toDto);
    }

    /** The medium into the database — after its files were written (on a worker thread, without a session). */
    @WithTransaction
    Uni<Media> saved(final UUID id, final String fileName, final MediaProcessor.Prepared prepared, final Map<String, String> altTexts) {
        final Media media = new Media();
        media.setId(id);
        media.setFileName(MediaProcessor.baseName(fileName) + "." + prepared.extension());
        media.setMimeType(prepared.mimeType());
        media.setSizeBytes(this.size(prepared));
        media.setWidth(prepared.width());
        media.setHeight(prepared.height());
        media.setVariants(this.variantsJson(prepared));
        media.setAltTexts(this.objectMapper.valueToTree(altTexts));
        return this.mediaRepository.persist(media)
                .call(saved -> this.auditService.record(AuditAction.CREATED, AuditEntity.MEDIA, id, saved.getFileName()));
    }

    /** Removes place of recording, device etc. from a stored MP4; a broken file is refused. */
    private void scrubMetadata(final UUID id) {
        final Path stored = this.mediaStorage.file(id, null).orElseThrow();
        try {
            final int emptied = Mp4Metadata.scrub(stored);
            Log.debugf("medium %s: %d metadata boxes emptied", id, emptied);
        } catch (final Mp4Metadata.BrokenVideo _) {
            throw ApiErrors.badRequest(MediaProcessor.UNREADABLE);
        } catch (final IOException exception) {
            // the disk (full, gone): nothing is wrong with the video
            throw new UncheckedIOException(exception);
        }
    }

    private long size(final MediaProcessor.Prepared prepared) {
        try {
            return prepared.size();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Whether the website shows this medium, so another description or file name is there at once: in a page online, on the pinboard, as the logo or in the footer online.
     * One only drafts show is not.
     */
    @WithSession
    public Uni<Boolean> isOnline(final UUID id) {
        final Uni<Boolean> inPages = this.pageRepository.isMentionedOnline(id);
        return inPages.flatMap(shown -> {
            if (shown) {
                return Uni.createFrom().item(true);
            }
            final Uni<Long> notes = this.pinboardNoteRepository.countOnlineWithImage(id);
            return notes.flatMap(count -> {
                if (count > 0) {
                    return Uni.createFrom().item(true);
                }
                return this.isLogoOrInFooter(id, List.of(FooterJson.PUBLISHED));
            });
        });
    }

    /** Whether the medium is the logo or in one of these footers ({@link FooterJson#DRAFT}, {@link FooterJson#PUBLISHED}) — no page mentions it, but every page has it. */
    private Uni<Boolean> isLogoOrInFooter(final UUID id, final List<String> footers) {
        final Uni<DesignDto> design = this.siteSettingsService.getDesign();
        return design.flatMap(found -> {
            if (id.equals(found.logoId())) {
                return Uni.createFrom().item(true);
            }
            return Multi.createFrom().iterable(footers)
                    .onItem().transformToUniAndConcatenate(this.siteSettingsService::find)
                    .collect().asList()
                    .map(stored -> stored.stream().anyMatch(footer -> footer.getValue().toString().contains(id.toString())));
        });
    }

    /**
     * Name and alt texts; alt texts for language views switched on for the site — and those it already has (a language
     * switched off keeps its texts, switched on again they are back).
     */
    @WithTransaction
    public Uni<MediaDto> update(final UUID id, final MediaUpdateDto dto) {
        final Uni<Media> found = this.find(id);
        return found.call(media -> this.siteSettingsService.languages().invoke(languages -> {
                    final Set<String> allowed = new HashSet<>(languages.views());
                    if (media.getAltTexts() != null) {
                        media.getAltTexts().propertyNames().iterator().forEachRemaining(allowed::add);
                    }
                    if (!allowed.containsAll(dto.altTexts().keySet())) {
                        throw ApiErrors.badRequest("media.languageNotEnabled");
                    }
                }))
                .invoke(media -> {
                    final String extension = media.getFileName().substring(media.getFileName().lastIndexOf('.') + 1);
                    media.setFileName(MediaProcessor.baseName(dto.fileName()) + "." + extension);
                    final ObjectNode altTexts = this.objectMapper.createObjectNode();
                    dto.altTexts().forEach((view, text) -> {
                        if (!text.isBlank()) {
                            altTexts.put(view, text.strip());
                        }
                    });
                    media.setAltTexts(altTexts);
                })
                .call(media -> this.auditService.record(AuditAction.UPDATED, AuditEntity.MEDIA, id, media.getFileName()))
                .invoke(media -> Log.infof("medium %s updated (alt texts: %s)", id, media.getAltTexts().properties().size()))
                .map(this::toDto);
    }

    /** Refused while a page, the footer (draft or published state) or a note of the pinboard still uses the medium, or it is the logo. */
    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.find(id)
                .call(_ -> this.pageRepository.refuseWhileMentioned(id, IN_USE))
                .call(_ -> this.refuseLogoAndFooter(id))
                .call(_ -> this.refusePinboard(id))
                .call(_ -> this.mediaRepository.deleteRow(id))
                .call(media -> this.auditService.record(AuditAction.DELETED, AuditEntity.MEDIA, id, media.getFileName()))
                .invoke(_ -> Log.infof("medium %s deleted", id))
                .replaceWithVoid();
    }

    private Uni<Void> refusePinboard(final UUID id) {
        final Uni<Long> notes = this.pinboardNoteRepository.countWithImage(id);
        return notes.invoke(count -> {
            if (count > 0) {
                throw ApiErrors.conflict(IN_USE);
            }
        }).replaceWithVoid();
    }

    private Uni<Void> refuseLogoAndFooter(final UUID id) {
        final Uni<Boolean> used = this.isLogoOrInFooter(id, List.of(FooterJson.DRAFT, FooterJson.PUBLISHED));
        return used.invoke(shown -> {
            if (shown) {
                throw ApiErrors.conflict(IN_USE);
            }
        }).replaceWithVoid();
    }

    /** Removes the files — after the transaction of {@link #delete}, never inside it (blocking I/O on a worker). */
    public Uni<Void> deleteFiles(final UUID id) {
        return Uni.createFrom().item(() -> {
            this.mediaStorage.delete(id);
            return (Void) null;
        }).runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
    }

    private Uni<Media> find(final UUID id) {
        return this.mediaRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    /**
     * {@code {"sizes": [{"width": 480, "height": 320}, ...], "webp": true}} — an object, Hibernate Reactive binds no
     * JSON arrays. {@code webp}: there is a WebP for every size up to {@link MediaProcessor#WEBP_MAX_WIDTH}.
     */
    private JsonNode variantsJson(final MediaProcessor.Prepared prepared) {
        final ObjectNode variants = this.objectMapper.createObjectNode();
        final ArrayNode sizes = variants.putArray(Media.SIZES);
        prepared.variants().forEach(variant -> sizes.addObject()
                .put(Media.WIDTH, variant.width())
                .put(Media.HEIGHT, variant.height()));
        variants.put(Media.WEBP, !prepared.webp().isEmpty());
        return variants;
    }

    private MediaDto toDto(final Media media) {
        final List<Integer> variants = media.variantWidths();
        final Map<String, String> altTexts = new LinkedHashMap<>();
        if (media.getAltTexts() != null) {
            media.getAltTexts().properties().forEach(entry -> altTexts.put(entry.getKey(), entry.getValue().asString()));
        }
        return new MediaDto(media.getId(), media.getFileName(), media.getMimeType(), media.getSizeBytes(),
                media.getWidth(), media.getHeight(), variants, altTexts, media.getDateCreated());
    }
}
