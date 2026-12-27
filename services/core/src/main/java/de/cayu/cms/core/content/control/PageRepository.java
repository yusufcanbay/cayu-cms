package de.cayu.cms.core.content.control;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.RowDelete;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

@ApplicationScoped
public class PageRepository implements RowDelete<Page> {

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

    /**
     * Fails with a conflict ({@code code}) while a page — draft or published state — still contains the id of a medium, form or target of a form.
     */
    public Uni<Void> refuseWhileMentioned(final UUID id, final String code) {
        // anywhere in the content, also inside a longer text: a UUID is never part of another one, so nothing else matches — and a use is never
        // missed (a medium, form or target still used must not go)
        final String needle = id.toString();
        // any order: one page that mentions it is enough
        return this.listAll().invoke(pages -> {
            if (pages.stream().anyMatch(page -> mentions(page, needle))) {
                throw ApiErrors.conflict(code);
            }
        }).replaceWithVoid();
    }

    /** Whether a page online contains the id of a medium — a draft that does is not on the website. Anywhere in the content, see {@link #refuseWhileMentioned}. */
    public Uni<Boolean> isMentionedOnline(final UUID id) {
        final String needle = id.toString();
        // any order: one page that mentions it is enough
        return this.listAll().map(pages -> pages.stream().anyMatch(page -> mentionsOnline(page, needle)));
    }

    private static boolean mentions(final Page page, final String needle) {
        return page.getContent().toString().contains(needle) || mentionsOnline(page, needle);
    }

    private static boolean mentionsOnline(final Page page, final String needle) {
        return page.getPublishedContent() != null && page.getPublishedContent().toString().contains(needle);
    }

    /** All pages with their translations, oldest first. */
    public Uni<List<Page>> findAllOldestFirst() {
        return this.find("select distinct p from Page p left join fetch p.translations order by p.dateCreated, p.id").list();
    }

    /**
     * The pages with their translations, oldest first — only the published ones unless {@code drafts}. The database returns rows without an order
     * as it likes: with one, the same content makes the same files (sitemap.xml).
     */
    public Uni<List<Page>> findWithTranslations(final boolean drafts) {
        if (drafts) {
            return this.findAllOldestFirst();
        }
        return this.find("select distinct p from Page p left join fetch p.translations where p.status = ?1 order by p.dateCreated, p.id", PageStatus.PUBLISHED).list();
    }

    /** How many pages are online. */
    public Uni<Long> countPublished() {
        return this.count("status", PageStatus.PUBLISHED);
    }

    public Uni<Long> countByIds(final Collection<UUID> ids) {
        return this.count("id in ?1", ids);
    }
}
