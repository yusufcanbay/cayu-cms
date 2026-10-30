package de.cayu.cms.core.media.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.f4b6a3.uuid.UuidCreator;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.boundary.MediaUpdateDto;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Upload (check, prepare, store), alt texts, delete. Image work and file I/O run on a worker thread; the database
 * work on the request's Vert.x context.
 */
@ApplicationScoped
public class MediaService {

    private static final String AUDIT_TYPE = "Media";

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithTransaction
    public Uni<List<MediaDto>> findAll() {
        return this.mediaRepository.find("order by id desc").list().map(list -> list.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<MediaDto> findById(final UUID id) {
        return this.find(id).map(this::toDto);
    }

    /** The uploaded file (temporary, deleted after the request); videos are copied without loading them. */
    public Uni<MediaDto> upload(final Path upload, final String fileName) {
        return this.store(() -> MediaProcessor.prepare(upload), fileName);
    }

    /** A picture made by CaYu CMS itself (e.g. a map) with its alt texts — checked and prepared like an upload. */
    public Uni<MediaDto> create(final byte[] bytes, final String fileName, final Map<String, String> altTexts) {
        return this.store(() -> MediaProcessor.prepare(bytes), fileName, altTexts);
    }

    private Uni<MediaDto> store(final Supplier<MediaProcessor.Prepared> preparation, final String fileName) {
        return this.store(preparation, fileName, Map.of());
    }

    private Uni<MediaDto> store(final Supplier<MediaProcessor.Prepared> preparation, final String fileName,
                                final Map<String, String> altTexts) {
        final Context context = Vertx.currentContext();
        final UUID id = UuidCreator.getTimeOrderedEpoch();
        return Uni.createFrom().item(() -> {
                    final MediaProcessor.Prepared prepared = preparation.get();
                    this.mediaStorage.write(id, prepared);
                    if ("video/mp4".equals(prepared.mimeType())) {
                        this.scrubMetadata(id);
                    }
                    return prepared;
                })
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                .emitOn(runnable -> context.runOnContext(ignored -> runnable.run()))
                .flatMap(prepared -> Panache.withTransaction(() -> {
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
                            .call(saved -> this.auditService.record(AuditAction.CREATED, AUDIT_TYPE, id, saved.getFileName()));
                }))
                .onFailure().call(failure -> Uni.createFrom().item(() -> {
                    this.mediaStorage.delete(id);
                    return null;
                }).runSubscriptionOn(Infrastructure.getDefaultWorkerPool()))
                .invoke(media -> Log.infof("medium %s uploaded (%s)", id, media.getMimeType()))
                .map(this::toDto);
    }

    /** Removes place of recording, device etc. from a stored MP4; a broken file is refused. */
    private void scrubMetadata(final UUID id) {
        final Path stored = this.mediaStorage.file(id, null).orElseThrow();
        try {
            final int emptied = Mp4Metadata.scrub(stored);
            Log.debugf("medium %s: %d metadata boxes emptied", id, emptied);
        } catch (final IOException e) {
            throw ApiErrors.badRequest("media.unreadable");
        }
    }

    private long size(final MediaProcessor.Prepared prepared) {
        try {
            return prepared.size();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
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
                        media.getAltTexts().fieldNames().forEachRemaining(allowed::add);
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
                .call(media -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, id, media.getFileName()))
                .invoke(media -> Log.infof("medium %s updated (alt texts: %s)", id, media.getAltTexts().properties().size()))
                .map(this::toDto);
    }

    /** Refused while a page (draft or published state) still uses the medium. */
    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        final String needle = id.toString();
        return this.find(id)
                .call(media -> this.pageRepository.listAll().invoke(pages -> {
                    final boolean used = pages.stream().anyMatch(page -> page.getContent().toString().contains(needle)
                            || (page.getPublishedContent() != null && page.getPublishedContent().toString().contains(needle)));
                    if (used) {
                        throw ApiErrors.conflict("media.inUse");
                    }
                }))
                // a delete statement, not removing the entity: Hibernate Reactive's entity delete fails when two
                // requests delete at the same time (HR000069); dependent rows go by ON DELETE in the database
                .call(media -> this.mediaRepository.delete("id = ?1", id))
                .call(media -> this.auditService.record(AuditAction.DELETED, AUDIT_TYPE, id, media.getFileName()))
                .invoke(media -> Log.infof("medium %s deleted", id))
                .replaceWithVoid();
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
        final ArrayNode sizes = variants.putArray("sizes");
        prepared.variants().forEach(variant -> sizes.addObject()
                .put("width", variant.width())
                .put("height", variant.height()));
        variants.put("webp", !prepared.webp().isEmpty());
        return variants;
    }

    private MediaDto toDto(final Media media) {
        final List<Integer> variants = new ArrayList<>();
        if (media.getVariants() != null) {
            media.getVariants().path("sizes").forEach(variant -> variants.add(variant.path("width").asInt()));
        }
        final Map<String, String> altTexts = new LinkedHashMap<>();
        if (media.getAltTexts() != null) {
            media.getAltTexts().properties().forEach(entry -> altTexts.put(entry.getKey(), entry.getValue().asText()));
        }
        return new MediaDto(media.getId(), media.getFileName(), media.getMimeType(), media.getSizeBytes(),
                media.getWidth(), media.getHeight(), variants, altTexts, media.getDateCreated());
    }
}
