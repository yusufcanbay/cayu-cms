package de.cayu.cms.core.map.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.publish.control.SiteConfig;

/**
 * The only place where CaYu CMS talks to an outside server — and only when someone in the admin asks for a map:
 * address search (Nominatim) and map tiles of OpenStreetMap. Follows their usage policies: a User-Agent naming the
 * software and the website, one request at a time, address searches at most once per second, nothing in bulk.
 * Blocking — call from a worker thread.
 */
@ApplicationScoped
public class OsmClient {

    private static final String SEARCH = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=";
    private static final String TILES = "https://tile.openstreetmap.org/%d/%d/%d.png";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final long PAUSE_MILLIS = 1000;

    @Inject
    SiteConfig siteConfig;

    @Inject
    ObjectMapper objectMapper;

    /** The addresses of OpenStreetMap — a test puts in a server of its own. */
    String searchUrl = SEARCH;
    String tilesUrl = TILES;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private long lastSearch;

    /** Coordinates of the best match, empty if the address is unknown. */
    public Optional<Coordinates> geocode(final String address, final String language) throws IOException {
        final HttpRequest request = this.request(this.searchUrl + URLEncoder.encode(address, StandardCharsets.UTF_8))
                .header("Accept-Language", language)
                .build();
        final JsonNode results = this.objectMapper.readTree(this.send(request, true));
        if (!results.isArray() || results.isEmpty()) {
            return Optional.empty();
        }
        final JsonNode best = results.get(0);
        return Optional.of(new Coordinates(Double.parseDouble(best.path("lat").asString()),
                Double.parseDouble(best.path("lon").asString())));
    }

    /** One tile of the standard map: PNG, 256 × 256 pixels. */
    public byte[] tile(final int zoom, final int column, final int row) throws IOException {
        return this.send(this.request(String.format(this.tilesUrl, zoom, column, row)).build(), false);
    }

    private HttpRequest.Builder request(final String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("User-Agent", "CaYu-CMS (+" + this.siteConfig.baseUrl().strip() + ")");
    }

    /** One request at a time; address searches at least a second apart (Nominatim policy). */
    private synchronized byte[] send(final HttpRequest request, final boolean search) throws IOException {
        try {
            final long wait = this.lastSearch + PAUSE_MILLIS - System.currentTimeMillis();
            if (search && wait > 0) {
                Thread.sleep(wait);
            }
            final HttpResponse<byte[]> response = this.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + response.statusCode() + " from " + request.uri().getHost());
            }
            return response.body();
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", exception);
        } finally {
            if (search) {
                this.lastSearch = System.currentTimeMillis();
            }
        }
    }
}
