package de.cayu.cms.core.form.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedMap;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.form.entity.FormWebhook;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.mail.control.SecretBox;
import de.cayu.cms.core.publish.control.MailMessages;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteLanguages;

/**
 * Checks a submission (everything from the browser is untrusted) and mails it. Order as in concept §10: origin and
 * the form, then the rate limit (only for a form that exists), unknown fields, honeypot, every field against the definition,
 * consent — then the mail (recipient only from the admin, never from the request). Logs reasons, never contents.
 */
@ApplicationScoped
public class FormSubmissionService {

    /** SENT_BY_MAIL: the form's webhook did not take the answers — they were mailed with a note instead. */
    public enum Outcome { SENT, SENT_BY_MAIL, SPAM, INVALID, RATE_LIMITED, FOREIGN_ORIGIN, UNKNOWN_FORM, MAIL_FAILED }

    /** Where answers go: the form's own recipient and webhook, or those of one of its targets. */
    public record Delivery(String recipientEmail, String webhookUrl, String webhookSecret, String webhookAuth) {
        /** {@code webhook} null: the form has none, its answers go by mail. */
        public static Delivery of(final Form form, final FormWebhook webhook) {
            if (webhook == null) {
                return new Delivery(form.getRecipientEmail(), null, null, null);
            }
            return new Delivery(form.getRecipientEmail(), webhook.getWebhookUrl(), webhook.getWebhookSecret(), webhook.getWebhookAuth());
        }

        public static Delivery of(final FormTarget target) {
            return new Delivery(target.getRecipientEmail(), target.getWebhookUrl(), target.getWebhookSecret(), target.getWebhookAuth());
        }
    }

    /** An answer as it goes out: {@code value} as sent, {@code text} as people read it (option label, yes/no). */
    public record Answer(String id, String label, String type, String value, String text) {
    }

    /** What came from the browser: the fields, the visitor's address and the headers saying which website the form was on. */
    public record Request(MultivaluedMap<String, String> params, String client, String origin, String referer) {
    }

    /** Checked answers on their way out: from which form, in which language, sent from which view of which website. */
    private record Submission(Form form, List<Answer> answers, String language, String view, String siteName) {
    }

    public static final String HONEYPOT = "website";
    /** More web addresses than this in one submission: spam (people write a question, not a list of links). */
    static final int MAX_LINKS = 2;
    /** The start of a web address anywhere in a text, any case: "http://", "https://" or "www.". Counted per answer. */
    private static final Pattern WEB_ADDRESS = Pattern.compile("(?i)(https?://|www\\.)");
    /** Held off without a word — counted, so the admin sees whether the protection is enough. */
    private static final Set<Outcome> BLOCKED = EnumSet.of(Outcome.SPAM, Outcome.RATE_LIMITED, Outcome.FOREIGN_ORIGIN);
    public static final String VIEW = "view";
    /** Before every further line of a long answer in the mail. */
    private static final String CONTINUATION = "  ";
    /** The target the page chose at its form block (one of the form's, else the form's own). */
    public static final String TARGET = "target";
    /** What a ticked checkbox sends. */
    private static final String CHECKBOX_ON = "on";
    /**
     * Names in the JSON a webhook gets — a published format, receivers read it: {@code {"version": 1, "id", "sentAt",
     * "language", "form": {"id", "name"}, "fields": [{"id", "label", "type", "value", "text"}]}}.
     */
    private static final String HOOK_VERSION = "version";
    private static final String HOOK_ID = "id";
    private static final String HOOK_SENT_AT = "sentAt";
    private static final String HOOK_LANGUAGE = "language";
    private static final String HOOK_FORM = "form";
    private static final String HOOK_NAME = "name";
    private static final String HOOK_FIELDS = "fields";
    private static final String HOOK_LABEL = "label";
    private static final String HOOK_TYPE = "type";
    private static final String HOOK_VALUE = "value";
    private static final String HOOK_TEXT = "text";
    /**
     * A number as people type it: optional "-", up to 12 digits, optionally "." or "," and up to 6 more digits.
     * "42" ✓, "-3,5" ✓, "1.25" ✓, "1.000,50" ✗ (no thousands), "3e5" ✗.
     */
    private static final Pattern NUMBER = Pattern.compile("^-?[0-9]{1,12}([.,][0-9]{1,6})?$");

