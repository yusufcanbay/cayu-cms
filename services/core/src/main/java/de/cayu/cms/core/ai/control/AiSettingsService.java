package de.cayu.cms.core.ai.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.ai.boundary.AiSettingsDto;
import de.cayu.cms.core.ai.boundary.AiStatusDto;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.AddressProblem;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.form.control.WebhookSender;
import de.cayu.cms.core.mail.control.SecretBox;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The AI check (site setting "ai"): off unless an admin switches it on — then the pages checked on request go to the
 * service chosen there (its key sealed by {@link SecretBox}, never handed out). The address follows the rules of form
 * webhooks: https on the internet, the installation's own network only if it allows it (Ollama on the same machine).
 */
@ApplicationScoped
public class AiSettingsService {

    public static final String KEY = "ai";
    static final String ANTHROPIC = "anthropic";
    private static final String DEFAULT_PROVIDER = "mistral";
    /** Names in the setting {@value #KEY}; the key is kept sealed (SecretBox). */
    private static final String ENABLED = "enabled";
    private static final String PROVIDER = "provider";
    private static final String URL = "url";
    private static final String MODEL = "model";
    private static final String API_KEY = "apiKey";
    private static final String IMAGES = "images";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SecretBox secretBox;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    WebhookSender webhookSender;

    /** The check as switched on, with its key in plain — only for sending, never handed out. */
    public record Active(String provider, String url, String model, String apiKey, boolean images) {
    }

    @WithSession
    public Uni<AiSettingsDto> get() {
        return this.siteSettingRepository.findById(KEY).map(this::toDto);
    }

    /** For everyone who edits: on or off, to whom, with photos or not. */
    @WithSession
    public Uni<AiStatusDto> status() {
        return this.siteSettingRepository.findById(KEY).map(setting -> {
            final AiSettingsDto settings = this.toDto(setting);
            return new AiStatusDto(settings.enabled(), settings.provider(), settings.enabled() ? settings.model() : null,
                    settings.images());
        });
    }

    /** The check if it is switched on. */
    @WithSession
    public Uni<Optional<Active>> active() {
        return this.siteSettingRepository.findById(KEY).map(setting -> {
            final JsonNode value = setting == null ? null : setting.getValue();
            if (value == null || !value.path(ENABLED).asBoolean(false)) {
                return Optional.empty();
            }
            return Optional.of(new Active(value.path(PROVIDER).asString(), value.path(URL).asString(), value.path(MODEL).asString(),
                    this.secretBox.open(value.path(API_KEY).asString(null)), value.path(IMAGES).asBoolean(false)));
        });
    }

    /** Saves the settings; switched on, an address and a model are needed and the address must be allowed. */
    public Uni<AiSettingsDto> save(final AiSettingsDto given) {
        final String url = given.url() == null ? "" : given.url().strip();
        final String model = given.model() == null ? "" : given.model().strip();
        if (given.enabled() && (url.isEmpty() || model.isEmpty())) {
            return Uni.createFrom().failure(ApiErrors.badRequest("ai.incomplete"));
        }
        final Uni<AddressProblem> problem = url.isEmpty() ? Uni.createFrom().nullItem()
                : this.webhookSender.problem(url);
        return problem.flatMap(found -> {
            if (found != null) {
                final String code = AiFailure.addressProblem(found);
                return Uni.createFrom().failure(ApiErrors.badRequest(code));
            }
            return this.store(given, url, model);
        });
    }

    /** The setting as stored: the provider and model, the key sealed (the stored one kept when none is typed). */
    private ObjectNode value(final AiSettingsDto given, final String url, final String model, final SiteSetting existing) {
        final ObjectNode value = this.objectMapper.createObjectNode()
                .put(ENABLED, given.enabled())
                .put(PROVIDER, given.provider())
                .put(URL, url)
                .put(MODEL, model)
                .put(IMAGES, given.images());
        final String sealed = this.sealedKey(given.apiKey(), url, existing);
        if (sealed != null) {
            value.put(API_KEY, sealed);
        }
        return value;
    }

    @WithTransaction
    Uni<AiSettingsDto> store(final AiSettingsDto given, final String url, final String model) {
        // the stored setting first: an empty key keeps the one there
        return this.siteSettingRepository.findById(KEY)
                .flatMap(existing -> this.siteSettingRepository.upsert(KEY, this.value(given, url, model, existing)))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(_ -> Log.infof("ai check saved: %s, provider %s, model %s, photos %s",
                        given.enabled() ? "on" : "off", given.provider(), model, given.images()))
                .map(this::toDto);
    }

    /**
     * The key as SecretBox.resealed keeps it — without spaces at its ends, copied along by mistake; only spaces: removed. The stored one is
     * only kept for the same server (scheme, host, port): whoever changes the address types the key again.
     */
    private String sealedKey(final String given, final String url, final SiteSetting existing) {
        String stored = null;
        if (existing != null && existing.getValue() != null && WebhookSender.sameServer(existing.getValue().path(URL).asString(null), url)) {
            stored = existing.getValue().path(API_KEY).asString(null);
        }
        final String typed = given == null ? null : given.strip();
        return this.secretBox.resealed(typed, stored);
    }

    private AiSettingsDto toDto(final SiteSetting setting) {
        final JsonNode value = setting == null ? null : setting.getValue();
        if (value == null) {
            return new AiSettingsDto(false, DEFAULT_PROVIDER, null, null, null, false, false);
        }
        return new AiSettingsDto(value.path(ENABLED).asBoolean(false), value.path(PROVIDER).asString(DEFAULT_PROVIDER),
                value.path(URL).asString(null), value.path(MODEL).asString(null), null, value.hasNonNull(API_KEY),
                value.path(IMAGES).asBoolean(false));
    }
}
