package de.cayu.cms.core.map.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.cayu.cms.core.publish.control.SiteConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The client of OpenStreetMap against a server of the test — no test talks to the real one. It names itself and the
 * website, asks in the language of the page, and keeps a second between address searches (Nominatim policy).
 */
class OsmClientTest {

    private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private OsmClient client;

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/search", this::search);
        this.server.createContext("/tiles/", exchange -> this.answer(exchange, 200, new byte[]{1, 2, 3}));
        this.server.createContext("/broken/", exchange -> this.answer(exchange, 503, new byte[0]));
        this.server.start();
        final String base = "http://127.0.0.1:" + this.server.getAddress().getPort();
        this.client = new OsmClient();
        this.client.objectMapper = new ObjectMapper();
        this.client.siteConfig = new SiteConfig() {
            @Override
            public Path dir() {
                return Path.of("unused");
            }

            @Override
            public String baseUrl() {
                return "https://praxis.example ";
            }

            @Override
            public ZoneId timeZone() {
                return ZoneId.of("Europe/Berlin");
            }
        };
        this.client.searchUrl = base + "/search?q=";
        this.client.tilesUrl = base + "/tiles/%d/%d/%d.png";
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    @Test
    void addressIsFoundNamedAndAskedInTheLanguageOfThePage() throws IOException {
        assertThat(this.client.geocode("Pariser Platz 1, Berlin", "de")).contains(new Coordinates(52.5163, 13.3777));
        assertThat(this.client.geocode("Nirgendwo", "en")).isEmpty();

        final Map<String, String> first = this.requests.getFirst();
        assertThat(first.get("query")).isEqualTo("q=Pariser+Platz+1%2C+Berlin");
        assertThat(first.get("agent")).isEqualTo("CaYu-CMS (+https://praxis.example)");
        assertThat(first.get("language")).isEqualTo("de");
        assertThat(this.requests.get(1).get("language")).isEqualTo("en");
    }

    @Test
    void addressSearchesAreASecondApart() throws IOException {
        this.client.geocode("Nirgendwo", "de");
        final long before = System.currentTimeMillis();
        this.client.geocode("Nirgendwo", "de");
        assertThat(System.currentTimeMillis() - before).isGreaterThanOrEqualTo(900);
    }

    @Test
    void tileIsLoadedAndAnAnswerOtherThanOkIsAnError() throws IOException {
        assertThat(this.client.tile(16, 35210, 21493)).containsExactly(1, 2, 3);

        this.client.tilesUrl = this.client.tilesUrl.replace("/tiles/", "/broken/");
        assertThatThrownBy(() -> this.client.tile(16, 1, 2)).isInstanceOf(IOException.class).hasMessageContaining("HTTP 503");
    }

    private void search(final HttpExchange exchange) throws IOException {
        final String query = exchange.getRequestURI().getRawQuery();
        this.requests.add(Map.of("query", query,
                "agent", String.valueOf(exchange.getRequestHeaders().getFirst("User-Agent")),
                "language", String.valueOf(exchange.getRequestHeaders().getFirst("Accept-Language"))));
        final String body = query.contains("Berlin") ? "[{\"lat\": \"52.5163\", \"lon\": \"13.3777\"}]" : "[]";
        this.answer(exchange, 200, body.getBytes(StandardCharsets.UTF_8));
    }

    private void answer(final HttpExchange exchange, final int status, final byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }
}
