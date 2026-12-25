package de.cayu.cms.core.form.control;

import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.net.SocketAddress;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientRequest;
import io.vertx.mutiny.core.http.HttpClientResponse;
import io.vertx.core.buffer.Buffer;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;

/**
 * Sends the answers of a form as JSON to its webhook, signed so the receiver can tell they come from this website:
 * {@code X-CaYu-Signature: sha256=<HMAC-SHA256(secret, timestamp + "." + body)>}, {@code X-CaYu-Timestamp} (seconds),
 * {@code X-CaYu-Delivery} (an id, the same for the same answers). Fails unless the receiver answers 2xx in time; no
 * redirects are followed.
 */
@ApplicationScoped
public class WebhookSender {

    private static final int TIMEOUT_MS = 10_000;
    /** Standard ports of https and http (RFC 9110). */
    private static final int HTTPS_PORT = 443;
    private static final int HTTP_PORT = 80;
    /** Longest a whole delivery may take (connecting, sending, the answer): a receiver that answers drop by drop is cut off. */
    private static final Duration DELIVERY_TIMEOUT = Duration.ofSeconds(30);
    /** Bytes of the receiver's answer read at most: only the status counts, the rest is dropped with the connection. */
    private static final long MAX_ANSWER_BYTES = 64 * 1024;
    /** The target answered, but not with 2xx — or refused the sign-in (401/403). */
    static final String STATUS = "form.webhookStatus";
    static final String AUTH = "form.webhookAuth";
    /** How the body is signed (header X-CaYu-Signature). */
    private static final String SIGNATURE = "HmacSHA256";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    Vertx vertx;

    @ConfigProperty(name = "cayu.webhook.allow-private", defaultValue = "false")
    boolean allowPrivate;

    private HttpClient client;

    /** A webhook that did not take the answers: why, as the code of a message the admin explains. */
    public static class Refused extends RuntimeException {
        private final String code;

        public Refused(final String code, final String detail) {
            super(detail);
            this.code = code;
        }

        public String code() {
            return this.code;
        }

        /** The answer for the admin; a refused status or sign-in also says what the receiver answered. */
        public RuntimeException toApiError() {
            final boolean answered = STATUS.equals(this.code) || AUTH.equals(this.code);
            return answered ? ApiErrors.badRequest(this.code, Map.of(ErrorDto.STATUS, this.getMessage())) : ApiErrors.badRequest(this.code);
        }
    }

    @PostConstruct
    void start() {
        this.client = this.vertx.createHttpClient(new HttpClientOptions()
                .setConnectTimeout(TIMEOUT_MS)
                .setVerifyHost(true));
    }

    @PreDestroy
    void stop() {
        this.client.close().await().indefinitely();
    }

    public boolean allowsPrivate() {
        return this.allowPrivate;
    }

    /** A new key for signing (shown to the admin, who gives it to the receiver). */
    public static String newSecret() {
        final byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** null if the address may be used, else the code of the problem — checked off the event loop (it resolves names). */
    public Uni<String> problem(final String url) {
        return this.vertx.executeBlocking(() -> WebhookTarget.problem(url, this.allowPrivate));
    }

    /** The receiver's status code; fails ({@link Refused}) unless it is 2xx. */
    public Uni<Integer> send(final String url, final String secret, final WebhookAuth auth, final UUID delivery, final String body) {
        final Uni<WebhookTarget.Checked> checked = this.vertx.executeBlocking(() -> WebhookTarget.check(url, this.allowPrivate));
        return checked.flatMap(target -> {
            if (target.problem() != null) {
                return Uni.createFrom().failure(new Refused(target.problem(), "address not allowed"));
            }
            return this.post(url, target.address(), secret, auth, delivery, body);
        });
    }

    /**
     * Scheme, host and port of an address — what logs and mails may show of it: path and query often carry the receiver's secret. "?" when it
     * is no address.
     */
    public static String serverOf(final String url) {
        try {
            final URI uri = new URI(url.strip());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return "?";
            }
            final String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
            return uri.getScheme() + "://" + uri.getHost() + port;
        } catch (final URISyntaxException _) {
            // no address: nothing of it is shown
            return "?";
        }
    }

    /** The port of an address, or the one of its scheme (https 443, http 80). */
    private static int portOf(final String url) {
        final URI uri = URI.create(url.strip());
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? HTTPS_PORT : HTTP_PORT;
    }

