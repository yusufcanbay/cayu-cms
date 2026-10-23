package de.cayu.cms.core.content.control;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageType;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class PageRepository implements PanacheRepositoryBase<Page, UUID> {

    public Uni<Page> findBySlug(final PageType type, final String language, final String slug) {
        return this.find("type = ?1 and language = ?2 and slug = ?3", type, language, slug).firstResult();
    }

    /** All pages, or only those of one type if {@code type} is set; sorted by type and title. */
    public Uni<List<Page>> findAllSorted(final PageType type) {
        if (type == null) {
            return this.find("order by type, lower(title), id").list();
        }
        return this.find("type = ?1 order by lower(title), id", type).list();
    }

    /** Whether another page (not {@code excludeId}) already uses this address. */
    public Uni<Boolean> isSlugTaken(final PageType type, final String language, final String slug, final UUID excludeId) {
        if (excludeId == null) {
            return this.count("type = ?1 and language = ?2 and slug = ?3", type, language, slug).map(count -> count > 0);
        }
        return this.count("type = ?1 and language = ?2 and slug = ?3 and id <> ?4", type, language, slug, excludeId)
                .map(count -> count > 0);
    }
}