    @Inject
    FormRepository formRepository;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    FormBlockedService formBlockedService;

    @Inject
    MailSender mailSender;

    @Inject
    WebhookSender webhookSender;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    FormWebhookRepository formWebhookRepository;

    @Inject
    SecretBox secretBox;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    public Uni<Outcome> submit(final UUID formId, final Request request, final SiteLanguages languages, final String siteName) {
        if (!this.fromOwnSite(request.origin(), request.referer())) {
            return this.done(formId, Outcome.FOREIGN_ORIGIN);
        }
        final Uni<Form> found = this.findForm(formId);
        return found.flatMap(form -> {
            final Outcome refused = this.refused(formId, form, request);
            if (refused != null) {
                return this.done(formId, refused);
            }
            final String language = languages.defaultLanguage();
            final List<Answer> answers = this.answers(form, request.params(), language);
            final String view = viewOf(request.params(), languages);
            final Submission submission = new Submission(form, answers, language, view, siteName);
            return this.deliver(submission, value(request.params(), TARGET));
        });
    }

    /** Null if the answers may go out, else why not. */
    private Outcome refused(final UUID formId, final Form form, final Request request) {
        if (form == null) {
            return Outcome.UNKNOWN_FORM;
        }
        final Outcome checked = this.check(form, request.params());
        if (checked != null) {
            return checked;
        }
        // counted only for answers that would go out, of a form that exists: spam caught by the checks (honeypot, invalid) sends nothing, and
        // counted it would use up the limits of the form and the website — a bot could close the form for everyone; made-up ids count against nothing
        if (!this.rateLimiter.allow(formId.toString(), request.client())) {
            return Outcome.RATE_LIMITED;
        }
        return null;
    }

    /** The answers sent where the form, or the target the page chose, says — by mail, or to its webhook. */
    private Uni<Outcome> deliver(final Submission submission, final String target) {
        final Uni<Delivery> delivery = this.delivery(submission.form(), target);
        return delivery.flatMap(to -> this.sentTo(to, submission))
                .invoke(outcome -> Log.infof("form %s: %s", submission.form().getId(), outcome));
    }

    private Uni<Outcome> sentTo(final Delivery to, final Submission submission) {
        if (to.webhookUrl() == null) {
            return this.mailed(submission, to, null, Outcome.SENT);
        }
        return this.toWebhook(submission, to);
    }

    /** The form, or null — its session closes before anything is sent (mail and webhook take their time). */
    @WithSession
    Uni<Form> findForm(final UUID formId) {
        return this.formRepository.findById(formId);
    }

    /** This target of the form, or null. */
    @WithSession
    Uni<FormTarget> findTarget(final UUID formId, final UUID targetId) {
        return this.formTargetRepository.ofForm(formId, targetId);
    }

    /** The webhook of this form, or null. */
    @WithSession
    Uni<FormWebhook> findWebhook(final UUID formId) {
        return this.formWebhookRepository.findById(formId);
    }

    /** The target the page chose — only one of this form's; anything else means the form's own. */
    private Uni<Delivery> delivery(final Form form, final String target) {
        // sent with the form, so anyone can change it: no id or a broken one → the form's own recipient, as for an unknown target
        final UUID targetId = TextRules.uuidOrNull(target);
        if (targetId == null) {
            return this.ownDelivery(form);
        }
        final Uni<FormTarget> chosen = this.findTarget(form.getId(), targetId);
        return chosen.flatMap(found -> found == null ? this.ownDelivery(form) : Uni.createFrom().item(Delivery.of(found)));
    }

    private Uni<Delivery> ownDelivery(final Form form) {
        return this.findWebhook(form.getId()).map(webhook -> Delivery.of(form, webhook));
    }

