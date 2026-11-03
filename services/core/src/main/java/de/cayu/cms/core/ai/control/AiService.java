package de.cayu.cms.core.ai.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.form.control.WebhookTarget;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.buffer.Buffer;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientResponse;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Set;

/**
 * Talks to the AI service the admin chose, over plain HTTP — two ways: the Messages API of Anthropic
 * ({@code POST <url>/v1/messages}) and the chat format most others speak ({@code POST <url>/chat/completions}: Ollama,
 * Mistral, OpenAI …). The answer's text comes back; what it means is read by {@link AiPrompt}. The address is checked
 * like a webhook's before every call; no redirects are followed. Never logs the page, the answer or the key.
 */
@ApplicationScoped
public class AiService {

    /** Models take their time with a whole page (and photos). */
    static final int TIMEOUT_MS = 180_000;
    static final String ANTHROPIC_VERSION = "2026-10-21";
    private static final long MAX_TOKENS = 16_000;
    /** Services known to keep to JSON when asked (JSON mode) — small models otherwise break it now and then. */
    private static final Set<String> JSON_MODE = Set.of("ollama", "mistral", "openai");

    @Inject
    Vertx vertx;

    @Inject
    ObjectMapper objectMapper;

    @ConfigProperty(name = "cayu.webhook.allow-private", defaultValue = "false")
    boolean allowPrivate;

    private HttpClient client;

    @PostConstruct
    void start() {
        this.client = this.vertx.createHttpClient(new HttpClientOptions()
                .setConnectTimeout(TIMEOUT_MS)
                .setVerifyHost(true));
    }

    @PreDestroy
    void stop() {
        this.client.closeAndAwait();
    }

    /** The text the AI answered; fails with {@link AiFailure} if it cannot be reached or gives no answer. */
    public Uni<String> ask(final AiSettingsService.Active settings, final AiRequest request) {
        final boolean anthropic = AiSettingsService.ANTHROPIC.equals(settings.provider());
        final String base = TextRules.stripTrailing(settings.url().strip(), '/');
        final String url = anthropic ? base + "/v1/messages" : base + "/chat/completions";
        final Uni<String> problem = this.vertx.executeBlocking(Uni.createFrom().item(() -> WebhookTarget.problem(url, this.allowPrivate)));
        return problem.flatMap(found -> {
            if (found != null) {
                return Uni.createFrom().failure(new AiFailure(found.replace("form.webhook", "ai.address"), null));
            }
            final ObjectNode body = anthropic ? this.anthropicBody(settings, request) : this.chatBody(settings, request);
            return this.post(url, settings, anthropic, body)
                    .map(answer -> anthropic ? this.anthropicText(answer) : this.chatText(answer));
        });
    }

    /** Messages API: the photos first, then the page; the instruction as system. */
    ObjectNode anthropicBody(final AiSettingsService.Active settings, final AiRequest request) {
        final ObjectNode body = this.objectMapper.createObjectNode()
                .put("model", settings.model())
                .put("max_tokens", MAX_TOKENS)
                .put("system", request.system());
        final ArrayNode content = body.putArray("messages").addObject().put("role", "user").putArray("content");
        for (final AiRequest.Photo photo : request.photos()) {
            content.addObject().put("type", "image").putObject("source")
                    .put("type", "base64").put("media_type", photo.mediaType()).put("data", photo.base64());
        }
        content.addObject().put("type", "text").put("text", request.page());
        return body;
    }

    /** Chat format: system and user message, the photos as data: addresses; JSON mode where the service has it. */
    ObjectNode chatBody(final AiSettingsService.Active settings, final AiRequest request) {
        final ObjectNode body = this.objectMapper.createObjectNode().put("model", settings.model());
        if (JSON_MODE.contains(settings.provider())) {
            body.putObject("response_format").put("type", "json_object");
        }
        final ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", request.system());
        final ArrayNode content = messages.addObject().put("role", "user").putArray("content");
        content.addObject().put("type", "text").put("text", request.page());
        for (final AiRequest.Photo photo : request.photos()) {
            content.addObject().put("type", "image_url").putObject("image_url")
                    .put("url", "data:" + photo.mediaType() + ";base64," + photo.base64());
        }
        return body;
    }

    private Uni<JsonNode> post(final String url, final AiSettingsService.Active settings, final boolean anthropic,
                               final ObjectNode body) {
        final RequestOptions options = new RequestOptions()
                .setMethod(HttpMethod.POST)
                .setAbsoluteURI(url)
                .setFollowRedirects(false)
                .setIdleTimeout(TIMEOUT_MS)
                .putHeader("Content-Type", "application/json; charset=utf-8")
                .putHeader("User-Agent", "CaYu-CMS");
        final String key = settings.apiKey();
        if (anthropic) {
            options.putHeader("anthropic-version", ANTHROPIC_VERSION);
            if (key != null) {
                options.putHeader("x-api-key", key);
            }
        } else if (key != null) {
            options.putHeader("Authorization", "Bearer " + key);
        }
        final Uni<HttpClientResponse> response = this.client.request(options)
                .flatMap(sent -> sent.send(Buffer.buffer(body.toString(), "UTF-8")));
        return response
                .flatMap(answer -> answer.body().map(content -> this.read(answer.statusCode(), content.toString("UTF-8"))))
                .onFailure(error -> !(error instanceof AiFailure)).transform(error -> {
                    Log.debugf("ai service %s: %s", url, error.toString());
                    return new AiFailure("ai.unreachable", null);
                });
    }

    private JsonNode read(final int status, final String content) {
        if (status < 200 || status >= 300) {
            // 401/403: the key; 404: the model or the address; 429: too many requests or no credit left
            throw new AiFailure("ai.status", String.valueOf(status));
        }
        try {
            return this.objectMapper.readTree(content);
        } catch (final JsonProcessingException _) {
            throw new AiFailure("ai.answerInvalid", null);
        }
    }

    /** The text blocks of a Messages API answer; a refusal says so instead of giving an empty answer. */
    String anthropicText(final JsonNode answer) {
        if ("refusal".equals(answer.path("stop_reason").asText())) {
            throw new AiFailure("ai.refused", null);
        }
        if ("max_tokens".equals(answer.path("stop_reason").asText())) {
            throw new AiFailure("ai.truncated", null);
        }
        final StringBuilder text = new StringBuilder();
        for (final JsonNode block : answer.path("content")) {
            if ("text".equals(block.path("type").asText())) {
                text.append(block.path("text").asText());
            }
        }
        return text.toString();
    }

    /** The answer's text; cut off (the model's memory was too small, e.g. Ollama's default 4096) is said as such. */
    String chatText(final JsonNode answer) {
        final JsonNode choice = answer.path("choices").path(0);
        if ("length".equals(choice.path("finish_reason").asText())) {
            throw new AiFailure("ai.truncated", null);
        }
        return choice.path("message").path("content").asText("");
    }
}
