package de.cayu.cms.core.health.control;

import java.net.HttpURLConnection;
import java.net.URI;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Instant;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientResponse;

/**
 * Asks the website at its own address, as a visitor would — through the name (DNS), Caddy and the HTTPS certificate. Over the Vert.x client: the
 * chain stays on its Vert.x context, so a database step may follow.
 */
@ApplicationScoped
public class WebsiteProbe {

    private static final int TIMEOUT_MS = 10_000;

    @Inject
    Vertx vertx;

    private HttpClient client;

    /** What the website answered: whether it did ({@code reachable}), whether its certificate was refused, until when the certificate is valid. */
    public record Answer(boolean reachable, boolean certificateInvalid, Instant validUntil) {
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

    public Uni<Answer> ask(final URI address) {
        final RequestOptions request = new RequestOptions()
                .setMethod(HttpMethod.HEAD)
                .setAbsoluteURI(address.toString())
                .setFollowRedirects(false)
                .setTimeout(TIMEOUT_MS)
                .putHeader("User-Agent", "CaYu-CMS");
        final Uni<HttpClientResponse> response = this.client.request(request).flatMap(sent -> sent.send());
        return response.map(this::answered).onFailure().recoverWithItem(this::failed);
    }

    private Answer answered(final HttpClientResponse response) {
        final SSLSession session = response.request().connection().sslSession();
        final Instant validUntil = session != null ? validUntil(session) : null;
        // 5xx: Caddy is there, but not the website
        final boolean reachable = response.statusCode() < HttpURLConnection.HTTP_INTERNAL_ERROR;
        if (!reachable) {
            Log.debugf("website answered %d", response.statusCode());
        }
        return new Answer(reachable, false, validUntil);
    }

    private static Instant validUntil(final SSLSession session) {
        try {
            final Certificate[] chain = session.getPeerCertificates();
            if (chain.length > 0 && chain[0] instanceof final X509Certificate own) {
                return own.getNotAfter().toInstant();
            }
        } catch (final SSLPeerUnverifiedException _) {
            // no certificate shown: nothing to say about its end — the connection itself was accepted
        }
        return null;
    }

    private Answer failed(final Throwable error) {
        Log.debugf("website did not answer: %s", error.toString());
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SSLException) {
                return new Answer(false, true, null);
            }
        }
        return new Answer(false, false, null);
    }
}