    /** To the webhook — and if it does not take them, mailed with a note saying so (nothing gets lost). */
    private Uni<Outcome> toWebhook(final Submission submission, final Delivery to) {
        final String secret = this.secretBox.open(to.webhookSecret());
        final UUID delivery = UUID.randomUUID();
        final String body = this.payload(submission.form(), submission.answers(), submission.language(), submission.view(), delivery);
        final Uni<Integer> sent = secret == null
                ? Uni.createFrom().failure(new WebhookSender.Refused("form.webhookNoSecret", "no readable key"))
                : this.webhookSender.send(to.webhookUrl(), secret, WebhookAuth.opened(this.secretBox, to.webhookAuth()), delivery, body);
        return sent.map(_ -> Outcome.SENT)
                .onFailure().recoverWithUni(error -> this.mailedInstead(submission, to, error));
    }

    private Uni<Outcome> mailedInstead(final Submission submission, final Delivery to, final Throwable error) {
        Log.warnf("form %s: webhook did not take the answers (%s) — mailed instead", submission.form().getId(), error.getMessage());
        final String note = SiteTexts.mail(submission.language()).mailWebhookFailed(WebhookSender.serverOf(to.webhookUrl()));
        return this.mailed(submission, to, note, Outcome.SENT_BY_MAIL);
    }

    private Uni<Outcome> mailed(final Submission submission, final Delivery to, final String note, final Outcome outcome) {
        final UUID formId = submission.form().getId();
        // no address (only an endpoint, which did not answer): nowhere to mail to — the visitor hears it did not work
        if (to.recipientEmail() == null) {
            Log.warnf("form %s: no recipient to mail the answers to", formId);
            return Uni.createFrom().item(Outcome.MAIL_FAILED);
        }
        final Mail mail = this.mail(submission, to.recipientEmail(), note);
        return this.mailSender.send(mail)
                .map(ignored -> outcome)
                .onFailure().recoverWithItem(failure -> {
                    // the kind only: the server's own words often quote the recipient's address
                    Log.errorf("form %s: mail could not be sent (%s)", formId, MailSender.failureOf(failure));
                    Log.debugf("form %s: mail failure: %s", formId, failure.getMessage());
                    return Outcome.MAIL_FAILED;
                });
    }

