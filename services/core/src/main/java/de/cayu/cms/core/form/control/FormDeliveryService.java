package de.cayu.cms.core.form.control;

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
import de.cayu.cms.core.form.boundary.FormDeliveryDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Where the answers of a form go — by mail, or as signed JSON to a webhook — set apart from the form itself. The webhook is set up like the one of
 * a target ({@link WebhookSettings}); here only the form is found, logged and recorded.
 */
@ApplicationScoped
public class FormDeliveryService {

    @Inject
    FormRepository formRepository;

    @Inject
    WebhookSettings webhookSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<FormDeliveryDto> get(final UUID id) {
        return this.find(id).map(this::toDto);
    }

    /** A webhook (checked) — or none: by mail again. */
    @WithTransaction
    public Uni<FormDeliveryDto> save(final UUID id, final FormDeliveryDto dto) {
        final Uni<String> checked = this.webhookSettings.checked(dto.webhookUrl());
        return checked
                .flatMap(url -> this.find(id).invoke(form -> this.webhookSettings.apply(form, url, dto.auth())))
                .call(form -> this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM, id, form.getName()))
                .invoke(form -> Log.infof("form %s: answers go %s", id, form.getWebhookUrl() == null ? "by mail"
                        : form.getWebhookAuth() == null ? "to a webhook" : "to a webhook, with sign-in"))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<FormDeliveryDto> newSecret(final UUID id) {
        return this.find(id)
                .invoke(this.webhookSettings::newSecret)
                .call(form -> this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM, id, form.getName()))
                .invoke(_ -> Log.infof("form %s: new webhook key", id))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<Map<String, Integer>> test(final UUID id) {
        final Uni<SiteLanguages> languages = this.siteSettingsService.languages();
        return languages.flatMap(found -> this.find(id).flatMap(form -> this.webhookSettings.test(form, form, found.defaultLanguage())));
    }

    private Uni<Form> find(final UUID id) {
        return this.formRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private FormDeliveryDto toDto(final Form form) {
        return new FormDeliveryDto(form.getWebhookUrl(), this.webhookSettings.auth(form), this.webhookSettings.secret(form),
                this.webhookSettings.allowsPrivate());
    }
}
