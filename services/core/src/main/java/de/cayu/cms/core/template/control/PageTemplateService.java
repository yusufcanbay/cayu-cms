package de.cayu.cms.core.template.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.template.boundary.PageTemplateCreateDto;
import de.cayu.cms.core.template.boundary.PageTemplateDto;
import de.cayu.cms.core.template.entity.PageTemplate;

/**
 * Page templates: the built-in ones ({@link BuiltInTemplates}) and own ones saved from a page. A new page gets a copy of
 * the template's blocks; translatable texts only in the language views switched on for the website.
 */
@ApplicationScoped
public class PageTemplateService {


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
                    .sorted(Comparator.comparing(template -> template.getName().toLowerCase(Locale.ROOT)))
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
                .call(template -> this.auditService.record(AuditAction.CREATED, AuditEntity.PAGE_TEMPLATE, template.getId(), template.getName()))
                .invoke(template -> Log.infof("page template %s saved", template.getId()))
                .map(this::toDto);
    }

    /** Only own templates can be deleted; pages made from it keep their blocks. */
    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.pageTemplateRepository.findById(id)
                .onItem().ifNull().failWith(NotFoundException::new)
                .call(_ -> this.pageTemplateRepository.deleteRow(id))
                .call(template -> this.auditService.record(AuditAction.DELETED, AuditEntity.PAGE_TEMPLATE, id, template.getName()))
                .replaceWithVoid();
    }

    /**
     * Blocks for a new page from template {@code id} (built-in word or own UUID), texts only in {@code views}.
     * Not inside its own transaction — called from the page's.
     */
    private static JsonNode contentOf(final PageTemplate template) {
        return template == null ? null : template.getContent();
    }

    public Uni<JsonNode> contentFor(final String id, final Collection<String> views) {
        // own templates have an id, the built-in ones a name ("kontakt")
        final Uni<JsonNode> content;
        if (TextRules.isUuid(id)) {
            final Uni<PageTemplate> own = this.pageTemplateRepository.findById(UUID.fromString(id));
            content = own.map(PageTemplateService::contentOf);
        } else {
            final JsonNode builtIn = this.builtInTemplates.find(id).orElse(null);
            content = Uni.createFrom().item(builtIn);
        }
        return content.map(found -> {
            if (found == null) {
                throw ApiErrors.badRequest("page.templateNotFound");
            }
            final JsonNode copy = found.deepCopy();
            for (final JsonNode block : copy.path(BlockJson.BLOCKS)) {
                this.componentRegistry.find(block.path(BlockJson.TYPE).asString())
                        .ifPresent(schema -> this.onlyViews(schema.fields(), block.get(BlockJson.DATA), views));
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
                for (final JsonNode item : value) {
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
        return StreamSupport.stream(content.path(BlockJson.BLOCKS).spliterator(), false)
                .map(block -> block.path(BlockJson.TYPE).asString())
                .toList();
    }
}
