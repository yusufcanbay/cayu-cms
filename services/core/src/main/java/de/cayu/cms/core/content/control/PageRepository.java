package de.cayu.cms.core.content.control;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageType;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class PageRepository implements PanacheRepositoryBase<Page, UUID> {

    public Uni<Page> findBySlug(final PageType type, final String language, final String slug) {
        return this.find("type = ?1 and language = ?2 and slug = ?3", type, language, slug).firstResult();
    }
}
