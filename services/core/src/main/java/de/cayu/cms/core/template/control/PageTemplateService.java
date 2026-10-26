package de.cayu.cms.core.template.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.template.boundary.PageTemplateCreateDto;
import de.cayu.cms.core.template.boundary.PageTemplateDto;
import de.cayu.cms.core.template.entity.PageTemplate;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

/**
 * Page templates: the built-in ones ({@link BuiltInTemplates}) and own ones saved from a page. A new page gets a copy of
 * the template's blocks; translatable texts only in the language views switched on for the website.
 */
@ApplicationScoped
public class PageTemplateService {

    private static final String AUDIT_TYPE = "PageTemplate";
    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    @Inject
    BuiltInTemplates builtInTemplates;

    @Inject
    PageTemplateRepository pageTemplateRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    AuditService auditService;

    /** Built-in templates first (in their fixed order), then own ones by name. */
    @WithTransaction
    public Uni<List<PageTemplateDto>> findAll() {
        return this.pageTemplateRepository.listAll().map(own -> {
            final List<PageTemplateDto> result = new ArrayList<>();
            this.builtInTemplates.all().forEach((id, content) -> result.add(new PageTemplateDto(id, true, null, this.types(content))));
            own.stream()
                    .sorted(Comparator.comparing(template -> template.getName().toLowerCase()))
                    .forEach(template -> result.add(this.toDto(template)));
            return result;
        });
    }

    /** The page's current draft (blocks and texts) as a new template. */
    @WithTransaction
    public Uni<PageTemplateDto> create(final PageTemplateCreateDto dto) {
        return this.pageRepository.findById(dto.pageId())
                .onItem().ifNull().failWith(NotFoundException::new)
                .flatMap(page -> {
                    final PageTemplate template = new PageTemplate();
                    template.setName(dto.name().strip());
                    template.setContent(page.getContent().deepCopy());
                    return this.pageTemplateRepository.persist(template);
                })
                .call(template -> this.auditService.record(AuditAction.CREATED, AUDIT_TYPE, template.getId(), template.getName()))
                .invoke(template -> Log.infof("page template %s saved", template.getId()))
                .map(this::toDto);
    }

    /** Only own templates can be deleted; pages made from it keep their blocks. */
    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.pageTemplateRepository.findById(id)
                .onItem().ifNull().failWith(NotFoundException::new)
                // a delete statement, not removing the entity: Hibernate Reactive's entity delete fails when two
                // requests delete at the same time (HR000069); dependent rows go by ON DELETE in the database
                .call(template -> this.pageTemplateRepository.delete("id = ?1", id))
                .call(template -> this.auditService.record(AuditAction.DELETED, AUDIT_TYPE, id, template.getName()))
                .replaceWithVoid();
    }

    /**
     * Blocks for a new page from template {@code id} (built-in word or own UUID), texts only in {@code views}.
     * Not inside its own transaction — called from the page's.
     */
    public Uni<JsonNode> contentFor(final String id, final Collection<String> views) {
        final Uni<JsonNode> content = UUID_PATTERN.matcher(id).matches()
                ? this.pageTemplateRepository.findById(UUID.fromString(id)).map(template -> template != null ? template.getContent() : null)
                : Uni.createFrom().item(this.builtInTemplates.find(id).orElse(null));
        return content.map(found -> {
            if (found == null) {
                throw ApiErrors.badRequest("page.templateNotFound");
            }
            final JsonNode copy = found.deepCopy();
            for (final JsonNode block : copy.path("blocks")) {
                this.componentRegistry.find(block.path("type").asText())
                        .ifPresent(schema -> this.onlyViews(schema.fields(), block.get("data"), views));
            }
            return copy;
        });
    }

    /** Removes texts of language views the website does not have (e.g. the English samples on a German-only site). */
    private void onlyViews(final Map<String, FieldSchema> fields, final JsonNode data, final Collection<String> views) {
        if (data == null || !data.isObject()) {
            return;
        }
        final ObjectNode values = (ObjectNode) data;
        fields.forEach((name, field) -> {
            final JsonNode value = values.get(name);
            if (value == null) {
                return;
            }
            if (field.kind() == FieldKind.LIST && value.isArray()) {
                for (final JsonNode item : (ArrayNode) value) {
                    this.onlyViews(field.fields(), item, views);
                }
            } else if (field.translatable() && value.isObject()) {
                ((ObjectNode) value).retain(views);
                if (value.isEmpty()) {
                    values.remove(name);
                }
            }
        });
    }

    private PageTemplateDto toDto(final PageTemplate template) {
        return new PageTemplateDto(template.getId().toString(), false, template.getName(), this.types(template.getContent()));
    }

    private List<String> types(final JsonNode content) {
        return StreamSupport.stream(content.path("blocks").spliterator(), false)
                .map(block -> block.path("type").asText())
                .toList();
    }
}
