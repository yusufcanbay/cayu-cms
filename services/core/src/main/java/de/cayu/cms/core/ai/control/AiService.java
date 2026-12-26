package de.cayu.cms.core.ai.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientResponse;
import io.vertx.core.buffer.Buffer;

import de.cayu.cms.core.common.PinnedConnection;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.form.control.WebhookSender;
import de.cayu.cms.core.form.control.WebhookTarget;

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
    /** Names in the requests and answers of the two kinds of AI service (Anthropic Messages, OpenAI chat). */
    private static final String MODEL = "model";
    private static final String MESSAGES = "messages";
    private static final String ROLE = "role";
    private static final String CONTENT = "content";
    private static final String TYPE = "type";
    private static final String TEXT = "text";
    private static final String SYSTEM = "system";
    private static final String USER = "user";
    private static final String IMAGE_URL = "image_url";
    /** Anthropic: the most tokens of the answer (request), and the reason "it stopped there" (answer). */
    private static final String MAX_TOKENS_KEY = "max_tokens";
    private static final String STOP_REASON = "stop_reason";
    private static final String STOPPED_AT_MAX = "max_tokens";
    /** The answer was cut off — the page is too long for the model's limit. */
    private static final String TRUNCATED = "ai.truncated";

    @Inject
    Vertx vertx;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    WebhookSender webhookSender;

    private HttpClient client;

    @PostConstruct
    void start() {
        this.client = this.vertx.createHttpClient(new HttpClientOptions()
                .setConnectTimeout(TIMEOUT_MS)
                .setVerifyHost(true));
    }

    @PreDestroy
    void stop() {
        this.client.close().await().indefinitely();
    }

    /** The text the AI answered; fails with {@link AiFailure} if it cannot be reached or gives no answer. */
    public Uni<String> ask(final AiSettingsService.Active settings, final AiRequest request) {
        if (AiSettingsService.ANTHROPIC.equals(settings.provider())) {
            return this.askAnthropic(settings, request);
        }
        return this.askChat(settings, request);
    }

    private Uni<String> askAnthropic(final AiSettingsService.Active settings, final AiRequest request) {
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put("anthropic-version", ANTHROPIC_VERSION);
        if (settings.apiKey() != null) {
            headers.put("x-api-key", settings.apiKey());
        }
        final ObjectNode body = this.anthropicBody(settings, request);
        return this.post(address(settings, "/v1/messages"), headers, body).map(this::anthropicText);
    }

    private Uni<String> askChat(final AiSettingsService.Active settings, final AiRequest request) {
        final Map<String, String> headers = new LinkedHashMap<>();
        if (settings.apiKey() != null) {
            headers.put("Authorization", "Bearer " + settings.apiKey());
        }
        final ObjectNode body = this.chatBody(settings, request);
        return this.post(address(settings, "/chat/completions"), headers, body).map(this::chatText);
    }

    private static String address(final AiSettingsService.Active settings, final String path) {
        return TextRules.stripTrailing(settings.url().strip(), '/') + path;
    }

    /** Messages API: the photos first, then the page; the instruction as system. */
    ObjectNode anthropicBody(final AiSettingsService.Active settings, final AiRequest request) {
        final ObjectNode body = this.objectMapper.createObjectNode()
                .put(MODEL, settings.model())
                .put(MAX_TOKENS_KEY, MAX_TOKENS)
                .put(SYSTEM, request.system());
        final ArrayNode content = body.putArray(MESSAGES).addObject().put(ROLE, USER).putArray(CONTENT);
        for (final AiRequest.Photo photo : request.photos()) {
            content.addObject().put(TYPE, "image").putObject("source")
                    .put(TYPE, "base64").put("media_type", photo.mediaType()).put("data", photo.base64());
        }
        content.addObject().put(TYPE, TEXT).put(TEXT, request.page());
        return body;
    }

    /** Chat format: system and user message, the photos as data: addresses; JSON mode where the service has it. */
    ObjectNode chatBody(final AiSettingsService.Active settings, final AiRequest request) {
        final ObjectNode body = this.objectMapper.createObjectNode().put(MODEL, settings.model());
        if (JSON_MODE.contains(settings.provider())) {
            body.putObject("response_format").put(TYPE, "json_object");
        }
        final ArrayNode messages = body.putArray(MESSAGES);
        messages.addObject().put(ROLE, SYSTEM).put(CONTENT, request.system());
        final ArrayNode content = messages.addObject().put(ROLE, USER).putArray(CONTENT);
        content.addObject().put(TYPE, TEXT).put(TEXT, request.page());
        for (final AiRequest.Photo photo : request.photos()) {
            content.addObject().put(TYPE, IMAGE_URL).putObject(IMAGE_URL)
                    .put("url", "data:" + photo.mediaType() + ";base64," + photo.base64());
        }
        return body;
    }

    /** Posts to the service once its address is checked; {@code headers}: those of this kind of service, with the key. */
    private Uni<JsonNode> post(final String url, final Map<String, String> headers, final ObjectNode body) {
        final Uni<WebhookTarget.Checked> checked = this.webhookSender.checked(url);
        return checked.flatMap(target -> {
            if (target.problem() != null) {
                final String code = AiFailure.addressProblem(target.problem());
                return Uni.createFrom().failure(new AiFailure(code, null));
            }
            return this.send(url, target.address(), headers, body);
        });
    }

    /** {@code address}: the one that was checked, null for any (the installation allows its own network). */
    private Uni<JsonNode> send(final String url, final InetAddress address, final Map<String, String> headers, final ObjectNode body) {
        final RequestOptions options = new RequestOptions()
                .setMethod(HttpMethod.POST)
                .setAbsoluteURI(url)
                .setFollowRedirects(false)
                .setIdleTimeout(TIMEOUT_MS)
                .putHeader("Content-Type", "application/json; charset=utf-8")
                .putHeader("User-Agent", "CaYu-CMS");
        headers.forEach(options::putHeader);
        if (address != null) {
            PinnedConnection.to(options, URI.create(url), address);
        }
        final Uni<HttpClientResponse> response = this.client.request(options)
                .flatMap(sent -> sent.send(Buffer.buffer(body.toString(), StandardCharsets.UTF_8.name())));
        return response
                .flatMap(answer -> answer.body().map(content -> this.read(answer.statusCode(), content.toString(StandardCharsets.UTF_8.name()))))
                .onFailure(error -> !(error instanceof AiFailure)).transform(error -> {
                    Log.debugf("ai service %s: %s", url, error.toString());
                    return new AiFailure("ai.unreachable", null);
                });
    }

    private JsonNode read(final int status, final String content) {
        if (Response.Status.Family.familyOf(status) != Response.Status.Family.SUCCESSFUL) {
            // 401/403: the key; 404: the model or the address; 429: too many requests or no credit left
            throw new AiFailure("ai.status", String.valueOf(status));
        }
        try {
            return this.objectMapper.readTree(content);
        } catch (final JacksonException _) {
            throw new AiFailure("ai.answerInvalid", null);
        }
    }

    /** The text blocks of a Messages API answer; a refusal says so instead of giving an empty answer. */
    String anthropicText(final JsonNode answer) {
        if ("refusal".equals(answer.path(STOP_REASON).asString())) {
            throw new AiFailure("ai.refused", null);
        }
        if (STOPPED_AT_MAX.equals(answer.path(STOP_REASON).asString())) {
            throw new AiFailure(TRUNCATED, null);
        }
        final StringBuilder text = new StringBuilder();
        for (final JsonNode block : answer.path(CONTENT)) {
            if (TEXT.equals(block.path(TYPE).asString())) {
                text.append(block.path(TEXT).asString());
            }
        }
        return text.toString();
    }

    /** The answer's text; cut off (the model's memory was too small, e.g. Ollama's default 4096) is said as such. */
    String chatText(final JsonNode answer) {
        final JsonNode choice = answer.path("choices").path(0);
        if ("length".equals(choice.path("finish_reason").asString())) {
            throw new AiFailure(TRUNCATED, null);
        }
        return choice.path("message").path(CONTENT).asString("");
    }
}
