package de.cayu.cms.core.content.control;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.content.entity.PageRevision;

@ApplicationScoped
public class PageRevisionRepository implements PanacheRepositoryBase<PageRevision, UUID> {

    /** The versions of one page, newest first (the same time: the later id first). */
    private static final String OF_PAGE_NEWEST_FIRST = "page.id = ?1 order by dateCreated desc, id desc";

    /** Newest first. */
    public Uni<List<PageRevision>> findByPage(final UUID pageId) {
        return this.find(OF_PAGE_NEWEST_FIRST, pageId).list();
    }

    public Uni<PageRevision> findNewest(final UUID pageId) {
        return this.find(OF_PAGE_NEWEST_FIRST, pageId).firstResult();
    }

    /** The revision only if it belongs to the page, with the page loaded; null otherwise. */
    public Uni<PageRevision> findOfPage(final UUID pageId, final UUID revisionId) {
        return this.find("from PageRevision r join fetch r.page where r.id = ?1 and r.page.id = ?2", revisionId, pageId)
                .firstResult();
    }
}