    /** Whether two addresses lead to the same server (scheme, host and port) — a saved sign-in only goes there. */
    public static boolean sameServer(final String one, final String other) {
        if (one == null || other == null) {
            return false;
        }
        try {
            final URI first = new URI(one.strip());
            final URI second = new URI(other.strip());
            return first.getScheme() != null && first.getHost() != null && first.getScheme().equalsIgnoreCase(second.getScheme())
                    && first.getHost().equalsIgnoreCase(second.getHost()) && first.getPort() == second.getPort();
        } catch (final URISyntaxException _) {
            // one of them is no address: they are not the same
            return false;
        }
    }

    private Uni<Integer> post(final String url, final InetAddress address, final String secret, final WebhookAuth auth, final UUID delivery,
                              final String body) {
        final String timestamp = String.valueOf(Instant.now().getEpochSecond());
        final RequestOptions request = new RequestOptions()
                .setMethod(HttpMethod.POST)
                .setAbsoluteURI(url.strip())
                .setFollowRedirects(false)
                .setIdleTimeout(TIMEOUT_MS)
                .putHeader("Content-Type", "application/json; charset=utf-8")
                .putHeader("User-Agent", "CaYu-CMS")
                .putHeader("X-CaYu-Delivery", delivery.toString())
                .putHeader("X-CaYu-Timestamp", timestamp)
                .putHeader("X-CaYu-Signature", "sha256=" + signature(secret, timestamp + "." + body));
        if (address != null) {
            // to the address that was checked — the name stays in Host and for TLS
            request.setServer(SocketAddress.inetSocketAddress(portOf(url), address.getHostAddress()));
        }
        if (auth != null) {
            auth.header().forEach(request::putHeader);
        }
        final AtomicReference<HttpClientRequest> sending = new AtomicReference<>();
        final Uni<HttpClientResponse> response = this.client.request(request)
                .invoke(sending::set)
                .flatMap(sent -> sent.send(Buffer.buffer(body, "UTF-8")));
        return response
                .flatMap(WebhookSender::statusOf)
                .ifNoItem().after(DELIVERY_TIMEOUT).failWith(TimeoutException::new)
                .onFailure().invoke(() -> WebhookSender.reset(sending.get()))
                .onFailure(error -> !(error instanceof Refused)).transform(error -> {
                    Log.debugf("webhook to %s: %s", serverOf(url), error.toString());
                    final String text = String.valueOf(error.getMessage()).toLowerCase();
                    final boolean tls = error instanceof javax.net.ssl.SSLException || text.contains("ssl") || text.contains("certificate");
                    return new Refused(tls ? "form.webhookTls" : "form.webhookUnreachable", error.toString());
                })
                .flatMap(this::accepted);
    }

    /** The status, once the answer is read — at most {@link #MAX_ANSWER_BYTES} of it, a longer one ends with its connection. */
    private static Uni<Integer> statusOf(final HttpClientResponse response) {
        final AtomicLong read = new AtomicLong();
        return response.toMulti()
                .select().first(chunk -> read.addAndGet(chunk.length()) <= MAX_ANSWER_BYTES)
                .collect().last()
                .eventually(() -> {
                    if (read.get() > MAX_ANSWER_BYTES) {
                        response.request().connection().close().subscribe().with(ignored -> { }, WebhookSender::closeFailed);
                    }
                })
                .map(ignored -> response.statusCode());
    }

    /** A delivery that failed or took too long: its connection is given up, never left open. */
    private static void reset(final HttpClientRequest request) {
        if (request != null) {
            request.reset();
        }
    }

    private static void closeFailed(final Throwable error) {
        Log.debugf("webhook: closing a too long answer failed: %s", error.toString());
    }

    /** 2xx: the receiver took it; any other status is a refusal. */
    private Uni<Integer> accepted(final int status) {
        if (Response.Status.Family.familyOf(status) == Response.Status.Family.SUCCESSFUL) {
            return Uni.createFrom().item(status);
        }
        return Uni.createFrom().failure(this.refusedFor(status));
    }

    /** 401/403: the endpoint did not take the sign-in (or wants one) — the admin knows what to look at. */
    private Refused refusedFor(final int status) {
        final boolean signIn = status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN;
        return new Refused(signIn ? AUTH : STATUS, String.valueOf(status));
    }

    /** Hex of HMAC-SHA256 — the receiver computes the same over "timestamp.body" with its copy of the key. */
    static String signature(final String secret, final String content) {
        try {
            final Mac mac = Mac.getInstance(SIGNATURE);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), SIGNATURE));
            return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (final GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
