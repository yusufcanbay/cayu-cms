package de.cayu.cms.core.content.control;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.RevisionReason;

@ApplicationScoped
public class PageRevisionRepository implements PanacheRepositoryBase<PageRevision, UUID> {

    /** The versions of one page, newest first (the same time: the later id first). */
    private static final String OF_PAGE_NEWEST_FIRST = "page.id = ?1 order by dateCreated desc, id desc";

    /** Newest first. */
    public Uni<List<PageRevision>> findByPage(final UUID pageId) {
        return this.find(OF_PAGE_NEWEST_FIRST, pageId).list();
    }

    /** Who changed the page last — publishing is no change (ticket #8: nobody hands their own change through); null for the admin token. */
    public Uni<UUID> lastChangedBy(final UUID pageId) {
        final Uni<PageRevision> last = this.find("from PageRevision r where r.page.id = ?1 and r.reason <> ?2 order by r.dateCreated desc, r.id desc", pageId,
                RevisionReason.PUBLISHED).firstResult();
        return last.map(found -> found == null ? null : found.getUserId());
    }

    public Uni<PageRevision> findNewest(final UUID pageId) {
        return this.find(OF_PAGE_NEWEST_FIRST, pageId).firstResult();
    }

    /** The revision only if it belongs to the page, with the page loaded; null otherwise. */
    public Uni<PageRevision> findOfPage(final UUID pageId, final UUID revisionId) {
        return this.find("from PageRevision r join fetch r.page where r.id = ?1 and r.page.id = ?2", revisionId, pageId)
                .firstResult();
    }

    /** The times of an imported version as the export says — persisting sets them to now. */
    public Uni<Integer> keepDates(final UUID id, final Instant created, final Instant modified) {
        return this.update("dateCreated = ?1, dateModified = ?2 where id = ?3", created, modified, id);
    }

    /** All versions of all pages with their page, oldest first — for the export. */
    public Uni<List<PageRevision>> listWithPages() {
        return this.find("from PageRevision r join fetch r.page order by r.dateCreated, r.id").list();
    }
}
