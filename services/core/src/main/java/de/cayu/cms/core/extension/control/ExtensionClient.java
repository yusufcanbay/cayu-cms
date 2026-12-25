package de.cayu.cms.core.extension.control;

import java.net.HttpURLConnection;
import java.time.Duration;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.core.http.HttpClient;
import io.vertx.mutiny.core.http.HttpClientResponse;
import io.vertx.core.buffer.Buffer;

/**
 * Asks a program next to CaYu (inside the Docker network, never over the internet): the description of its blocks, the HTML of one. Every call carries
 * the shared secret of the extension; anything but 200 within a few seconds counts as no answer — CaYu then goes on without it.
 */
@ApplicationScoped
public class ExtensionClient {

    /** The head carrying the secret, both ways (the extension sends it with "stale"). */
    public static final String SECRET_HEADER = "X-Cayu-Extension-Secret";
    /** Longest a call may take — the extension is next door; a website is never held up longer by one. */
    static final Duration TIMEOUT = Duration.ofSeconds(5);
    /** Most bytes of an answer: a description or a block, not a whole catalogue. */
    static final int MAX_ANSWER_BYTES = 1024 * 1024;
    private static final String TOO_BIG = "answer larger than " + MAX_ANSWER_BYTES + " bytes";

    @Inject
    Vertx vertx;

    private HttpClient client;

    /** No answer CaYu can use: refused, another status, too big, too slow. */
    public static class NoAnswer extends RuntimeException {
        public NoAnswer(final String reason) {
            super(reason);
        }
    }

    @PostConstruct
    void start() {
        this.client = this.vertx.createHttpClient(new HttpClientOptions().setConnectTimeout((int) TIMEOUT.toMillis()));
    }

    @PreDestroy
    void stop() {
        this.client.close().await().indefinitely();
    }

    public Uni<String> get(final String url, final String secret) {
        return this.call(HttpMethod.GET, url, secret, null);
    }

    public Uni<String> post(final String url, final String secret, final String json) {
        return this.call(HttpMethod.POST, url, secret, json);
    }

    private Uni<String> call(final HttpMethod method, final String url, final String secret, final String json) {
        final RequestOptions options = new RequestOptions().setMethod(method).setAbsoluteURI(url).putHeader(SECRET_HEADER, secret);
        if (json != null) {
            options.putHeader("Content-Type", "application/json");
        }
        final Uni<String> answer = this.client.request(options)
                .flatMap(request -> {
                    if (json == null) {
                        return request.send();
                    }
                    return request.send(Buffer.buffer(json));
                })
                .flatMap(this::body);
        return answer.ifNoItem().after(TIMEOUT).failWith(() -> new NoAnswer("no answer within " + TIMEOUT.toSeconds() + " s"));
    }

    private Uni<String> body(final HttpClientResponse response) {
        if (response.statusCode() != HttpURLConnection.HTTP_OK) {
            return Uni.createFrom().failure(new NoAnswer("status " + response.statusCode()));
        }
        // read piece by piece and hang up as soon as the answer is too big: never held in memory beyond the limit, not even with no length given
        final Buffer read = Buffer.buffer();
        return response.toMulti()
                .onItem().invoke(piece -> {
                    if (read.length() + piece.length() > MAX_ANSWER_BYTES) {
                        response.request().reset();
                        throw new NoAnswer(TOO_BIG);
                    }
                    read.appendBuffer(piece);
                })
                .collect().last()
                .map(_ -> read.toString());
    }
}
