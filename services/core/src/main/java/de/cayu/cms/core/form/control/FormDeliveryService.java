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
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormWebhook;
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
    FormWebhookRepository formWebhookRepository;

    @Inject
    WebhookSettings webhookSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<FormDeliveryDto> get(final UUID id) {
        return this.find(id).flatMap(_ -> this.webhook(id)).map(this::toDto);
    }

    /** A webhook (checked) — or none: by mail again. */
    @WithTransaction
    public Uni<FormDeliveryDto> save(final UUID id, final FormDeliveryDto dto) {
        final Uni<String> checked = this.webhookSettings.checked(dto.webhookUrl());
        return checked.flatMap(url -> this.find(id).flatMap(form -> this.saved(id, url, dto.auth()).call(() -> this.recordChange(form))))
                .invoke(webhook -> Log.infof("form %s: answers go %s", id, way(webhook)))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<FormDeliveryDto> newSecret(final UUID id) {
        return this.find(id)
                .flatMap(form -> this.webhook(id).invoke(this.webhookSettings::newSecret).call(() -> this.recordChange(form)))
                .invoke(_ -> Log.infof("form %s: new webhook key", id))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<Map<String, Integer>> test(final UUID id) {
        final Uni<SiteLanguages> languages = this.siteSettingsService.languages();
        return languages.flatMap(found -> this.find(id)
                .flatMap(form -> this.webhook(id).flatMap(webhook -> this.webhookSettings.test(form, webhook, found.defaultLanguage()))));
    }

    /** No address: the row goes, with its key and sign-in. */
    private Uni<FormWebhook> saved(final UUID id, final String url, final WebhookAuthDto auth) {
        if (url == null) {
            return this.formWebhookRepository.deleteRow(id).map(_ -> FormWebhook.emptyFor(id));
        }
        return this.webhook(id)
                .invoke(webhook -> this.webhookSettings.apply(webhook, url, auth))
                .flatMap(this.formWebhookRepository::persist);
    }

    private static String way(final FormWebhook webhook) {
        if (webhook.getWebhookUrl() == null) {
            return "by mail";
        }
        if (webhook.getWebhookAuth() == null) {
            return "to a webhook";
        }
        return "to a webhook, with sign-in";
    }

    private Uni<Void> recordChange(final Form form) {
        return this.auditService.record(AuditAction.UPDATED, AuditEntity.FORM, form.getId(), form.getName());
    }

    private Uni<Form> find(final UUID id) {
        return this.formRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    /** The webhook of the form — without one an empty one, not stored. */
    private Uni<FormWebhook> webhook(final UUID id) {
        return this.formWebhookRepository.findById(id).onItem().ifNull().continueWith(() -> FormWebhook.emptyFor(id));
    }

    private FormDeliveryDto toDto(final FormWebhook webhook) {
        return new FormDeliveryDto(webhook.getWebhookUrl(), this.webhookSettings.auth(webhook), this.webhookSettings.secret(webhook),
                this.webhookSettings.allowsPrivate());
    }
}
