package de.cayu.cms.core.ai;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.TestImages;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * The AI check against a stand-in service on this machine: off until an admin switches it on, the key never handed
 * out, the page sent only on request — in the Messages API of Anthropic and in the chat format of the others — and
 * whatever the service answers turned into hints or an error the admin understands.
 */
@QuarkusTest
@TestProfile(AiCheckTest.OwnNetwork.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class AiCheckTest {

    private static final String AI = "/api/admin/accessibility/ai";
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** Wider than the small version sent to the AI (AiCheckService.PHOTO_WIDTH), so that version exists. */
    private static final int PHOTO_WIDTH = 1000;
    private static final int PHOTO_HEIGHT = 600;

    public static class OwnNetwork implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("cayu.webhook.allow-private", "true");
        }
    }

    private HttpServer service;
    private volatile int status = 200;
    private volatile String answer = "";
    private volatile String path;
    private volatile Map<String, String> headers;
    private volatile JsonNode sent;

    @BeforeEach
    void start() throws IOException {
        TestSettings.siteWithLanguages();
        this.service = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.service.createContext("/", exchange -> {
            this.path = exchange.getRequestURI().getPath();
            final Map<String, String> seen = new HashMap<>();
            for (final String name : List.of("Authorization", "x-api-key", "anthropic-version")) {
                seen.put(name, String.valueOf(exchange.getRequestHeaders().getFirst(name)));
            }
            this.headers = seen;
            this.sent = JSON.readTree(exchange.getRequestBody().readAllBytes());
            final byte[] body = this.answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(this.status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        this.service.start();
    }

    @AfterEach
    void stop() {
        this.service.stop(0);
        given().contentType(ContentType.JSON).body(this.settings(false, "mistral", "", "", "")).when().put(AI + "/settings");
    }

    @Test
    void offUntilSwitchedOnAndTheKeyIsNeverHandedOut() {
        final String id = this.page();
        given().when().get(AI + "/status").then().statusCode(200).body("enabled", is(false));
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(409).body("code", is("ai.disabled"));
        // switched on, it needs an address and a model
        given().contentType(ContentType.JSON).body(this.settings(true, "openai", "", "", "geheim")).when().put(AI + "/settings")
                .then().statusCode(400).body("code", is("ai.incomplete"));
        given().contentType(ContentType.JSON).body(this.settings(true, "openai", "ftp://x", "m", "geheim")).when().put(AI + "/settings")
                .then().statusCode(400).body("code", is("ai.addressInvalid"));

        given().contentType(ContentType.JSON).body(this.settings(true, "openai", this.base() + "/v1", "gpt-test", "geheim"))
                .when().put(AI + "/settings").then().statusCode(200).body("hasKey", is(true)).body("apiKey", nullValue());
        given().when().get(AI + "/settings").then().statusCode(200).body("hasKey", is(true)).body("apiKey", nullValue())
                .body("model", is("gpt-test"));
        given().when().get(AI + "/status").then().body("enabled", is(true)).body("provider", is("openai")).body("images", is(false));
        // saved again without a key: the stored one stays; "" removes it
        final Map<String, Object> again = this.settings(true, "openai", this.base() + "/v1", "gpt-test", null);
        given().contentType(ContentType.JSON).body(again).when().put(AI + "/settings").then().body("hasKey", is(true));
        // another server never gets the stored key: it must be typed again
        given().contentType(ContentType.JSON).body(this.settings(true, "openai", "https://ki.example.org/v1", "gpt-test", null))
                .when().put(AI + "/settings").then().statusCode(200).body("hasKey", is(false));
        given().contentType(ContentType.JSON).body(this.settings(true, "openai", this.base() + "/v1", "gpt-test", "geheim"))
                .when().put(AI + "/settings").then().body("hasKey", is(true));
        given().contentType(ContentType.JSON).body(this.settings(true, "openai", this.base() + "/v1", "gpt-test", ""))
                .when().put(AI + "/settings").then().body("hasKey", is(false));
        this.delete(id);
    }

    @Test
    void chatFormatGetsThePageAndItsHintsComeBack() throws Exception {
        final String id = this.page();
        given().contentType(ContentType.JSON).body(this.settings(true, "mistral", this.base() + "/v1/", "mistral-test", "geheim"))
                .when().put(AI + "/settings").then().statusCode(200);
        this.answer = JSON.writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content",
                "```json\n{\"hints\": [{\"block\": \"t1\", \"text\": \"Formular A38\", \"problem\": \"Wer kennt A38?\","
                        + " \"suggestion\": \"Anmeldebogen für die 1. Klasse\"}, {\"block\": \"x9\", \"text\": \"\","
                        + " \"problem\": \"Es fehlt die Uhrzeit.\", \"suggestion\": \"\"}]}\n```")))));

        given().queryParam("view", "de").queryParam("lang", "de").when().post(AI + "/pages/" + id).then().statusCode(200)
                .body("provider", is("mistral")).body("model", is("mistral-test"))
                .body("hints[0].blockId", is("t1")).body("hints[0].problem", is("Wer kennt A38?"))
                // a block the page does not have: the page as a whole
                .body("hints[1].blockId", nullValue());

        assertThat(this.path).isEqualTo("/v1/chat/completions");
        assertThat(this.headers.get("Authorization")).isEqualTo("Bearer geheim");
        assertThat(this.sent.path("model").asString()).isEqualTo("mistral-test");
        // the service keeps to JSON when asked
        assertThat(this.sent.at("/response_format/type").asString()).isEqualTo("json_object");
        assertThat(this.sent.at("/messages/0/role").asString()).isEqualTo("system");
        assertThat(this.sent.at("/messages/0/content").asString()).contains("in German");
        final String page = this.sent.at("/messages/1/content/0/text").asString();
        assertThat(page).contains("[block t1]", "Bitte bringen Sie das Formular A38 mit.", "[link: \"hier\" -> ");
        // photos only when the admin allows it
        assertThat(this.sent.at("/messages/1/content").size()).isEqualTo(1);
        this.delete(id);
    }

    @Test
    void photosOnlyWhenAllowedAsTheSmallVersionInline() throws Exception {
        final byte[] png = TestImages.png(TestImages.redBlue(PHOTO_WIDTH, PHOTO_HEIGHT));
        final String mediaId = given().multiPart("file", "foto.png", png).when().post("/api/admin/media/").then().statusCode(201).extract().path("id");
        final String slug = "ki-foto-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Foto")),
                        "content", Map.of("blocks", List.of(Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final Map<String, Object> settings = this.settings(true, "mistral", this.base() + "/v1/", "mistral-test", "geheim");
        settings.put("images", true);
        given().contentType(ContentType.JSON).body(settings).when().put(AI + "/settings").then().statusCode(200);
        this.answer = JSON.writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", "{\"hints\": []}")))));

        given().queryParam("view", "de").queryParam("lang", "de").when().post(AI + "/pages/" + id).then().statusCode(200);

        // the page and its photo: the photo inline as data, never as a link the service would fetch
        final JsonNode content = this.sent.at("/messages/1/content");
        assertThat(content.size()).isEqualTo(2);
        assertThat(content.findValuesAsString("url")).singleElement().asString().startsWith("data:image/");
        this.delete(id);
        given().when().delete("/api/admin/media/" + mediaId).then().statusCode(204);
    }

    @Test
    void anthropicGetsItsOwnFormatAndARefusalIsSaid() throws Exception {
        final String id = this.page();
        given().contentType(ContentType.JSON).body(this.settings(true, "anthropic", this.base(), "claude-opus-5-5", "sk-test"))
                .when().put(AI + "/settings").then().statusCode(200);
        this.answer = JSON.writeValueAsString(Map.of("stop_reason", "end_turn", "content", List.of(
                Map.of("type", "thinking", "thinking", ""),
                Map.of("type", "text", "text", "{\"hints\": [{\"block\": \"t1\", \"text\": \"hier\", \"problem\": \"Unklar.\","
                        + " \"suggestion\": \"Zum Anmeldebogen\"}]}"))));

        given().queryParam("view", "de").queryParam("lang", "en").when().post(AI + "/pages/" + id).then().statusCode(200)
                .body("hints[0].suggestion", is("Zum Anmeldebogen"));
        assertThat(this.path).isEqualTo("/v1/messages");
        assertThat(this.headers.get("x-api-key")).isEqualTo("sk-test");
        assertThat(this.headers.get("anthropic-version")).isEqualTo("2026-10-21");
        assertThat(this.sent.path("max_tokens").asInt()).isPositive();
        assertThat(this.sent.path("system").asString()).contains("in English");
        assertThat(this.sent.at("/messages/0/content/0/type").asString()).isEqualTo("text");

        this.answer = JSON.writeValueAsString(Map.of("stop_reason", "refusal", "content", List.of()));
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400).body("code", is("ai.refused"));
        this.delete(id);
    }

    @Test
    void whatGoesWrongIsToldInWordsTheAdminUnderstands() {
        final String id = this.page();
        given().contentType(ContentType.JSON).body(this.settings(true, "ollama", this.base() + "/v1", "gemma", ""))
                .when().put(AI + "/settings").then().statusCode(200).body("hasKey", is(false));
        this.status = 401;
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400)
                .body("code", is("ai.status")).body("details.status", is("401"));
        this.status = 200;
        this.answer = "{\"choices\": [{\"message\": {\"content\": \"Die Seite ist gut.\"}}]}";
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400).body("code", is("ai.answerInvalid"));
        assertThat(this.sent.has("response_format")).isTrue();
        // cut off for lack of memory (Ollama's default context): said as such
        this.answer = "{\"choices\": [{\"finish_reason\": \"length\", \"message\": {\"content\": \"{\\\"hints\\\": [\"}}]}";
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400).body("code", is("ai.truncated"));
        this.answer = "kein JSON";
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400).body("code", is("ai.answerInvalid"));
        this.service.stop(0);
        given().queryParam("view", "de").when().post(AI + "/pages/" + id).then().statusCode(400).body("code", is("ai.unreachable"));
        this.delete(id);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsSeeTheStatusButNotTheSettings() {
        given().when().get(AI + "/status").then().statusCode(200);
        given().when().get(AI + "/settings").then().statusCode(403);
    }

    private Map<String, Object> settings(final boolean enabled, final String provider, final String url, final String model,
                                         final String key) {
        final Map<String, Object> settings = new HashMap<>();
        settings.put("enabled", enabled);
        settings.put("provider", provider);
        settings.put("url", url);
        settings.put("model", model);
        settings.put("apiKey", key);
        settings.put("images", false);
        return settings;
    }

    private String base() {
        return "http://127.0.0.1:" + this.service.getAddress().getPort();
    }

    private String page() {
        final String slug = "ki-" + UUID.randomUUID().toString().substring(0, 8);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Anmeldung")),
                        "content", Map.of("blocks", List.of(Map.of("type", "text", "id", "t1", "data", Map.of("text",
                                Map.of("de", "<p>Bitte bringen Sie das Formular A38 mit. Den Bogen gibt es <a href=\"/bogen/\">hier</a>.</p>")))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private void delete(final String id) {
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }
}
