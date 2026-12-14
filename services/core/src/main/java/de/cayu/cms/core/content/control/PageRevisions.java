package de.cayu.cms.core.content.control;

import tools.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.content.boundary.RevisionDto;
import de.cayu.cms.core.content.boundary.RevisionSummaryDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.RevisionReason;

/**
 * The versions of a page: listed and shown in the admin, and written by {@link PageService} with every change — saves of one person within
 * {@link #SAVE_SESSION} go into one version.
 */
@ApplicationScoped
public class PageRevisions {

    /** Saves of one person within this time go into one revision (autosave saves every few seconds). */
    static final Duration SAVE_SESSION = Duration.ofMinutes(10);

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    AppUserRepository appUserRepository;

    @WithTransaction
    public Uni<List<RevisionSummaryDto>> findRevisions(final UUID pageId) {
        return this.pageRepository.findById(pageId).onItem().ifNull().failWith(NotFoundException::new)
                .flatMap(_ -> this.pageRevisionRepository.findByPage(pageId))
                .flatMap(revisions -> this.userNames(revisions)
                        .map(names -> revisions.stream().map(revision -> this.toRevisionSummaryDto(revision, names)).toList()));
    }

    @WithTransaction
    public Uni<RevisionDto> findRevision(final UUID pageId, final UUID revisionId) {
        return this.ofPage(pageId, revisionId).map(this::toRevisionDto);
    }

    /** The version, if it is one of this page; else not found. */
    Uni<PageRevision> ofPage(final UUID pageId, final UUID revisionId) {
        return this.pageRevisionRepository.findOfPage(pageId, revisionId).onItem().ifNull().failWith(NotFoundException::new);
    }

    /** Names of the authors, by id (removed people and the admin token have none). */
    private Uni<Map<UUID, String>> userNames(final List<PageRevision> revisions) {
        final Set<UUID> ids = revisions.stream().map(PageRevision::getUserId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return this.appUserRepository.namesById(ids);
    }

    /** A save continues the person's SAVED revision of the last minutes; everything else starts a new one (→ true). */
    Uni<Boolean> written(final Page page, final RevisionReason reason, final UUID userId) {
        if (reason != RevisionReason.SAVED) {
            return this.pageRevisionRepository.persist(PageRevision.of(page, reason, userId)).replaceWith(true);
        }
        return this.pageRevisionRepository.findNewest(page.getId()).flatMap(newest -> {
            if (newest != null && newest.takesSaveOf(userId, Instant.now(), SAVE_SESSION)) {
                newest.replaceWith(page);
                return Uni.createFrom().item(false);
            }
            return this.pageRevisionRepository.persist(PageRevision.of(page, reason, userId)).replaceWith(true);
        });
    }

    /** The texts of the views as a version keeps them. */
    Map<String, TranslationDto> translationsOf(final JsonNode json) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>();
        json.properties().forEach(entry -> translations.put(entry.getKey(), new TranslationDto(
                entry.getValue().path(PageRevision.SLUG).stringValue(null),
                entry.getValue().path(PageRevision.TITLE).asString(),
                entry.getValue().path(PageRevision.DESCRIPTION).stringValue(null))));
        return translations;
    }

    private RevisionSummaryDto toRevisionSummaryDto(final PageRevision revision, final Map<UUID, String> userNames) {
        final Map<String, String> titles = new TreeMap<>();
        revision.getTranslations().properties()
                .forEach(entry -> titles.put(entry.getKey(), entry.getValue().path(PageRevision.TITLE).asString()));
        return new RevisionSummaryDto(revision.getId(), revision.getReason(), titles, revision.getUserId(),
                revision.getUserId() == null ? null : userNames.get(revision.getUserId()),
                revision.getDateCreated(), revision.getDateModified());
    }

    private RevisionDto toRevisionDto(final PageRevision revision) {
        return new RevisionDto(revision.getId(), revision.getReason(), revision.getTranslations(), revision.getContent(),
                revision.getUserId(), revision.getDateCreated(), revision.getDateModified());
    }
}
