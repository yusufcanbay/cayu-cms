package de.cayu.cms.core.wordpress.control;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;

import de.cayu.cms.core.common.PublicAddresses;
import de.cayu.cms.core.media.control.MediaProcessor;

/**
 * Loads an image of the old WordPress site once, for the import. Only from that site's own host (with or without
 * "www."), only http(s), no redirects, at most the size of an upload — and never from an address inside the own
 * network: a prepared export must not make the server look into it (SSRF). Blocking — worker thread only.
 */
@ApplicationScoped
public class ImageDownloader {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    /** Ports a website's images are served on: http, https (RFC 9110) — written out or left away. */
    private static final Set<Integer> WEB_PORTS = Set.of(80, 443);

    /** Tests serve the old site from localhost — never on a real server. */
    @ConfigProperty(name = "cayu.import.allow-private-hosts", defaultValue = "false")
    boolean allowPrivateHosts;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /** The image's bytes, or null if it may not or could not be loaded. */
    public byte[] download(final String url, final String allowedHost) {
        try {
            final URI uri = URI.create(url);
            // no address of the old website in the export (allowedHost null): no image is known to be its own
            // only the web's own ports: an address like http://host:6379/ would knock on other services (an installation that allows its own
            // network, like the tests, may use any)
            if (!this.allowPrivateHosts && uri.getPort() > 0 && !WEB_PORTS.contains(uri.getPort())) {
                return null;
            }
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null || allowedHost == null
                    || !withoutWww(uri.getHost()).equals(withoutWww(allowedHost))) {
                return null;
            }
            for (final InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                if (!this.allowPrivateHosts && !PublicAddresses.isPublic(address)) {
                    Log.warnf("import: %s points into a private network, not loaded", uri.getHost());
                    return null;
                }
            }
            final HttpResponse<InputStream> response = this.client.send(
                    HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return null;
                }
                final byte[] bytes = body.readNBytes((int) MediaProcessor.MAX_BYTES + 1);
                return bytes.length > MediaProcessor.MAX_BYTES ? null : bytes;
            }
        } catch (final IOException | IllegalArgumentException exception) {
            Log.debugf("import: %s not loaded: %s", url, exception.getMessage());
            return null;
        } catch (final InterruptedException exception) {
            // the server is shutting down: stop here, the interrupt stays set for whoever waits
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private static String withoutWww(final String host) {
        final String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }
}
