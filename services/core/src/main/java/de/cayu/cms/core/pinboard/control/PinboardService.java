package de.cayu.cms.core.pinboard.control;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.pinboard.boundary.PinboardNoteDto;
import de.cayu.cms.core.pinboard.boundary.PinboardTextDto;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;
import de.cayu.cms.core.pinboard.entity.PinboardText;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.review.control.ReviewService;

/**
 * The notes of the pinboard (ticket #55). It belongs to the whole website: nobody limited to areas changes it (ticket #34). With the four-eyes principle on
 * (ticket #8) the editorial team makes drafts only — putting a note online and changing or deleting one that is online is for those who review.
 */
@ApplicationScoped
public class PinboardService {

    @Inject
    PinboardNoteRepository noteRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    AreaService areaService;

    @Inject
    ReviewService reviewService;

    @Inject
    AuditService auditService;

    @Inject
    SiteClock siteClock;

    /** All notes, the newest first — also those over, they can be put up again. */
    @WithSession
    public Uni<List<PinboardNoteDto>> findAll(final SecurityIdentity identity) {
        return this.areaService.requireWhole(identity)
                .chain(() -> this.noteRepository.listNewestFirst())
                .map(notes -> notes.stream().map(PinboardService::toDto).toList());
    }

    @WithTransaction
    public Uni<PinboardNoteDto> create(final SecurityIdentity identity, final PinboardNoteDto dto) {
        PinboardRules.checkLink(dto);
        PinboardRules.checkUntil(dto.visibleUntil(), this.siteClock.today());
        return this.areaService.requireWhole(identity)
                .chain(() -> this.requireImage(dto.imageId()))
                .chain(() -> this.requireMayGoLive(identity, dto.status() == PinboardNoteStatus.PUBLISHED))
                .chain(() -> {
                    final PinboardNote note = new PinboardNote();
                    note.setPostedAt(Instant.now());
                    apply(note, dto);
                    return this.noteRepository.persist(note);
                })
                .call(note -> this.auditService.record(AuditAction.CREATED, AuditEntity.PINBOARD_NOTE, note.getId(), label(note)))
                .invoke(note -> Log.infof("pinboard note %s created (%s)", note.getId(), note.getStatus()))
                .map(PinboardService::toDto);
    }

    @WithTransaction
    public Uni<PinboardNoteDto> update(final SecurityIdentity identity, final UUID id, final PinboardNoteDto dto) {
        PinboardRules.checkLink(dto);
        final LocalDate today = this.siteClock.today();
        PinboardRules.checkUntil(dto.visibleUntil(), today);
        return this.areaService.requireWhole(identity)
                .chain(() -> this.requireImage(dto.imageId()))
                .chain(() -> this.findNote(id))
                .call(note -> this.requireMayGoLive(identity, note.isPublished() || dto.status() == PinboardNoteStatus.PUBLISHED))
                .invoke(note -> {
                    if (PinboardRules.isPutUpAgain(note, dto.status(), today)) {
                        note.setPostedAt(Instant.now());
                    }
                    apply(note, dto);
                })
                .call(note -> this.auditService.record(AuditAction.UPDATED, AuditEntity.PINBOARD_NOTE, id, label(note)))
                .invoke(note -> Log.infof("pinboard note %s updated (%s)", id, note.getStatus()))
                .map(PinboardService::toDto);
    }

    @WithTransaction
    public Uni<Void> delete(final SecurityIdentity identity, final UUID id) {
        return this.areaService.requireWhole(identity)
                .chain(() -> this.findNote(id))
                .call(note -> this.requireMayGoLive(identity, note.isPublished()))
                .call(note -> this.auditService.record(AuditAction.DELETED, AuditEntity.PINBOARD_NOTE, id, label(note)))
                .call(() -> this.noteRepository.deleteRow(id))
                .invoke(() -> Log.infof("pinboard note %s deleted", id))
                .replaceWithVoid();
    }

    /** With the four-eyes principle on, what is (or goes) online is changed only by those who review. */
    private Uni<Void> requireMayGoLive(final SecurityIdentity identity, final boolean live) {
        if (!live) {
            return Uni.createFrom().voidItem();
        }
        return this.reviewService.requireMayChangeLive(identity);
    }

    /** The picture is one of the media, and a picture: no video, no PDF. */
    private Uni<Void> requireImage(final UUID mediaId) {
        if (mediaId == null) {
            return Uni.createFrom().voidItem();
        }
        final Uni<Media> medium = this.mediaRepository.findById(mediaId);
        return medium.invoke(found -> {
            if (found == null || !MediaKind.IMAGE.matches(found.getMimeType())) {
                throw ApiErrors.badRequest("pinboard.imageUnknown");
            }
        }).replaceWithVoid();
    }

    private Uni<PinboardNote> findNote(final UUID id) {
        final Uni<PinboardNote> note = this.noteRepository.findWithParts(id);
        return note.onItem().ifNull().failWith(NotFoundException::new);
    }

    /** The values of the request onto the note — an empty link is no row. */
    public static void apply(final PinboardNote note, final PinboardNoteDto dto) {
        note.setVisibleUntil(dto.visibleUntil());
        note.setStatus(dto.status());
        note.setImageId(dto.imageId());
        if (dto.link() == null || dto.link().isBlank()) {
            note.setLinkUrl(null);
        } else {
            note.setLinkUrl(dto.link().strip());
        }
        note.getTexts().clear();
        dto.texts().forEach((view, texts) -> note.getTexts().put(view, new PinboardText(texts.title().strip(), texts.text().strip())));
    }

    public static PinboardNoteDto toDto(final PinboardNote note) {
        final Map<String, PinboardTextDto> texts = new HashMap<>();
        note.getTexts().forEach((view, text) -> texts.put(view, new PinboardTextDto(text.getTitle(), text.getText())));
        return new PinboardNoteDto(note.getId(), note.getVisibleUntil(), texts, note.getImageId(), note.getLinkUrl(), note.getStatus(), note.getPostedAt());
    }

    /** The name of the note in the log: its first title. */
    private static String label(final PinboardNote note) {
        return note.getTexts().values().stream().map(PinboardText::getTitle).sorted().findFirst().orElse("");
    }
}
