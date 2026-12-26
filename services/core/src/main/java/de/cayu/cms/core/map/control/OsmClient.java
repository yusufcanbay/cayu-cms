package de.cayu.cms.core.map.control;

import tools.jackson.core.JacksonException;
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
    /** Between two address searches: at most one a second (usage policy of Nominatim). */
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

    /** Coordinates of the best match, empty if the address is unknown; an answer that is none (a page of a proxy) is an {@link IOException}. */
    public Optional<Coordinates> geocode(final String address, final String language) throws IOException {
        final HttpRequest request = this.request(this.searchUrl + URLEncoder.encode(address, StandardCharsets.UTF_8))
                .header("Accept-Language", language)
                .build();
        final byte[] answer = this.search(request);
        try {
            final JsonNode results = this.objectMapper.readTree(answer);
            if (!results.isArray() || results.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(place(results.get(0)));
        } catch (final JacksonException | NumberFormatException exception) {
            // without its message, which quotes the answer
            throw new IOException("unreadable answer of the address search (" + exception.getClass().getSimpleName() + ")", exception);
        }
    }

    private static Coordinates place(final JsonNode match) throws IOException {
        final double lat = Double.parseDouble(match.path("lat").asString(""));
        final double lon = Double.parseDouble(match.path("lon").asString(""));
        final Coordinates place = new Coordinates(lat, lon);
        if (!place.onEarth()) {
            throw new IOException("the address search named a place that is not on earth");
        }
        return place;
    }

    /** One tile of the standard map: PNG, 256 × 256 pixels. */
    public byte[] tile(final int zoom, final int column, final int row) throws IOException {
        return this.send(this.request(String.format(this.tilesUrl, zoom, column, row)).build());
    }

    private HttpRequest.Builder request(final String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("User-Agent", "CaYu-CMS (+" + this.siteConfig.baseUrl().strip() + ")");
    }

    /** An address search: at least a second after the one before (Nominatim policy). */
    private synchronized byte[] search(final HttpRequest request) throws IOException {
        try {
            this.awaitPause();
            return this.send(request);
        } finally {
            this.lastSearch = System.currentTimeMillis();
        }
    }

    private void awaitPause() throws IOException {
        final long wait = this.lastSearch + PAUSE_MILLIS - System.currentTimeMillis();
        if (wait <= 0) {
            return;
        }
        try {
            Thread.sleep(wait);
        } catch (final InterruptedException exception) {
            throw interrupted(exception);
        }
    }

    /** One request at a time. */
    private synchronized byte[] send(final HttpRequest request) throws IOException {
        try {
            final HttpResponse<byte[]> response = this.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + response.statusCode() + " from " + request.uri().getHost());
            }
            return response.body();
        } catch (final InterruptedException exception) {
            throw interrupted(exception);
        }
    }

    private static IOException interrupted(final InterruptedException exception) {
        Thread.currentThread().interrupt();
        return new IOException("interrupted", exception);
    }
}
