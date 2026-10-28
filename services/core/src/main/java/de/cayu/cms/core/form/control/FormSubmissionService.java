package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteLanguages;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedMap;

import java.net.URI;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Checks a submission (everything from the browser is untrusted) and mails it. Order as in concept §10: origin and
 * rate limit before anything else, then the form, unknown fields, honeypot, every field against the definition,
 * consent — then the mail (recipient only from the admin, never from the request). Logs reasons, never contents.
 */
@ApplicationScoped
public class FormSubmissionService {

    public enum Outcome { SENT, SPAM, INVALID, RATE_LIMITED, FOREIGN_ORIGIN, UNKNOWN_FORM, MAIL_FAILED }

    public static final String HONEYPOT = "website";
    public static final String VIEW = "view";
    public static final String CONSENT = "consent";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,189}\\.[^@\\s]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()/-]{3,30}$");
    private static final Pattern NUMBER = Pattern.compile("^-?[0-9]{1,12}([.,][0-9]{1,6})?$");
    /** Control characters except tab and line feed (line feed only in text areas). */
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x08\\x0B-\\x1F\\x7F]");

    @Inject
    FormRepository formRepository;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    public Uni<Outcome> submit(final UUID formId, final MultivaluedMap<String, String> params, final String client,
                               final String origin, final String referer, final SiteLanguages languages, final String siteName) {
        if (!this.fromOwnSite(origin, referer)) {
            return this.done(formId, Outcome.FOREIGN_ORIGIN);
        }
        if (!this.rateLimiter.allow(formId.toString(), client)) {
            return this.done(formId, Outcome.RATE_LIMITED);
        }
        return Panache.withSession(() -> this.formRepository.findById(formId))
                .flatMap(form -> {
                    if (form == null) {
                        return this.done(formId, Outcome.UNKNOWN_FORM);
                    }
                    final Outcome checked = this.check(form, params);
                    if (checked != null) {
                        return this.done(formId, checked);
                    }
                    return this.mailSender.send(this.mail(form, params, languages.defaultLanguage(), siteName))
                            .map(ignored -> Outcome.SENT)
                            .onFailure().recoverWithItem(e -> {
                                Log.errorf("form %s: mail could not be sent: %s", formId, e.getMessage());
                                return Outcome.MAIL_FAILED;
                            })
                            .invoke(outcome -> Log.infof("form %s: %s", formId, outcome));
                });
    }

    /**
     * Null if the submission is fine, else why not. Fields hidden by their condition are not checked (without
     * JavaScript the browser shows and sends them anyway) — and not mailed.
     */
    Outcome check(final Form form, final MultivaluedMap<String, String> params) {
        final List<JsonNode> fields = this.inputs(form);
        final Set<String> allowed = new HashSet<>(Set.of(HONEYPOT, VIEW, CONSENT));
        fields.forEach(field -> allowed.add(field.path("id").asText()));
        for (final Map.Entry<String, List<String>> param : params.entrySet()) {
            if (!allowed.contains(param.getKey()) || param.getValue().size() != 1) {
                return Outcome.INVALID;
            }
        }
        if (!this.value(params, HONEYPOT).isEmpty()) {
            return Outcome.SPAM;
        }
        final Set<String> visible = FormDefinition.visible(form.getDefinition(), id -> this.value(params, id));
        for (final JsonNode field : fields) {
            final String id = field.path("id").asText();
            if (visible.contains(id) && !this.fieldOk(field, this.value(params, id))) {
                return Outcome.INVALID;
            }
        }
        return "on".equals(this.value(params, CONSENT)) ? null : Outcome.INVALID;
    }

    private boolean fieldOk(final JsonNode field, final String value) {
        if (value.isEmpty()) {
            return !field.path("required").asBoolean(false);
        }
        final String type = field.path("type").asText();
        if (CONTROL.matcher(value).find() || (!type.equals("textarea") && value.indexOf('\n') >= 0)) {
            return false;
        }
        return switch (type) {
            case "text", "textarea" -> value.length() <= field.path("maxLength").asInt(200);
            case "email" -> value.length() <= 254 && EMAIL.matcher(value).matches();
            case "phone" -> PHONE.matcher(value).matches();
            case "number" -> NUMBER.matcher(value).matches();
            case "checkbox" -> value.equals("on");
            case "date" -> this.isDate(value);
            case "select" -> this.isOption(field, value);
            default -> false;
        };
    }

    /** Origin (or, without it, Referer) must be the own website — forms on other sites cannot post here. */
    private boolean fromOwnSite(final String origin, final String referer) {
        final String own = this.origin(this.siteConfig.baseUrl());
        if (origin != null && !origin.isBlank() && !"null".equals(origin)) {
            return own.equals(this.origin(origin));
        }
        return referer != null && own.equals(this.origin(referer));
    }

    private String origin(final String url) {
        try {
            final URI uri = URI.create(url.strip());
            return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        } catch (final IllegalArgumentException e) {
            return "";
        }
    }

    private Mail mail(final Form form, final MultivaluedMap<String, String> params, final String language, final String siteName) {
        final SiteMessages texts = SiteTexts.messages(language);
        final StringBuilder body = new StringBuilder();
        String replyTo = null;
        final Set<String> visible = FormDefinition.visible(form.getDefinition(), id -> this.value(params, id));
        for (final JsonNode field : this.inputs(form)) {
            if (!visible.contains(field.path("id").asText())) {
                continue;
            }
            final String value = this.value(params, field.path("id").asText());
            final String type = field.path("type").asText();
            final String shown = switch (type) {
                case "checkbox" -> value.isEmpty() ? texts.mailNo() : texts.mailYes();
                case "select" -> value.isEmpty() ? "–" : this.optionLabel(field, value, language);
                default -> value.isEmpty() ? "–" : value;
            };
            body.append(this.text(field.path("label"), language)).append(":\n").append(shown).append("\n\n");
            if (replyTo == null && type.equals("email") && !value.isEmpty()) {
                replyTo = value;
            }
        }
        body.append("—\n").append(texts.mailFooter(siteName));
        final Mail mail = Mail.withText(form.getRecipientEmail(), texts.mailSubject(form.getName()), body.toString());
        if (replyTo != null) {
            mail.setReplyTo(replyTo);
        }
        return mail;
    }

    /** Fields with an answer — all of all steps, without the notes. */
    private List<JsonNode> inputs(final Form form) {
        return FormDefinition.fields(form.getDefinition()).stream()
                .filter(field -> !"note".equals(field.path("type").asText()))
                .toList();
    }

    private String value(final MultivaluedMap<String, String> params, final String name) {
        final String value = params.getFirst(name);
        return value == null ? "" : Normalizer.normalize(value.replace("\r\n", "\n"), Normalizer.Form.NFC).strip();
    }

    private boolean isDate(final String value) {
        try {
            LocalDate.parse(value);
            return true;
        } catch (final DateTimeParseException e) {
            return false;
        }
    }

    private boolean isOption(final JsonNode field, final String value) {
        for (final JsonNode option : field.path("options")) {
            if (option.path("value").asText().equals(value)) {
                return true;
            }
        }
        return false;
    }

    private String optionLabel(final JsonNode field, final String value, final String language) {
        for (final JsonNode option : field.path("options")) {
            if (option.path("value").asText().equals(value)) {
                return this.text(option.path("label"), language);
            }
        }
        return value;
    }

    private String text(final JsonNode texts, final String language) {
        if (texts.hasNonNull(language)) {
            return texts.get(language).asText();
        }
        return texts.properties().stream().findFirst().map(entry -> entry.getValue().asText()).orElse("");
    }

    private Uni<Outcome> done(final UUID formId, final Outcome outcome) {
        Log.infof("form %s: %s", formId, outcome);
        return Uni.createFrom().item(outcome);
    }
}
