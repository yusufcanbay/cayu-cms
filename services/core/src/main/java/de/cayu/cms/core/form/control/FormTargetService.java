package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Map;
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
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.form.boundary.FormTargetDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * More targets of a form, besides its own recipient and webhook: a page chooses one at its form block. Only admins set
 * them up (the resource) and choose them in pages (PageService) — a target typed by anybody could take the answers away. The webhook is set up like
 * the form's own ({@link WebhookSettings}).
 */
@ApplicationScoped
public class FormTargetService {

    @Inject
    FormRepository formRepository;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    WebhookSettings webhookSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<List<FormTargetDto>> list(final UUID formId) {
        return this.form(formId).flatMap(_ -> this.formTargetRepository.ofForm(formId))
                .map(targets -> targets.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<FormTargetDto> create(final UUID formId, final FormTargetDto dto) {
        final Uni<String> checked = this.webhookSettings.checked(dto.webhookUrl());
        return checked
                .flatMap(url -> this.form(formId).flatMap(_ -> {
                    final FormTarget target = new FormTarget();
                    target.setFormId(formId);
                    this.apply(target, dto, url);
                    return this.formTargetRepository.persist(target);
                }))
                .call(target -> this.auditService.record(AuditAction.CREATED, AuditEntity.FORM_TARGET, target.getId(), target.getName()))
                .invoke(target -> Log.infof("form %s: target %s created", formId, target.getId()))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<FormTargetDto> update(final UUID formId, final UUID targetId, final FormTargetDto dto) {
        final Uni<String> checked = this.webhookSettings.checked(dto.webhookUrl());
        return checked
                .flatMap(url -> this.target(formId, targetId).invoke(target -> this.apply(target, dto, url)))
                .call(target -> this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM_TARGET, targetId, target.getName()))
                .invoke(_ -> Log.infof("form %s: target %s updated", formId, targetId))
                .map(this::toDto);
    }

    /** Not while a page still sends its answers there — that page would quietly go back to the form's own target. */
    @WithTransaction
    public Uni<Void> delete(final UUID formId, final UUID targetId) {
        final String needle = "\"" + targetId + "\"";
        return this.target(formId, targetId)
                .call(_ -> this.pageRepository.refuseWhileMentioned(needle, "form.targetInUse"))
                .call(_ -> this.formTargetRepository.deleteRow(targetId))
                .call(target -> this.auditService.record(AuditAction.DELETED, AuditEntity.FORM_TARGET, targetId, target.getName()))
                .invoke(_ -> Log.infof("form %s: target %s deleted", formId, targetId))
                .replaceWithVoid();
    }

    @WithTransaction
    public Uni<FormTargetDto> newSecret(final UUID formId, final UUID targetId) {
        return this.target(formId, targetId)
                .invoke(this.webhookSettings::newSecret)
                .call(target -> this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM_TARGET, targetId, target.getName()))
                .invoke(_ -> Log.infof("form %s: target %s has a new webhook key", formId, targetId))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<Map<String, Integer>> test(final UUID formId, final UUID targetId) {
        final Uni<SiteLanguages> languages = this.siteSettingsService.languages();
        return languages.flatMap(found -> this.form(formId)
                .flatMap(form -> this.target(formId, targetId).flatMap(target -> this.webhookSettings.test(form, target, found.defaultLanguage()))));
    }

    private void apply(final FormTarget target, final FormTargetDto dto, final String url) {
        target.setName(dto.name().strip());
        target.setRecipientEmail(dto.recipientEmail().strip());
        this.webhookSettings.apply(target, url, dto.auth());
    }

    private Uni<Form> form(final UUID formId) {
        return this.formRepository.findById(formId).onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<FormTarget> target(final UUID formId, final UUID targetId) {
        return this.formTargetRepository.ofForm(formId, targetId).onItem().ifNull().failWith(NotFoundException::new);
    }

    private FormTargetDto toDto(final FormTarget target) {
        return new FormTargetDto(target.getId(), target.getName(), target.getRecipientEmail(), target.getWebhookUrl(), this.webhookSettings.auth(target),
                this.webhookSettings.secret(target), this.webhookSettings.allowsPrivate());
    }
}
