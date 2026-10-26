package de.cayu.cms.core.form.control;

import io.quarkus.logging.Log;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.List;
import java.util.UUID;

/**
 * Forms for the admin. A form used on a page cannot be deleted.
 */
@ApplicationScoped
public class FormService {

    private static final String AUDIT_TYPE = "Form";

    @Inject
    FormRepository formRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<List<FormDto>> findAll() {
        return this.formRepository.find("order by name").list().map(forms -> forms.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<FormDto> findById(final UUID id) {
        return this.find(id).map(this::toDto);
    }

    @WithTransaction
    public Uni<FormDto> create(final FormSaveDto dto) {
        return this.validated(dto)
                .flatMap(form -> this.formRepository.persist(form))
                .call(form -> this.auditService.record(AuditAction.CREATED, AUDIT_TYPE, form.getId(), form.getName()))
                .invoke(form -> Log.infof("form %s created", form.getId()))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<FormDto> update(final UUID id, final FormSaveDto dto) {
        return this.validated(dto)
                .flatMap(valid -> this.find(id).invoke(form -> {
                    form.setName(valid.getName());
                    form.setRecipientEmail(valid.getRecipientEmail());
                    form.setDefinition(valid.getDefinition());
                }))
                .call(form -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, id, form.getName()))
                .call(form -> this.formRepository.flush())
                .invoke(form -> Log.infof("form %s updated", id))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        final String needle = id.toString();
        return this.find(id)
                .call(form -> this.pageRepository.listAll().invoke(pages -> {
                    if (pages.stream().anyMatch(page -> page.getContent().toString().contains(needle)
                            || (page.getPublishedContent() != null && page.getPublishedContent().toString().contains(needle)))) {
                        throw ApiErrors.conflict("form.inUse");
                    }
                }))
                // a delete statement, not removing the entity: Hibernate Reactive's entity delete fails when two
                // requests delete at the same time (HR000069); dependent rows go by ON DELETE in the database
                .call(form -> this.formRepository.delete("id = ?1", id))
                .call(form -> this.auditService.record(AuditAction.DELETED, AUDIT_TYPE, id, form.getName()))
                .invoke(form -> Log.infof("form %s deleted", id))
                .replaceWithVoid();
    }

    private Uni<Form> validated(final FormSaveDto dto) {
        return this.siteSettingsService.languages().map(languages -> {
            final Form form = new Form();
            form.setName(dto.name().strip());
            form.setRecipientEmail(dto.recipientEmail().strip());
            form.setDefinition(FormDefinition.validate(dto.definition(), languages.views()));
            return form;
        });
    }

    private Uni<Form> find(final UUID id) {
        return this.formRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private FormDto toDto(final Form form) {
        return new FormDto(form.getId(), form.getName(), form.getRecipientEmail(), form.getDefinition(), form.getVersion());
    }
}
