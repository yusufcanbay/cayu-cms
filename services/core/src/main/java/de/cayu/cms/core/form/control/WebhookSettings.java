package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.WebhookFields;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * The webhook of a form and of its targets, set up the same way: the address checked, the sign-in kept, a key for the signature, a test sending.
 * Once for both on purpose — above all the rule that a saved secret only stays while the address leads to the same server: written twice, one copy
 * could change and a secret go to another server.
 */
@ApplicationScoped
public class WebhookSettings {

    /** A delivery by webhook without a target to send to. */
    private static final String WEBHOOK_MISSING = "form.webhookMissing";

    @Inject
    WebhookSender webhookSender;

    @Inject
    SecretBox secretBox;

    @Inject
    FormSubmissionService formSubmissionService;

    /** The address as given, checked (https to the internet unless the installation allows more) — null when there is none: by mail. */
    public Uni<String> checked(final String given) {
        final String url = TextRules.strippedOrNull(given);
        if (url == null) {
            return Uni.createFrom().nullItem();
        }
        return this.webhookSender.problem(url).map(problem -> {
            if (problem != null) {
                throw ApiErrors.badRequest(WebhookTarget.code(problem));
            }
            return url;
        });
    }

    /**
     * The checked address and the sign-in as given. A secret left empty stays only for the same server; no address takes the key with it; a new
     * address without a key gets one.
     */
    public void apply(final WebhookFields fields, final String url, final WebhookAuthDto given) {
        final WebhookAuth saved = WebhookAuth.opened(this.secretBox, fields.getWebhookAuth());
        final boolean sameServer = WebhookSender.sameServer(fields.getWebhookUrl(), url);
        final WebhookAuth auth = url == null ? null : WebhookAuth.of(given, saved, sameServer);
        fields.setWebhookUrl(url);
        fields.setWebhookAuth(auth == null ? null : auth.sealed(this.secretBox));
        if (url == null) {
            fields.setWebhookSecret(null);
        } else if (this.secretBox.open(fields.getWebhookSecret()) == null) {
            fields.setWebhookSecret(this.secretBox.seal(WebhookSender.newSecret()));
        }
    }

    /** A new key — the old one stops working at once (e.g. when it got out). */
    public void newSecret(final WebhookFields fields) {
        if (fields.getWebhookUrl() == null) {
            throw ApiErrors.badRequest(WEBHOOK_MISSING);
        }
        fields.setWebhookSecret(this.secretBox.seal(WebhookSender.newSecret()));
    }

    /** A sending with made-up answers of the form to the webhook; its status code, or a code saying what went wrong. */
    public Uni<Map<String, Integer>> test(final Form form, final WebhookFields fields, final String language) {
        final String secret = this.secretBox.open(fields.getWebhookSecret());
        if (fields.getWebhookUrl() == null || secret == null) {
            return Uni.createFrom().failure(ApiErrors.badRequest(WEBHOOK_MISSING));
        }
        final List<FormSubmissionService.Answer> answers = this.formSubmissionService.sampleAnswers(form, language);
        final UUID delivery = UUID.randomUUID();
        final String body = this.formSubmissionService.payload(form, answers, language, language, delivery);
        final WebhookAuth auth = WebhookAuth.opened(this.secretBox, fields.getWebhookAuth());
        return this.webhookSender.send(fields.getWebhookUrl(), secret, auth, delivery, body)
                .map(status -> Map.of(ErrorDto.STATUS, status))
                .onFailure(WebhookSender.Refused.class).transform(error -> this.explained(form, fields, error));
    }

    /** For the admin: how CaYu signs in — never the secret itself. */
    public WebhookAuthDto auth(final WebhookFields fields) {
        final WebhookAuth auth = WebhookAuth.opened(this.secretBox, fields.getWebhookAuth());
        return WebhookAuth.toDto(auth);
    }

    /** For the admin: the key the receiver checks the signature with (it must type it in there). */
    public String secret(final WebhookFields fields) {
        return this.secretBox.open(fields.getWebhookSecret());
    }

    /** For the admin: whether addresses in the server's own network may be used. */
    public boolean allowsPrivate() {
        return this.webhookSender.allowsPrivate();
    }

    /** Names the form and whose webhook it was: a target's id — or, for the form's own webhook, the form's id twice. */
    private RuntimeException explained(final Form form, final WebhookFields fields, final WebhookSender.Refused error) {
        Log.warnf("form %s: test sending to webhook %s failed (%s): %s", form.getId(), fields.getId(), error.code(), error.getMessage());
        return error.toApiError();
    }
}
