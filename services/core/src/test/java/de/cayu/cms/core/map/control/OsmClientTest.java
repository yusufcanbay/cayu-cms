package de.cayu.cms.core.map.control;

import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
    /** What the server answers for an address in Berlin. */
    private String found = "[{\"lat\": \"52.5163\", \"lon\": \"13.3777\"}]";

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/search", this::search);
        this.server.createContext("/tiles/", exchange -> this.answer(exchange, 200, new byte[]{1, 2, 3}));
        this.server.createContext("/broken/", exchange -> this.answer(exchange, 503, new byte[0]));
        this.server.start();
        final String base = "http://127.0.0.1:" + this.server.getAddress().getPort();
        this.client = new OsmClient();
        this.client.objectMapper = JsonMapper.builder().build();
        this.client.siteConfig = new SiteConfig() {
            @Override
            public Path dir() {
                return Path.of("unused");
            }

            @Override
            public String baseUrl() {
                return "https://praxis.example ";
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

    /** An answer that is no place (a page of a proxy, a changed service): the server is not usable — an IOException, answered with "try later". */
    @Test
    void anAnswerThatIsNoPlaceIsAnError() {
        for (final String unusable : List.of("<html>Wartung</html>", "[{\"lat\": \"breit\", \"lon\": \"13.4\"}]", "[{}]",
                "[{\"lat\": \"NaN\", \"lon\": \"13.4\"}]", "[{\"lat\": \"90.1\", \"lon\": \"13.4\"}]", "[{\"lat\": \"52.5\", \"lon\": \"180.1\"}]")) {
            this.found = unusable;
            assertThatThrownBy(() -> this.client.geocode("Berlin", "de")).as(unusable).isInstanceOf(IOException.class);
        }
    }

    @Test
    void placesUpToTheEdgeOfTheEarthAreTaken() throws IOException {
        this.found = "[{\"lat\": \"-90\", \"lon\": \"180\"}]";
        assertThat(this.client.geocode("Berlin", "de")).contains(new Coordinates(-90, 180));
    }

    private void search(final HttpExchange exchange) throws IOException {
        final String query = exchange.getRequestURI().getRawQuery();
        this.requests.add(Map.of("query", query,
                "agent", String.valueOf(exchange.getRequestHeaders().getFirst("User-Agent")),
                "language", String.valueOf(exchange.getRequestHeaders().getFirst("Accept-Language"))));
        final String body = query.contains("Berlin") ? this.found : "[]";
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
