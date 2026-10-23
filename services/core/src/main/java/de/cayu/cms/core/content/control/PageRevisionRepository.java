package de.cayu.cms.core.content.control;

import de.cayu.cms.core.content.entity.PageRevision;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class PageRevisionRepository implements PanacheRepositoryBase<PageRevision, UUID> {

    /** Newest first. */
    public Uni<List<PageRevision>> findByPage(final UUID pageId) {
        return this.find("page.id = ?1 order by dateCreated desc, id desc", pageId).list();
    }
}
