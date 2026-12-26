package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.control.PasskeyConfirmation;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.version.control.ParkedSite;

/**
 * Forms for the admin. A form used on a page cannot be deleted.
 */
@ApplicationScoped
public class FormService {


    @Inject
    FormRepository formRepository;

    @Inject
    PasskeyConfirmation confirmation;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    ParkedSite parkedSite;

    /** The forms of the website — while a new version is worked on, of that one: those of the website online are kept apart (ParkedSite). */
    @WithTransaction
    public Uni<List<FormDto>> findAll() {
        final Uni<List<FormTarget>> targets = this.formTargetRepository.listOldestFirst();
        final Uni<Optional<ParkedSite.Parked>> parked = this.parkedSite.find();
        return parked.flatMap(found -> targets.flatMap(all -> this.formRepository.listByNameBut(found.map(ParkedSite.Parked::forms).orElse(Set.of()))
                .map(forms -> forms.stream().map(form -> this.toDto(form, all)).toList())));
    }

    @WithTransaction
    public Uni<FormDto> findById(final UUID id) {
        return this.find(id).flatMap(this::withTargets);
    }

    @WithTransaction
    public Uni<FormDto> create(final FormSaveDto dto) {
        return this.validated(dto)
                .flatMap(form -> this.formRepository.persist(form))
                .call(form -> this.auditService.record(AuditAction.CREATED, AuditEntity.FORM, form.getId(), form.getName()))
                .invoke(form -> Log.infof("form %s created", form.getId()))
                .flatMap(this::withTargets);
    }

    @WithTransaction
    public Uni<FormDto> update(final UUID id, final FormSaveDto dto) {
        return this.validated(dto)
                .flatMap(valid -> this.find(id)
                        .invoke(form -> refuseIfChangedMeanwhile(form, dto.version()))
                        // where the answers go is protected like the delivery: a new recipient needs a confirmation
                        .call(form -> Objects.equals(form.getRecipientEmail(), valid.getRecipientEmail())
                                ? Uni.createFrom().voidItem() : this.confirmation.require())
                        .invoke(form -> {
                            form.setName(valid.getName());
                            form.setRecipientEmail(valid.getRecipientEmail());
                            form.setDefinition(valid.getDefinition());
                        }))
                .call(form -> this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM, id, form.getName()))
                .call(_ -> this.formRepository.flush())
                .invoke(_ -> Log.infof("form %s updated", id))
                .flatMap(this::withTargets);
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.find(id)
                .call(_ -> this.pageRepository.refuseWhileMentioned(id, "form.inUse"))
                .call(_ -> this.formRepository.deleteRow(id))
                .call(form -> this.auditService.record(AuditAction.DELETED, AuditEntity.FORM, id, form.getName()))
                .invoke(_ -> Log.infof("form %s deleted", id))
                .replaceWithVoid();
    }

    private static void refuseIfChangedMeanwhile(final Form form, final Long version) {
        if (version != null && !version.equals(form.getVersion())) {
            throw ApiErrors.conflict("versionConflict");
        }
    }

    private Uni<Form> validated(final FormSaveDto dto) {
        return this.siteSettingsService.languages().map(languages -> {
            final Form form = new Form();
            form.setName(dto.name().strip());
            form.setRecipientEmail(TextRules.strippedOrNull(dto.recipientEmail()));
            form.setDefinition(FormDefinition.validate(dto.definition(), languages.views()));
            return form;
        });
    }

    private Uni<Form> find(final UUID id) {
        return this.formRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<FormDto> withTargets(final Form form) {
        return this.formTargetRepository.ofForm(form.getId()).map(targets -> this.toDto(form, targets));
    }

    private FormDto toDto(final Form form, final List<FormTarget> targets) {
        final List<FormDto.Target> own = targets.stream()
                .filter(target -> target.getFormId().equals(form.getId()))
                .map(target -> new FormDto.Target(target.getId(), target.getName()))
                .toList();
        return new FormDto(form.getId(), form.getName(), form.getRecipientEmail(), form.getDefinition(), form.getVersion(), own);
    }
}
