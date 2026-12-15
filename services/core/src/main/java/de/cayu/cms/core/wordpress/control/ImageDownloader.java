package de.cayu.cms.core.wordpress.control;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
    /** Until the answer's headers are there. */
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    /** The whole image, headers and bytes: a server sending a byte now and then must not hold the import for ever (the timeout above ends with the headers). */
    private static final Duration WHOLE_TIMEOUT = Duration.ofSeconds(60);
    /** The answer with the image (RFC 9110, 15.3.1) — anything else is no image. */
    private static final int HTTP_OK = 200;
    /** Ports a website's images are served on: http, https (RFC 9110) — written out or left away. */
    private static final Set<Integer> WEB_PORTS = Set.of(80, 443);

    /** Tests serve the old site from localhost — never on a real server. */
    @ConfigProperty(name = "cayu.import.allow-private-hosts", defaultValue = "false")
    boolean allowPrivateHosts;

    /** WHOLE_TIMEOUT — a field: a test waits seconds, not a minute. */
    Duration wholeTimeout = WHOLE_TIMEOUT;

    /** At most the size of an upload — a field: a test checks the limit with a few bytes, not twice 50 MB. */
    long maxBytes = MediaProcessor.MAX_BYTES;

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
            // more than an upload may be: the body handler stops reading and fails (ExecutionException below)
            final HttpResponse.BodyHandler<byte[]> limited = HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), this.maxBytes);
            final CompletableFuture<HttpResponse<byte[]>> sent = this.client.sendAsync(HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(), limited);
            try {
                final HttpResponse<byte[]> response = sent.get(this.wholeTimeout.toMillis(), TimeUnit.MILLISECONDS);
                return response.statusCode() == HTTP_OK ? response.body() : null;
            } catch (final TimeoutException exception) {
                // cancelling closes the connection: the slow server sends nothing more
                sent.cancel(true);
                Log.debugf("import: %s took longer than %s, not loaded", url, this.wholeTimeout);
                return null;
            } catch (final ExecutionException exception) {
                final Throwable reason = exception.getCause();
                Log.debugf("import: %s not loaded: %s", url, reason);
                return null;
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
