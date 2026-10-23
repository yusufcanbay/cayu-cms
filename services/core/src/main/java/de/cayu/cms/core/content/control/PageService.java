package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.boundary.PageUpdateDto;
import de.cayu.cms.core.content.boundary.RevisionDto;
import de.cayu.cms.core.content.boundary.RevisionSummaryDto;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pages: drafts, publishing, revisions. Every change writes a revision snapshot and an audit event in the
 * same transaction.
 */
@ApplicationScoped
public class PageService {

    private static final String DEFAULT_LANGUAGE = "de";
    private static final String AUDIT_TYPE = "Page";
    /** Folders of the public site that a page must not shadow (stylesheets/fonts, blog posts). */
    private static final Set<String> RESERVED_PAGE_SLUGS = Set.of("assets", "blog");

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    PageContentValidator contentValidator;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithTransaction
    public Uni<List<PageSummaryDto>> findAll(final PageType type) {
        return this.pageRepository.findAllSorted(type)
                .map(pages -> pages.stream().map(this::toSummaryDto).toList());
    }

    @WithTransaction
    public Uni<PageDto> findById(final UUID id) {
        return this.findPage(id).map(this::toDto);
    }

    @WithTransaction
    public Uni<PageDto> create(final PageCreateDto dto) {
        final JsonNode content = dto.content() != null ? dto.content() : this.emptyContent();
        this.contentValidator.validate(content);
        final String language = dto.language() != null ? dto.language() : DEFAULT_LANGUAGE;
        return this.ensureSlugFree(dto.type(), language, dto.slug(), null)
                .flatMap(ignored -> {
                    final Page page = new Page();
                    page.setType(dto.type());
                    page.setSlug(dto.slug());
                    page.setLanguage(language);
                    page.setTitle(dto.title().strip());
                    page.setDescription(this.blankToNull(dto.description()));
                    page.setStatus(PageStatus.DRAFT);
                    page.setContent(content);
                    return this.pageRepository.persist(page);
                })
                .call(page -> this.snapshot(page, RevisionReason.SAVED, AuditAction.CREATED))
                .invoke(page -> Log.infof("page %s created", page.getId()))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<PageDto> update(final UUID id, final PageUpdateDto dto) {
        this.contentValidator.validate(dto.content());
        return this.findPage(id)
                .invoke(page -> {
                    if (!page.getVersion().equals(dto.version())) {
                        throw ApiErrors.conflict("versionConflict");
                    }
                })
                .call(page -> this.ensureSlugFree(page.getType(), dto.language(), dto.slug(), page.getId()))
                .invoke(page -> {
                    page.setSlug(dto.slug());
                    page.setLanguage(dto.language());
                    page.setTitle(dto.title().strip());
                    page.setDescription(this.blankToNull(dto.description()));
                    page.setContent(dto.content());
                })
                .call(page -> this.snapshot(page, RevisionReason.SAVED, AuditAction.UPDATED))
                .invoke(page -> Log.infof("page %s updated", id))
                .map(this::toDto);
    }

    /** Copies the draft to the published state. */
    @WithTransaction
    public Uni<PageDto> publish(final UUID id) {
        return this.findPage(id)
                .invoke(page -> {
                    page.setPublishedTitle(page.getTitle());
                    page.setPublishedDescription(page.getDescription());
                    page.setPublishedContent(page.getContent().deepCopy());
                    page.setPublishedAt(Instant.now());
                    page.setStatus(PageStatus.PUBLISHED);
                })
                .call(page -> this.snapshot(page, RevisionReason.PUBLISHED, AuditAction.PUBLISHED))
                .invoke(page -> Log.infof("page %s published", id))
                .map(this::toDto);
    }

    /** Takes the page off the public site; the draft stays. */
    @WithTransaction
    public Uni<PageDto> unpublish(final UUID id) {
        return this.findPage(id)
                .invoke(page -> {
                    page.setPublishedTitle(null);
                    page.setPublishedDescription(null);
                    page.setPublishedContent(null);
                    page.setPublishedAt(null);
                    page.setStatus(PageStatus.DRAFT);
                })
                .call(page -> this.auditService.record(AuditAction.UNPUBLISHED, AUDIT_TYPE, page.getId()))
                .call(page -> this.pageRepository.flush())
                .invoke(page -> Log.infof("page %s unpublished", id))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.findPage(id)
                .call(page -> this.pageRepository.delete(page))
                .call(page -> this.auditService.record(AuditAction.DELETED, AUDIT_TYPE, id))
                .invoke(page -> Log.infof("page %s deleted", id))
                .replaceWithVoid();
    }

    @WithTransaction
    public Uni<List<RevisionSummaryDto>> findRevisions(final UUID pageId) {
        return this.findPage(pageId)
                .flatMap(page -> this.pageRevisionRepository.findByPage(pageId))
                .map(revisions -> revisions.stream().map(this::toRevisionSummaryDto).toList());
    }

    @WithTransaction
    public Uni<RevisionDto> findRevision(final UUID pageId, final UUID revisionId) {
        return this.findRevisionOfPage(pageId, revisionId).map(this::toRevisionDto);
    }

    /** Puts an earlier state back into the draft; publishing it is a separate step. */
    @WithTransaction
    public Uni<PageDto> restore(final UUID pageId, final UUID revisionId) {
        return this.findRevisionOfPage(pageId, revisionId)
                .map(revision -> {
                    final Page page = revision.getPage();
                    page.setTitle(revision.getTitle());
                    page.setDescription(revision.getDescription());
                    page.setContent(revision.getContent().deepCopy());
                    return page;
                })
                .call(page -> this.snapshot(page, RevisionReason.RESTORED, AuditAction.RESTORED))
                .invoke(page -> Log.infof("page %s restored from revision %s", pageId, revisionId))
                .map(this::toDto);
    }

    private Uni<Page> findPage(final UUID id) {
        return this.pageRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<PageRevision> findRevisionOfPage(final UUID pageId, final UUID revisionId) {
        return this.pageRevisionRepository.find("from PageRevision r join fetch r.page where r.id = ?1 and r.page.id = ?2",
                        revisionId, pageId)
                .firstResult()
                .onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<Void> ensureSlugFree(final PageType type, final String language, final String slug, final UUID excludeId) {
        if (type == PageType.PAGE && RESERVED_PAGE_SLUGS.contains(slug)) {
            return Uni.createFrom().failure(ApiErrors.badRequest("page.slugReserved"));
        }
        return this.pageRepository.isSlugTaken(type, language, slug, excludeId)
                .invoke(taken -> {
                    if (taken) {
                        throw ApiErrors.conflict("page.slugTaken");
                    }
                })
                .replaceWithVoid();
    }

    /** Writes revision + audit event and flushes, so the returned version is the new one. */
    private Uni<Void> snapshot(final Page page, final RevisionReason reason, final AuditAction action) {
        // user id follows with the login (phase 3)
        return this.pageRepository.flush()
                .call(() -> this.pageRevisionRepository.persist(PageRevision.of(page, reason, null)))
                .call(() -> this.auditService.record(action, AUDIT_TYPE, page.getId()))
                .call(() -> this.pageRepository.flush())
                .replaceWithVoid();
    }

    private JsonNode emptyContent() {
        return this.objectMapper.createObjectNode().set("blocks", this.objectMapper.createArrayNode());
    }

    private String blankToNull(final String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

    private PageDto toDto(final Page page) {
        return new PageDto(page.getId(), page.getType(), page.getSlug(), page.getLanguage(), page.getTitle(),
                page.getDescription(), page.getStatus(), page.hasUnpublishedChanges(), page.getContent(),
                page.getPublishedAt(), page.getDateModified(), page.getVersion());
    }

    private PageSummaryDto toSummaryDto(final Page page) {
        return new PageSummaryDto(page.getId(), page.getType(), page.getSlug(), page.getLanguage(), page.getTitle(),
                page.getStatus(), page.hasUnpublishedChanges(), page.getPublishedAt(), page.getDateModified());
    }

    private RevisionSummaryDto toRevisionSummaryDto(final PageRevision revision) {
        return new RevisionSummaryDto(revision.getId(), revision.getReason(), revision.getTitle(),
                revision.getUserId(), revision.getDateCreated());
    }

    private RevisionDto toRevisionDto(final PageRevision revision) {
        return new RevisionDto(revision.getId(), revision.getReason(), revision.getTitle(), revision.getDescription(),
                revision.getContent(), revision.getUserId(), revision.getDateCreated());
    }
}
