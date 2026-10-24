package de.cayu.cms.core.template.control;

import de.cayu.cms.core.template.entity.PageTemplate;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class PageTemplateRepository implements PanacheRepositoryBase<PageTemplate, UUID> {
}