    /**
     * The JSON a webhook gets (version 1): the form, when, the language of the page and every answered field — label in
     * the website's main language, value as sent, text as people read it.
     */
    public String payload(final Form form, final List<Answer> answers, final String language, final String view, final UUID delivery) {
        // the view the form was sent from; without one the language of the website
        final String sentIn;
        if (view == null || view.isEmpty()) {
            sentIn = language;
        } else {
            sentIn = view;
        }
        final ObjectNode root = this.objectMapper.createObjectNode()
                .put(HOOK_VERSION, 1)
                .put(HOOK_ID, delivery.toString())
                .put(HOOK_SENT_AT, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
                .put(HOOK_LANGUAGE, sentIn);
        root.putObject(HOOK_FORM).put(HOOK_ID, form.getId().toString()).put(HOOK_NAME, form.getName());
        final ArrayNode fields = root.putArray(HOOK_FIELDS);
        for (final Answer answer : answers) {
            fields.addObject().put(HOOK_ID, answer.id()).put(HOOK_LABEL, answer.label()).put(HOOK_TYPE, answer.type())
                    .put(HOOK_VALUE, answer.value()).put(HOOK_TEXT, answer.text());
        }
        return root.toString();
    }

    /** Made-up answers for every field — what a test sending carries. */
    public List<Answer> sampleAnswers(final Form form, final String language) {
        final MailMessages texts = SiteTexts.mail(language);
        return this.answered(form).stream().map(field -> {
            final String type = field.path(FormJson.TYPE).asString();
            final String value = switch (type) {
                case FormJson.TYPE_EMAIL -> "name@example.org";
                case FormJson.TYPE_PHONE -> "+49 30 1234567";
                case FormJson.TYPE_NUMBER -> "42";
                case FormJson.TYPE_DATE -> this.siteClock.today().toString();
                case FormJson.TYPE_CHECKBOX -> CHECKBOX_ON;
                case FormJson.TYPE_SELECT -> field.path(FormJson.OPTIONS).path(0).path(FormJson.VALUE).asString("");
                default -> texts.sampleAnswer();
            };
            return this.answer(field, value, language, texts);
        }).toList();
    }

    /**
     * Null if the submission is fine, else why not. Fields hidden by their condition are not checked (without
     * JavaScript the browser shows and sends them anyway) — and not mailed.
     */
    Outcome check(final Form form, final MultivaluedMap<String, String> params) {
        final List<JsonNode> fields = this.inputs(form);
        final Set<String> allowed = new HashSet<>(FormDefinition.RESERVED);
        fields.forEach(field -> allowed.add(field.path(FormJson.ID).asString()));
        for (final Map.Entry<String, List<String>> param : params.entrySet()) {
            if (!allowed.contains(param.getKey()) || param.getValue().size() != 1) {
                return Outcome.INVALID;
            }
        }
        if (!value(params, HONEYPOT).isEmpty() || this.links(fields, params) > MAX_LINKS) {
            return Outcome.SPAM;
        }
        final Set<String> visible = FormDefinition.visible(form.getDefinition(), id -> value(params, id));
        for (final JsonNode field : fields) {
            final String id = field.path(FormJson.ID).asString();
            if (visible.contains(id) && !this.fieldOk(field, value(params, id))) {
                return Outcome.INVALID;
            }
        }
        return null;
    }

    /** Web addresses in all answers together. */
    private int links(final List<JsonNode> fields, final MultivaluedMap<String, String> params) {
        int count = 0;
        for (final JsonNode field : fields) {
            final Matcher address = WEB_ADDRESS.matcher(value(params, field.path(FormJson.ID).asString()));
            while (address.find()) {
                count++;
            }
        }
        return count;
    }

    private boolean fieldOk(final JsonNode field, final String value) {
        if (value.isEmpty()) {
            return !field.path(FormJson.REQUIRED).asBoolean(false);
        }
        final String type = field.path(FormJson.TYPE).asString();
        // line feed only in text areas
        if (TextRules.CONTROL_CHARACTERS.matcher(value).find() || (!type.equals(FormJson.TYPE_TEXTAREA) && value.indexOf('\n') >= 0)) {
            return false;
        }
        return switch (type) {
            case FormJson.TYPE_TEXT, FormJson.TYPE_TEXTAREA -> value.length() <= field.path(FormJson.MAX_LENGTH).asInt(FormDefinition.defaultLength(type));
            case FormJson.TYPE_EMAIL -> value.length() <= TextRules.EMAIL_LENGTH && TextRules.EMAIL_PATTERN.matcher(value).matches();
            case FormJson.TYPE_PHONE -> TextRules.PHONE_PATTERN.matcher(value).matches();
            case FormJson.TYPE_NUMBER -> NUMBER.matcher(value).matches();
            case FormJson.TYPE_CHECKBOX, FormJson.TYPE_CONSENT -> value.equals(CHECKBOX_ON);
            case FormJson.TYPE_DATE -> TextRules.isDate(value);
            case FormJson.TYPE_SELECT -> FormDefinition.isOption(field, value);
            default -> false;
        };
    }

    /** Origin (or, without it, Referer) must be the own website — forms on other sites cannot post here. */
    public boolean fromOwnSite(final String origin, final String referer) {
        final String own = this.origin(this.siteConfig.baseUrl());
        if (origin != null && !origin.isBlank() && !"null".equals(origin)) {
            return own.equals(this.origin(origin));
        }
        return referer != null && own.equals(this.origin(referer));
    }

    /** Further lines of an answer, indented: a visitor's text cannot look like one more field ("Telefon:") or the footer of the mail. */
    private static String indented(final String text) {
        return text.replace("\r\n", "\n").replace("\n", "\n" + CONTINUATION);
    }

    /** The page the form was sent from — only a language the website has, else its main one: it goes into the signed webhook. */
    public static String viewOf(final MultivaluedMap<String, String> params, final SiteLanguages languages) {
        final String requested = params.getFirst(VIEW);
        if (requested != null && languages.allows(requested)) {
            return requested;
        }
        return languages.defaultLanguage();
    }

    private String origin(final String url) {
        try {
            final URI uri = URI.create(url.strip());
            return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        } catch (final IllegalArgumentException _) {
            // no web address (a broken Origin or Referer header): it matches no origin, the request counts as from elsewhere
            return "";
        }
    }

    /** The visible answered fields, in order — hidden ones (by their condition) are left out. */
    private List<Answer> answers(final Form form, final MultivaluedMap<String, String> params, final String language) {
        final MailMessages texts = SiteTexts.mail(language);
        final Set<String> visible = FormDefinition.visible(form.getDefinition(), id -> value(params, id));
        return this.answered(form).stream()
                .filter(field -> visible.contains(field.path(FormJson.ID).asString()))
                .map(field -> this.answer(field, value(params, field.path(FormJson.ID).asString()), language, texts))
                .toList();
    }

    private Answer answer(final JsonNode field, final String value, final String language, final MailMessages texts) {
        final String type = field.path(FormJson.TYPE).asString();
        final String text = switch (type) {
            case FormJson.TYPE_CHECKBOX -> value.isEmpty() ? texts.mailNo() : texts.mailYes();
            case FormJson.TYPE_SELECT -> value.isEmpty() ? "–" : this.optionLabel(field, value, language);
            default -> value.isEmpty() ? "–" : value;
        };
        return new Answer(field.path(FormJson.ID).asString(), this.text(field.path(FormJson.LABEL), language), type, value, text);
    }

    /** The mail of the answers — with a note above them when they were meant for the webhook. */
    private Mail mail(final Submission submission, final String recipient, final String note) {
        final MailMessages texts = SiteTexts.mail(submission.language());
        final StringBuilder body = new StringBuilder();
        if (note != null) {
            body.append(note).append("\n\n");
        }
        String replyTo = null;
        for (final Answer answer : submission.answers()) {
            body.append(answer.label()).append(":\n").append(indented(answer.text())).append("\n\n");
            if (replyTo == null && answer.type().equals(FormJson.TYPE_EMAIL) && !answer.value().isEmpty()) {
                replyTo = answer.value();
            }
        }
        body.append("—\n").append(texts.mailFooter(submission.siteName()));
        final Mail mail = Mail.withText(recipient, texts.mailSubject(submission.form().getName()), body.toString());
        if (replyTo != null) {
            mail.setReplyTo(replyTo);
        }
        return mail;
    }

    /** Fields with an answer — all of all steps, without the notes. */
    private List<JsonNode> inputs(final Form form) {
        final List<ObjectNode> fields = FormDefinition.fields(form.getDefinition());
        return fields.stream()
                .filter(field -> !FormJson.TYPE_NOTE.equals(field.path(FormJson.TYPE).asString()))
                .map(JsonNode.class::cast)
                .toList();
    }

    /** The fields whose answers go out — without the consent: it is always given, else nothing is sent. */
    private List<JsonNode> answered(final Form form) {
        return this.inputs(form).stream().filter(field -> !FormJson.TYPE_CONSENT.equals(field.path(FormJson.TYPE).asString())).toList();
    }

    /** A sent value as text: one kind of line break, composed characters, without spaces around — empty if missing. */
    public static String value(final MultivaluedMap<String, String> params, final String name) {
        final String value = params.getFirst(name);
        return value == null ? "" : Normalizer.normalize(value.replace("\r\n", "\n"), Normalizer.Form.NFC).strip();
    }

    private String optionLabel(final JsonNode field, final String value, final String language) {
        for (final JsonNode option : field.path(FormJson.OPTIONS)) {
            if (option.path(FormJson.VALUE).asString().equals(value)) {
                return this.text(option.path(FormJson.LABEL), language);
            }
        }
        return value;
    }

    private String text(final JsonNode texts, final String language) {
        if (texts.hasNonNull(language)) {
            return texts.get(language).asString();
        }
        return texts.properties().stream().findFirst().map(entry -> entry.getValue().asString()).orElse("");
    }

    private Uni<Outcome> done(final UUID formId, final Outcome outcome) {
        Log.infof("form %s: %s", formId, outcome);
        if (BLOCKED.contains(outcome)) {
            return this.formBlockedService.record(formId).replaceWith(outcome);
        }
        return Uni.createFrom().item(outcome);
    }
}
