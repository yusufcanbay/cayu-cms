package de.cayu.cms.core.ai.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.ai.boundary.AiSettingsDto;
import de.cayu.cms.core.ai.boundary.AiStatusDto;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.form.control.WebhookTarget;
import de.cayu.cms.core.mail.control.SecretBox;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.core.Vertx;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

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
    Vertx vertx;

    @ConfigProperty(name = "cayu.webhook.allow-private", defaultValue = "false")
    boolean allowPrivate;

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
            return Optional.of(new Active(value.path(PROVIDER).asText(), value.path(URL).asText(), value.path(MODEL).asText(),
                    this.secretBox.open(value.path(API_KEY).asText(null)), value.path(IMAGES).asBoolean(false)));
        });
    }

    /** Saves the settings; switched on, an address and a model are needed and the address must be allowed. */
    public Uni<AiSettingsDto> save(final AiSettingsDto given) {
        final String url = given.url() == null ? "" : given.url().strip();
        final String model = given.model() == null ? "" : given.model().strip();
        if (given.enabled() && (url.isEmpty() || model.isEmpty())) {
            return Uni.createFrom().failure(ApiErrors.badRequest("ai.incomplete"));
        }
        final Uni<String> problem = url.isEmpty() ? Uni.createFrom().nullItem()
                : this.vertx.executeBlocking(Uni.createFrom().item(() -> WebhookTarget.problem(url, this.allowPrivate)));
        return problem.flatMap(found -> {
            if (found != null) {
                return Uni.createFrom().failure(ApiErrors.badRequest(found.replace("form.webhook", "ai.address")));
            }
            return this.store(given, url, model);
        });
    }

    @WithTransaction
    Uni<AiSettingsDto> store(final AiSettingsDto given, final String url, final String model) {
        return this.siteSettingRepository.findById(KEY)
                .flatMap(existing -> {
                    final ObjectNode value = this.objectMapper.createObjectNode()
                            .put(ENABLED, given.enabled())
                            .put(PROVIDER, given.provider())
                            .put(URL, url)
                            .put(MODEL, model)
                            .put(IMAGES, given.images());
                    final String sealed = this.sealedKey(given.apiKey(), existing);
                    if (sealed != null) {
                        value.put(API_KEY, sealed);
                    }
                    final SiteSetting setting = existing != null ? existing : new SiteSetting();
                    setting.setKey(KEY);
                    setting.setValue(value);
                    final Uni<SiteSetting> saved = existing != null ? Uni.createFrom().item(setting)
                            : this.siteSettingRepository.persist(setting);
                    return saved.call(_ -> this.auditService.record(AuditAction.UPDATED, SiteSetting.AUDIT_TYPE, KEY));
                })
                .invoke(_ -> Log.infof("ai check saved: %s, provider %s, model %s, photos %s",
                        given.enabled() ? "on" : "off", given.provider(), model, given.images()))
                .map(this::toDto);
    }

    /** null keeps the stored key, "" removes it, anything else is sealed anew. */
    private String sealedKey(final String given, final SiteSetting existing) {
        if (given == null) {
            return existing == null || existing.getValue() == null ? null : existing.getValue().path(API_KEY).asText(null);
        }
        return given.isBlank() ? null : this.secretBox.seal(given.strip());
    }

    private AiSettingsDto toDto(final SiteSetting setting) {
        final JsonNode value = setting == null ? null : setting.getValue();
        if (value == null) {
            return new AiSettingsDto(false, DEFAULT_PROVIDER, null, null, null, false, false);
        }
        return new AiSettingsDto(value.path(ENABLED).asBoolean(false), value.path(PROVIDER).asText(DEFAULT_PROVIDER),
                value.path(URL).asText(null), value.path(MODEL).asText(null), null, value.hasNonNull(API_KEY),
                value.path(IMAGES).asBoolean(false));
    }
}
