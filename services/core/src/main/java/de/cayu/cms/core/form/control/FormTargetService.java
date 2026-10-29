package de.cayu.cms.core.form.control;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.form.boundary.FormTargetDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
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
 * More targets of a form, besides its own recipient and webhook: a page chooses one at its form block. Only admins set
 * them up (the resource) and choose them in pages (PageService) — a target typed by anybody could take the answers away.
 */
@ApplicationScoped
public class FormTargetService {

    private static final String AUDIT_TYPE = "FormTarget";

    @Inject
    FormRepository formRepository;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    PageRepository pageRepository;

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
    public Uni<List<FormTargetDto>> list(final UUID formId) {
        return this.form(formId).flatMap(form -> this.formTargetRepository.ofForm(formId))
                .map(targets -> targets.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<FormTargetDto> create(final UUID formId, final FormTargetDto dto) {
        return this.checked(dto)
                .flatMap(url -> this.form(formId).flatMap(form -> {
                    final FormTarget target = new FormTarget();
                    target.setFormId(formId);
                    this.apply(target, dto, url);
                    return this.formTargetRepository.persist(target);
                }))
                .call(target -> this.auditService.record(AuditAction.CREATED, AUDIT_TYPE, target.getId(), target.getName()))
                .invoke(target -> Log.infof("form %s: target %s created", formId, target.getId()))
                .map(this::toDto);
    }

    @WithTransaction
    public Uni<FormTargetDto> update(final UUID formId, final UUID targetId, final FormTargetDto dto) {
        return this.checked(dto)
                .flatMap(url -> this.target(formId, targetId).invoke(target -> this.apply(target, dto, url)))
                .call(target -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, targetId, target.getName()))
                .invoke(target -> Log.infof("form %s: target %s updated", formId, targetId))
                .map(this::toDto);
    }

    /** Not while a page still sends its answers there — that page would quietly go back to the form's own target. */
    @WithTransaction
    public Uni<Void> delete(final UUID formId, final UUID targetId) {
        final String needle = "\"" + targetId + "\"";
        return this.target(formId, targetId)
                .call(target -> this.pageRepository.listAll().invoke(pages -> {
                    if (pages.stream().anyMatch(page -> page.getContent().toString().contains(needle)
                            || (page.getPublishedContent() != null && page.getPublishedContent().toString().contains(needle)))) {
                        throw ApiErrors.conflict("form.targetInUse");
                    }
                }))
                .call(target -> this.formTargetRepository.delete("id = ?1", targetId))
                .call(target -> this.auditService.record(AuditAction.DELETED, AUDIT_TYPE, targetId, target.getName()))
                .invoke(target -> Log.infof("form %s: target %s deleted", formId, targetId))
                .replaceWithVoid();
    }

    @WithTransaction
    public Uni<FormTargetDto> newSecret(final UUID formId, final UUID targetId) {
        return this.target(formId, targetId)
                .invoke(target -> {
                    if (target.getWebhookUrl() == null) {
                        throw ApiErrors.badRequest("form.webhookMissing");
                    }
                    target.setWebhookSecret(this.sealed(WebhookSender.newSecret()));
                })
                .invoke(target -> Log.infof("form %s: target %s has a new webhook key", formId, targetId))
                .map(this::toDto);
    }

    /** A sending with made-up answers to the target's webhook — its status code, or why it did not take it. */
    @WithTransaction
    public Uni<Map<String, Integer>> test(final UUID formId, final UUID targetId) {
        return this.siteSettingsService.languages().flatMap(languages -> this.form(formId)
                .flatMap(form -> this.target(formId, targetId).flatMap(target -> this.testSend(form, target, languages.defaultLanguage()))));
    }

    private Uni<Map<String, Integer>> testSend(final Form form, final FormTarget target, final String language) {
        final String secret = this.secretBox.open(target.getWebhookSecret());
        if (target.getWebhookUrl() == null || secret == null) {
            return Uni.createFrom().failure(ApiErrors.badRequest("form.webhookMissing"));
        }
        final List<FormSubmissionService.Answer> answers = this.formSubmissionService.sampleAnswers(form, language);
        final UUID delivery = UUID.randomUUID();
        final String body = this.formSubmissionService.payload(form, answers, language, language, delivery);
        final WebhookAuth auth = WebhookAuth.opened(this.secretBox, target.getWebhookAuth());
        return this.webhookSender.send(target.getWebhookUrl(), secret, auth, delivery, body)
                .map(status -> Map.of("status", status))
                .onFailure(WebhookSender.Refused.class).transform(error -> this.explained((WebhookSender.Refused) error));
    }

    /** The webhook address checked (https to the internet unless allowed) — null when there is none. */
    private Uni<String> checked(final FormTargetDto dto) {
        final String url = dto.webhookUrl() == null || dto.webhookUrl().isBlank() ? null : dto.webhookUrl().strip();
        if (url == null) {
            return Uni.createFrom().nullItem();
        }
        return this.webhookSender.problem(url).map(problem -> {
            if (problem != null) {
                throw ApiErrors.badRequest(problem);
            }
            return url;
        });
    }

    private void apply(final FormTarget target, final FormTargetDto dto, final String url) {
        final WebhookAuth saved = WebhookAuth.opened(this.secretBox, target.getWebhookAuth());
        final boolean sameServer = WebhookSender.sameServer(target.getWebhookUrl(), url);
        final WebhookAuth auth = url == null ? null : WebhookAuth.of(dto.auth(), saved, sameServer);
        target.setName(dto.name().strip());
        target.setRecipientEmail(dto.recipientEmail().strip());
        target.setWebhookUrl(url);
        target.setWebhookAuth(auth == null ? null : auth.sealed(this.secretBox));
        if (url == null) {
            target.setWebhookSecret(null);
        } else if (this.secretBox.open(target.getWebhookSecret()) == null) {
            target.setWebhookSecret(this.sealed(WebhookSender.newSecret()));
        }
    }

    private RuntimeException explained(final WebhookSender.Refused error) {
        Log.warnf("test sending to a target's webhook failed (%s): %s", error.code(), error.getMessage());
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

    private Uni<Form> form(final UUID formId) {
        return this.formRepository.findById(formId).onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<FormTarget> target(final UUID formId, final UUID targetId) {
        return this.formTargetRepository.ofForm(formId, targetId).onItem().ifNull().failWith(NotFoundException::new);
    }

    private FormTargetDto toDto(final FormTarget target) {
        final WebhookAuthDto auth = WebhookAuth.toDto(WebhookAuth.opened(this.secretBox, target.getWebhookAuth()));
        return new FormTargetDto(target.getId(), target.getName(), target.getRecipientEmail(), target.getWebhookUrl(), auth,
                this.secretBox.open(target.getWebhookSecret()), this.webhookSender.allowsPrivate());
    }
}
