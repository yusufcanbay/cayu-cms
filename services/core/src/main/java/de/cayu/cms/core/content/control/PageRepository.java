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

    /** Page whose given language view uses this slug. */
    public Uni<Page> findBySlug(final PageType type, final String language, final String slug) {
        return this.find("select p from Page p join p.translations t where p.type = ?1 and key(t) = ?2 and t.slug = ?3",
                type, language, slug).firstResult();
    }

    /** All pages, or only those of one type if {@code type} is set; oldest first. */
    public Uni<List<Page>> findAllSorted(final PageType type) {
        if (type == null) {
            return this.find("select distinct p from Page p left join fetch p.translations order by p.type, p.id").list();
        }
        return this.find("select distinct p from Page p left join fetch p.translations where p.type = ?1 order by p.id", type)
                .list();
    }

    /** Whether another page (not {@code excludeId}) already uses this address in this language. */
    public Uni<Boolean> isSlugTaken(final PageType type, final String language, final String slug, final UUID excludeId) {
        final String query = "from Page p join p.translations t where p.type = ?1 and key(t) = ?2 and t.slug = ?3";
        if (excludeId == null) {
            return this.count(query, type, language, slug).map(count -> count > 0);
        }
        return this.count(query + " and p.id <> ?4", type, language, slug, excludeId).map(count -> count > 0);
    }
}
