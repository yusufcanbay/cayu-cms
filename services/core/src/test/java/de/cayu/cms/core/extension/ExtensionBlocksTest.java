package de.cayu.cms.core.extension;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.extension.control.ExtensionClient;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

/**
 * Blocks of a program next to CaYu (here a pretend shop "Laden" on the port of application.properties): offered only while the frame for other
 * programs is on and the secret is right, a block that makes no sense left out, the values of a page checked against the description — and taken
 * by their shape while the program does not answer.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
class ExtensionBlocksTest {

    /** Where application.properties (%test) says the pretend shop answers, and where its secret lies. */
    private static final int PORT = 18095;
    private static final Path SECRET = Path.of("build/extension-secrets/extension-laden");
    private static final String SECRET_VALUE = "geheim-laden";
    private static final String BLOCKS = "/api/admin/extension-blocks";
    private static final String FRAME = "/api/admin/settings/frame";
    private static final String TYPE = "extension:laden:products";
    private static final int OK = 200;
    private static final int NOT_FOUND = 404;
    /** More characters than values that cannot be checked may have (PageContentValidator: 20 000). */
    private static final int TOO_LONG = 20_001;
    /** An answer one byte larger than CaYu takes (ExtensionClient: 1 MB). */
    private static final int TOO_BIG = 1024 * 1024 + 1;
    private static final String ADDRESS = "http://127.0.0.1:" + PORT + "/laden/api/cayu/";
    /** Products from a category or by hand; a second block with a field of CaYu's media, which an extension may not use. */
    private static final String DESCRIPTION = """
            [{ "key": "products", "name": { "de": "Produkte", "en": "Products" },
               "fields": {
                 "heading": { "kind": "text", "translatable": true, "maxLength": 200 },
                 "mode": { "kind": "choice", "choices": ["category", "hand"], "default": "category" },
                 "category": { "kind": "choice", "required": true, "when": { "field": "mode", "is": "category" },
                               "choices": [{ "value": "torten", "label": { "de": "Torten" } }] },
                 "count": { "kind": "choice", "choices": [3, 6, "all"] } } },
             { "key": "pictures", "name": { "de": "Bilder" }, "fields": { "image": { "kind": "media" } } }]""";

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    ExtensionClient extensionClient;

    private HttpServer shop;
    private volatile boolean answering = true;

    @BeforeEach
    void start() throws IOException {
        TestSettings.siteWithLanguages();
        this.extensionBlocks.forget();
        Files.createDirectories(SECRET.getParent());
        Files.writeString(SECRET, SECRET_VALUE + "\n");
        this.shop = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        this.shop.createContext("/laden/api/cayu/blocks", this::blocks);
        this.shop.createContext("/laden/api/cayu/echo", this::echo);
        this.shop.createContext("/laden/api/cayu/big", this::big);
        this.shop.start();
    }

    @AfterEach
    void stop() throws IOException {
        this.shop.stop(0);
        given().contentType(ContentType.JSON).body(Map.of("enabled", false)).when().put(FRAME).then().statusCode(OK);
        Files.deleteIfExists(SECRET);
        this.extensionBlocks.forget();
    }

    @Test
    void offeredOnlyWithTheFrameOnAndTheRightSecret() throws IOException {
        given().when().get(BLOCKS).then().statusCode(OK).body("$", empty());
        this.frameOn();
        given().when().get(BLOCKS).then().statusCode(OK).body("type", contains(TYPE)).body("[0].extension", is("Laden"))
                .body("[0].name.de", is("Produkte")).body("[0].schema.fields.category.when.field", is("mode"));

        // another secret: the shop does not know CaYu, CaYu offers nothing
        Files.writeString(SECRET, "falsch");
        this.extensionBlocks.forget();
        given().when().get(BLOCKS).then().statusCode(OK).body("$", empty());
    }

    @Test
    void valuesCheckedAgainstTheDescriptionOrByTheirShape() {
        this.frameOn();
        final String page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug",
                        "laden-" + System.nanoTime(), "title", "Laden")), "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        try {
            this.save(page, Map.of("mode", "category", "category", "torten", "count", 6)).statusCode(OK);
            this.save(page, Map.of("category", "kuchen")).statusCode(400);
            this.save(page, Map.of("unknown", "x")).statusCode(400);

            // the shop restarts: taken by its shape only
            this.answering = false;
            this.extensionBlocks.forget();
            this.save(page, Map.of("category", "kuchen")).statusCode(OK);
            this.save(page, Map.of("text", "x".repeat(TOO_LONG))).statusCode(400);
        } finally {
            given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
        }
    }

    @Test
    void theClientTakesOnlyAnswersItCanUse() {
        assertThat(this.extensionClient.post(ADDRESS + "echo", SECRET_VALUE, "{\"a\":1}").await().indefinitely()).isEqualTo("{\"a\":1}");
        assertThatThrownBy(() -> this.extensionClient.get(ADDRESS + "big", SECRET_VALUE).await().indefinitely())
                .isInstanceOf(ExtensionClient.NoAnswer.class);
        assertThatThrownBy(() -> this.extensionClient.get(ADDRESS + "blocks", "falsch").await().indefinitely())
                .isInstanceOf(ExtensionClient.NoAnswer.class);
    }

    private void frameOn() {
        given().contentType(ContentType.JSON).body(Map.of("enabled", true)).when().put(FRAME).then().statusCode(OK);
    }

    private ValidatableResponse save(final String page, final Map<String, Object> data) {
        final int version = given().when().get("/api/admin/pages/" + page).then().extract().path("version");
        return given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", "laden-" + page, "title", "Laden")),
                        "content", Map.of("blocks", List.of(Map.of("type", TYPE, "id", "p1", "data", data))), "version", version))
                .when().put("/api/admin/pages/" + page).then();
    }

    /** Sends back what it got, with the secret only. */
    private void echo(final HttpExchange exchange) throws IOException {
        final byte[] body = exchange.getRequestBody().readAllBytes();
        this.answer(exchange, body);
    }

    private void big(final HttpExchange exchange) throws IOException {
        this.answer(exchange, new byte[TOO_BIG]);
    }

    private void answer(final HttpExchange exchange, final byte[] body) throws IOException {
        exchange.sendResponseHeaders(OK, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    /** The description — only with the right secret, else as if there were no such address (404), and nothing while "restarting". */
    private void blocks(final HttpExchange exchange) throws IOException {
        final boolean known = SECRET_VALUE.equals(exchange.getRequestHeaders().getFirst(ExtensionClient.SECRET_HEADER));
        if (!known || !this.answering) {
            exchange.sendResponseHeaders(NOT_FOUND, -1);
            exchange.close();
            return;
        }
        final byte[] body = DESCRIPTION.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(OK, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
