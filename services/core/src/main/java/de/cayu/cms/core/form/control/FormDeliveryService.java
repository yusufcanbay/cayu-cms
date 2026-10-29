package de.cayu.cms.core.form.control;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.form.boundary.FormDeliveryDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.mail.control.SecretBox;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where the answers of a form go — by mail, or as signed JSON to a webhook — set apart from the form itself. The key
 * for the signature is made here when a webhook is set and kept sealed.
 */
@ApplicationScoped
public class FormDeliveryService {

    private static final String AUDIT_TYPE = "Form";

    @Inject
    FormRepository formRepository;

    @Inject
    WebhookSender webhookSender;

    @Inject
    SecretBox secretBox;

    @Inject
    FormSubmissionService formSubmissionService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @WithTransaction
    public Uni<FormDeliveryDto> get(final UUID id) {
        return this.find(id).map(this::toDto);
    }

    /** A webhook (checked: https to the internet unless the installation allows more) — or none: by mail again. */
    @WithTransaction
    public Uni<FormDeliveryDto> save(final UUID id, final FormDeliveryDto dto) {
        final String url = dto.webhookUrl() == null || dto.webhookUrl().isBlank() ? null : dto.webhookUrl().strip();
        final Uni<String> problem = url == null ? Uni.createFrom().nullItem() : this.webhookSender.problem(url);
        return problem
                .invoke(code -> {
                    if (code != null) {
                        throw ApiErrors.badRequest(code);
                    }
                })
                .flatMap(ignored -> this.find(id))
                .invoke(form -> {
                    final WebhookAuth saved = WebhookAuth.opened(this.secretBox, form.getWebhookAuth());
                    final boolean sameServer = WebhookSender.sameServer(form.getWebhookUrl(), url);
                    final WebhookAuth auth = url == null ? null : WebhookAuth.of(dto.auth(), saved, sameServer);
                    form.setWebhookUrl(url);
                    form.setWebhookAuth(auth == null ? null : auth.sealed(this.secretBox));
                    if (url == null) {
                        form.setWebhookSecret(null);
                    } else if (this.secretBox.open(form.getWebhookSecret()) == null) {
                        form.setWebhookSecret(this.sealed(WebhookSender.newSecret()));
                    }
                })
                .call(form -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, id, form.getName()))
                .invoke(form -> Log.infof("form %s: answers go %s", id, url == null ? "by mail"
                        : form.getWebhookAuth() == null ? "to a webhook" : "to a webhook, with sign-in"))
                .map(this::toDto);
    }

    /** A new key — the old one stops working at once (e.g. when it got out). */
    @WithTransaction
    public Uni<FormDeliveryDto> newSecret(final UUID id) {
        return this.find(id)
                .invoke(form -> {
                    if (form.getWebhookUrl() == null) {
                        throw ApiErrors.badRequest("form.webhookMissing");
                    }
                    form.setWebhookSecret(this.sealed(WebhookSender.newSecret()));
                })
                .call(form -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, id, form.getName()))
                .invoke(form -> Log.infof("form %s: new webhook key", id))
                .map(this::toDto);
    }

    /** A sending with made-up answers to the saved webhook; its status code, or a code saying what went wrong. */
    @WithTransaction
    public Uni<Map<String, Integer>> test(final UUID id) {
        return this.siteSettingsService.languages().flatMap(languages -> this.find(id).flatMap(form -> {
            final String secret = this.secretBox.open(form.getWebhookSecret());
            if (form.getWebhookUrl() == null || secret == null) {
                return Uni.createFrom().failure(ApiErrors.badRequest("form.webhookMissing"));
            }
            final String language = languages.defaultLanguage();
            final List<FormSubmissionService.Answer> answers = this.formSubmissionService.sampleAnswers(form, language);
            final UUID delivery = UUID.randomUUID();
            final String body = this.formSubmissionService.payload(form, answers, language, language, delivery);
            final WebhookAuth auth = WebhookAuth.opened(this.secretBox, form.getWebhookAuth());
            return this.webhookSender.send(form.getWebhookUrl(), secret, auth, delivery, body)
                    .map(status -> Map.of("status", status))
                    .onFailure(WebhookSender.Refused.class).transform(error -> this.explained(id, (WebhookSender.Refused) error));
        }));
    }

    private RuntimeException explained(final UUID id, final WebhookSender.Refused error) {
        Log.warnf("form %s: test sending to the webhook failed (%s): %s", id, error.code(), error.getMessage());
        return "form.webhookStatus".equals(error.code()) || "form.webhookAuth".equals(error.code())
                ? ApiErrors.badRequest(error.code(), Map.of("status", error.getMessage()))
                : ApiErrors.badRequest(error.code());
    }

    private String sealed(final String secret) {
        if (!this.secretBox.canSeal()) {
            throw ApiErrors.badRequest("mail.noKey");
        }
        return this.secretBox.seal(secret);
    }

    private Uni<Form> find(final UUID id) {
        return this.formRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private FormDeliveryDto toDto(final Form form) {
        final WebhookAuthDto auth = WebhookAuth.toDto(WebhookAuth.opened(this.secretBox, form.getWebhookAuth()));
        return new FormDeliveryDto(form.getWebhookUrl(), auth, this.secretBox.open(form.getWebhookSecret()), this.webhookSender.allowsPrivate());
    }
}
