package de.cayu.cms.core.extension;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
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
import de.cayu.cms.core.publish.control.SiteBuilds;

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
    private static final int NO_CONTENT = 204;
    /** More characters than values that cannot be checked may have (PageContentValidator: 20 000). */
    private static final int TOO_LONG = 20_001;
    /** The HTML of the pretend shop: a product with what CaYu must take out — a script, a picture from another server, a class of its own. */
    private static final String PRODUCT = "<section aria-labelledby=\"p1\"><h3 id=\"p1\" class=\"cayu-product laden-x\">Sachertorte</h3>"
            + "<img src=\"/laden/p1.webp\" alt=\"Torte\"><img src=\"https://other.example/t.gif\" alt=\"\"><script>alert(1)</script></section>";
    /** The links of the pretend shop for the header: its own, one to another server, one with an icon CaYu does not have. */
    private static final String SITE = """
            [{ "name": { "de": "Laden", "en": "Shop" }, "href": "/laden/", "icon": "shopping-bag" },
             { "name": { "de": "Fremd" }, "href": "//other.example/", "icon": "shopping-bag" }]""";
    /** An answer one byte larger than CaYu takes (ExtensionClient: 1 MB). */
    private static final int TOO_BIG = 1024 * 1024 + 1;
    /** Exactly as big as an answer may be (ExtensionClient: 1 MB): still taken. */
    private static final int LARGEST = TOO_BIG - 1;
    /** How long the endless answer stays open: longer than CaYu waits for an answer (ExtensionClient: 5 s). */
    private static final Duration HOLD = Duration.ofSeconds(10);
    /** Pause between the bytes of the endless answer. */
    private static final Duration HOLD_STEP = Duration.ofMillis(100);
    private static final String ADDRESS = "http://127.0.0.1:" + PORT + "/laden/api/cayu/";
    /** Products from a category or by hand; a block with a field of CaYu's media, which an extension may not use; one with a field without a name. */
    private static final String DESCRIPTION = """
            [{ "key": "products", "name": { "de": "Produkte", "en": "Products" },
               "fields": {
                 "heading": { "kind": "text", "translatable": true, "maxLength": 200, "label": { "de": "Überschrift" } },
                 "mode": { "kind": "choice", "label": { "de": "Auswahl" }, "default": "category",
                           "choices": [{ "value": "category", "label": { "de": "aus Kategorie" } }, { "value": "hand", "label": { "de": "von Hand" } }] },
                 "category": { "kind": "choice", "required": true, "when": { "field": "mode", "is": "category" }, "label": { "de": "Kategorie" },
                               "choices": [{ "value": "torten", "label": { "de": "Torten" } }] },
                 "count": { "kind": "choice", "label": { "de": "Anzahl" },
                            "choices": [{ "value": 3, "label": { "de": "3" } }, { "value": 6, "label": { "de": "6" } }, { "value": "all", "label": { "de": "alle" } }] } } },
             { "key": "pictures", "name": { "de": "Bilder" }, "fields": { "image": { "kind": "media", "label": { "de": "Bild" } } } },
             { "key": "nameless", "name": { "de": "Ohne Namen" }, "fields": { "text": { "kind": "text" } } }]""";

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    ExtensionClient extensionClient;

    @Inject
    SiteBuilds siteBuilds;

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
        this.shop.createContext("/laden/api/cayu/render", this::render);
        this.shop.createContext("/laden/api/cayu/site", this::site);
        this.shop.createContext("/laden/api/cayu/big", this::big);
        this.shop.createContext("/laden/api/cayu/exact", this::exact);
        this.shop.createContext("/laden/api/cayu/endless", this::endless);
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
    void aRequiredValueStillEmptyKeepsThePageOffTheWebsite() {
        this.frameOn();
        final String page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug",
                        "laden-" + System.nanoTime(), "title", "Laden")), "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final String publish = "/api/admin/pages/" + page + "/publish";
        final String listed = "find { it.id == '" + page + "' }.views.de.missing.field";
        try {
            // products from a category, none chosen: said after the save, in the list of pages, and refused when publishing
            this.save(page, Map.of("mode", "category")).statusCode(OK).body("views.de.missing.field", contains("category"));
            given().when().get("/api/admin/pages").then().statusCode(OK).body(listed, contains("category"));
            given().when().post(publish).then().statusCode(400).body("code", is("page.incomplete"));
            // chosen by hand: the category does not count
            this.save(page, Map.of("mode", "hand")).statusCode(OK).body("views.de.missing", empty());

            // the shop does not answer: nobody knows what is required — the website must not wait for it
            this.save(page, Map.of("mode", "category")).statusCode(OK);
            this.answering = false;
            this.extensionBlocks.forget();
            given().when().post(publish).then().statusCode(OK);

            this.answering = true;
            this.extensionBlocks.forget();
            this.save(page, Map.of("mode", "category", "category", "torten")).statusCode(OK).body("views.de.missing", empty());
            given().when().post(publish).then().statusCode(OK);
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

    @Test
    void anAnswerIsTakenUpToTheLimitAndCutOffAsSoonAsItGoesBeyond() {
        assertThat(this.extensionClient.get(ADDRESS + "exact", SECRET_VALUE).await().indefinitely()).hasSize(LARGEST);
        // a stream that does not end: refused as too big once the limit is passed, not only after waiting for its end (the time limit)
        assertThatThrownBy(() -> this.extensionClient.get(ADDRESS + "endless", SECRET_VALUE).await().indefinitely())
                .isInstanceOf(ExtensionClient.NoAnswer.class).hasMessageContaining("larger than");
    }

    @Test
    void theHtmlOfTheShopShowsCleanedInThePreviewAndLeavesWhenItIsGone() throws IOException {
        this.frameOn();
        final String page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug",
                        "laden-" + System.nanoTime(), "title", "Laden")), "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        try {
            this.save(page, Map.of("mode", "category", "category", "torten")).statusCode(OK);
            final String shown = given().when().get("/api/admin/pages/" + page + "/preview/website?view=de").then().statusCode(OK).extract().asString();
            assertThat(shown).contains("cayu-extension--products", "Sachertorte", "class=\"cayu-product\"", "src=\"/laden/p1.webp\"")
                    .doesNotContain("<script", "other.example", "laden-x");
            // the shop's link in the header, beside the search: its own path with its icon, the one to another server left out
            assertThat(shown).containsPattern("class=\"cayu-search-link cayu-extension-link\" href=\"/laden/\"><svg [^>]*aria-hidden=\"true\"[^>]*>.*?</svg><span class=\"cayu-search-link__label\">Laden</span></a>")
                    .doesNotContain("Fremd");
            // with a link of another program the tools show icons on a phone, so the row does not break
            assertThat(shown).contains("class=\"cayu-header__tools cayu-header__tools--icons\"");

            // in the editor the block is marked, so it can be moved and deleted
            final String edited = given().when().get("/api/admin/pages/" + page + "/preview?view=de").then().statusCode(OK).extract().asString();
            assertThat(edited).contains("data-cayu-type=\"" + TYPE + "\"", "Sachertorte");

            // the shop does not answer: the block is left out, the page is still there — in the editor an empty place stays
            this.answering = false;
            final String without = given().when().get("/api/admin/pages/" + page + "/preview/website?view=de").then().statusCode(OK).extract().asString();
            assertThat(without).doesNotContain("Sachertorte", "cayu-extension--products", "cayu-extension-link");
            final String placeholder = given().when().get("/api/admin/pages/" + page + "/preview?view=de").then().statusCode(OK).extract().asString();
            assertThat(placeholder).contains("data-cayu-type=\"" + TYPE + "\"").doesNotContain("Sachertorte");

            // no secret: nothing is asked
            this.answering = true;
            Files.delete(SECRET);
            final String unasked = given().when().get("/api/admin/pages/" + page + "/preview/website?view=de").then().statusCode(OK).extract().asString();
            assertThat(unasked).doesNotContain("Sachertorte");
        } finally {
            given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
        }
    }

    @Test
    void aChangePublishedInTheShopBuildsTheWebsiteAtOnce() throws IOException {
        // the frame off: as if there were no such address
        this.stale(SECRET_VALUE).statusCode(NOT_FOUND);
        this.frameOn();
        this.stale("falsch").statusCode(NOT_FOUND);
        given().when().post("/api/extensions/unbekannt/stale").then().statusCode(NOT_FOUND);

        final String page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug",
                        "laden-" + System.nanoTime(), "title", "Laden")), "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        try {
            // online without a block of the shop: nothing to build
            given().when().post("/api/admin/pages/" + page + "/publish").then().statusCode(OK);
            final Instant before = this.siteBuilds.last().succeededAt();
            this.stale(SECRET_VALUE).statusCode(NO_CONTENT);
            assertThat(this.siteBuilds.last().succeededAt()).isEqualTo(before);

            // the block only in the draft: the website does not show it yet, still nothing to build
            this.save(page, Map.of("mode", "category", "category", "torten")).statusCode(OK);
            final Instant saved = this.siteBuilds.last().succeededAt();
            this.stale(SECRET_VALUE).statusCode(NO_CONTENT);
            assertThat(this.siteBuilds.last().succeededAt()).isEqualTo(saved);

            given().when().post("/api/admin/pages/" + page + "/publish").then().statusCode(OK);
            final Instant published = this.siteBuilds.last().succeededAt();
            this.stale(SECRET_VALUE).statusCode(NO_CONTENT);
            assertThat(this.siteBuilds.last().succeededAt()).isAfter(published);

            // no secret on CaYu's side: nobody is believed
            Files.delete(SECRET);
            this.stale(SECRET_VALUE).statusCode(NOT_FOUND);
        } finally {
            given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
        }
    }

    private ValidatableResponse stale(final String secret) {
        return given().header(ExtensionClient.SECRET_HEADER, secret).when().post("/api/extensions/laden/stale").then();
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

    /** The HTML of the products block — with the secret, while "running", for the language and the block it was asked for. */
    private void render(final HttpExchange exchange) throws IOException {
        final String question = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        final boolean known = SECRET_VALUE.equals(exchange.getRequestHeaders().getFirst(ExtensionClient.SECRET_HEADER));
        if (!known || !this.answering || !question.contains("\"block\":\"products\"") || !question.contains("\"language\":\"de\"")) {
            exchange.sendResponseHeaders(NOT_FOUND, -1);
            exchange.close();
            return;
        }
        this.answer(exchange, PRODUCT.getBytes(StandardCharsets.UTF_8));
    }

    private void site(final HttpExchange exchange) throws IOException {
        final boolean known = SECRET_VALUE.equals(exchange.getRequestHeaders().getFirst(ExtensionClient.SECRET_HEADER));
        if (!known || !this.answering) {
            exchange.sendResponseHeaders(NOT_FOUND, -1);
            exchange.close();
            return;
        }
        this.answer(exchange, SITE.getBytes(StandardCharsets.UTF_8));
    }

    /** Sends back what it got, with the secret only. */
    private void echo(final HttpExchange exchange) throws IOException {
        final byte[] body = exchange.getRequestBody().readAllBytes();
        this.answer(exchange, body);
    }

    private void big(final HttpExchange exchange) throws IOException {
        this.answer(exchange, new byte[TOO_BIG]);
    }

    private void exact(final HttpExchange exchange) throws IOException {
        final byte[] body = new byte[LARGEST];
        Arrays.fill(body, (byte) 'x');
        this.answer(exchange, body);
    }

    /** More than CaYu takes, without a length, then held open — until CaYu hangs up or {@link #HOLD} is over. */
    private void endless(final HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(OK, 0);
        final long until = System.nanoTime() + HOLD.toNanos();
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(new byte[TOO_BIG]);
            out.flush();
            while (System.nanoTime() < until) {
                out.write(' ');
                out.flush();
                Thread.sleep(HOLD_STEP.toMillis());
            }
        } catch (final IOException hungUp) {
            // CaYu closed the connection: what the test expects, nothing more to send
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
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
