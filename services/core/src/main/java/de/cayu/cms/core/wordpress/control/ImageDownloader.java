package de.cayu.cms.core.wordpress.control;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientRequest;
import io.vertx.mutiny.core.http.HttpClientResponse;

import de.cayu.cms.core.common.PinnedConnection;
import de.cayu.cms.core.common.PublicAddresses;
import de.cayu.cms.core.media.control.MediaProcessor;

/**
 * Loads an image of the old WordPress site once, for the import. Only from that site's own host (with or without
 * "www."), only http(s), no redirects, at most the size of an upload — and never from an address inside the own
 * network: a prepared export must not make the server look into it (SSRF). It connects to the very address that was checked. Blocking — worker
 * thread only.
 */
@ApplicationScoped
public class ImageDownloader {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** Without a byte from the server. */
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    /** The whole image, headers and bytes: a server sending a byte now and then must not hold the import for ever (the timeout above starts again with each). */
    private static final Duration WHOLE_TIMEOUT = Duration.ofSeconds(60);
    /** Ports a website's images are served on: http, https (RFC 9110) — written out or left away. */
    private static final Set<Integer> WEB_PORTS = Set.of(80, 443);

    /** Tests serve the old site from localhost — never on a real server. */
    @ConfigProperty(name = "cayu.import.allow-private-hosts", defaultValue = "false")
    boolean allowPrivateHosts;

    /** WHOLE_TIMEOUT — a field: a test waits seconds, not a minute. */
    Duration wholeTimeout = WHOLE_TIMEOUT;

    /** At most the size of an upload — a field: a test checks the limit with a few bytes, not twice 50 MB. */
    long maxBytes = MediaProcessor.MAX_BYTES;

    /** How a name becomes addresses — a field: a test answers for a website that does not exist. */
    interface NameLookup {
        InetAddress[] addressesOf(String host) throws UnknownHostException;
    }

    NameLookup lookup = InetAddress::getAllByName;

    @Inject
    Vertx vertx;

    private HttpClient client;

    @PostConstruct
    void start() {
        this.client = this.vertx.createHttpClient(new HttpClientOptions()
                .setConnectTimeout((int) CONNECT_TIMEOUT.toMillis())
                .setVerifyHost(true));
    }

    @PreDestroy
    void stop() {
        this.client.close().await().indefinitely();
    }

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
            final InetAddress[] addresses = this.lookup.addressesOf(uri.getHost());
            for (final InetAddress address : addresses) {
                if (!this.allowPrivateHosts && !PublicAddresses.isPublic(address)) {
                    Log.warnf("import: %s points into a private network, not loaded", uri.getHost());
                    return null;
                }
            }
            return this.load(uri, addresses[0]);
        } catch (final IOException | IllegalArgumentException exception) {
            Log.debugf("import: %s not loaded: %s", url, exception.getMessage());
            return null;
        }
    }

    /** The image from the address that was checked, or null. */
    private byte[] load(final URI uri, final InetAddress address) {
        final RequestOptions request = new RequestOptions()
                .setMethod(HttpMethod.GET)
                .setAbsoluteURI(uri.toASCIIString())
                .setFollowRedirects(false)
                .setIdleTimeout(TIMEOUT.toMillis())
                .putHeader("User-Agent", "CaYu-CMS");
        PinnedConnection.to(request, uri, address);
        final AtomicReference<HttpClientRequest> sending = new AtomicReference<>();
        final Uni<HttpClientResponse> response = this.client.request(request)
                .invoke(sending::set)
                .flatMap(HttpClientRequest::send);
        final CompletableFuture<byte[]> loaded = response.flatMap(this::imageOf).subscribeAsCompletionStage();
        try {
            return loaded.get(this.wholeTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (final TimeoutException _) {
            loaded.cancel(true);
            reset(sending.get());
            Log.debugf("import: %s took longer than %s, not loaded", uri, this.wholeTimeout);
            return null;
        } catch (final ExecutionException exception) {
            reset(sending.get());
            Log.debugf("import: %s not loaded: %s", uri, exception.getCause());
            return null;
        } catch (final InterruptedException _) {
            // the server is shutting down: stop here, the interrupt stays set for whoever waits
            reset(sending.get());
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** The bytes of the answer; fails for any status but 200, and as soon as there are more than an upload may have. */
    private Uni<byte[]> imageOf(final HttpClientResponse response) {
        if (response.statusCode() != HttpURLConnection.HTTP_OK) {
            return Uni.createFrom().failure(new IOException("HTTP " + response.statusCode()));
        }
        final Buffer image = Buffer.buffer();
        return response.toMulti()
                .invoke(chunk -> {
                    if (image.length() + chunk.length() > this.maxBytes) {
                        throw new IllegalStateException("larger than an upload may be");
                    }
                    image.appendBuffer(chunk);
                })
                .collect().last()
                .map(_ -> image.getBytes());
    }

    /** Given up: its connection is closed, a slow or endless server sends nothing more. */
    private static void reset(final HttpClientRequest request) {
        if (request != null) {
            request.reset();
        }
    }

    private static String withoutWww(final String host) {
        final String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }
}
