package de.cayu.cms.core.wordpress.control;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.vertx.mutiny.core.Vertx;

import static org.assertj.core.api.Assertions.assertThat;

/** The limits of loading an image of the old website (Fable review 16.11., 20d): size, the whole time, the number per import. */
class ImageDownloaderLimitsTest {

    private static final String HOST = "127.0.0.1";
    /** The size limit of this test (bytes) instead of 50 MB: the same comparison, little memory. */
    private static final int MAX_BYTES = 1000;
    /** Let the system choose a free port. */
    private static final int ANY_PORT = 0;
    /** Connections waiting to be taken by the test server — one at a time is enough here. */
    private static final int BACKLOG = 1;
    private static final int HTTP_OK = 200;
    private static final int HTTP_NOT_FOUND = 404;
    /** The whole time a test allows: short, so the slow server is cut off within seconds. */
    private static final Duration SHORT_WHOLE = Duration.ofSeconds(1);
    /** The slow server: one byte, then this pause — far longer than SHORT_WHOLE allows in total. */
    private static final Duration TRICKLE_PAUSE = Duration.ofMillis(200);
    /** How many bytes the slow server would trickle: TRICKLE_PAUSE times this is far beyond SHORT_WHOLE. */
    private static final int TRICKLE_BYTES = 50;
    /** Cut off soon after SHORT_WHOLE — not after all the trickled bytes (10 s). */
    private static final Duration CUT_OFF_WITHIN = Duration.ofSeconds(3);

    private static final Vertx VERTX = Vertx.vertx();

    private final ImageDownloader downloader = new ImageDownloader();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(HOST, ANY_PORT), BACKLOG);
        this.server.createContext("/exactly", exchange -> this.answer(exchange.getResponseBody(), exchange, MAX_BYTES));
        this.server.createContext("/one-more", exchange -> this.answer(exchange.getResponseBody(), exchange, MAX_BYTES + 1));
        this.server.createContext("/gone", exchange -> {
            exchange.sendResponseHeaders(HTTP_NOT_FOUND, -1);
            exchange.close();
        });
        this.server.createContext("/slow", exchange -> {
            exchange.sendResponseHeaders(HTTP_OK, TRICKLE_BYTES);
            try (OutputStream body = exchange.getResponseBody()) {
                for (int i = 0; i < TRICKLE_BYTES; i++) {
                    body.write('x');
                    body.flush();
                    Thread.sleep(TRICKLE_PAUSE);
                }
            } catch (final IOException | InterruptedException exception) {
                // the downloader closed the connection: what this test wants to see
            }
        });
        this.server.start();
        // the test server is on this machine: as in the Quarkus tests
        this.downloader.allowPrivateHosts = true;
        this.downloader.wholeTimeout = SHORT_WHOLE;
        this.downloader.maxBytes = MAX_BYTES;
        this.downloader.vertx = VERTX;
        this.downloader.start();
    }

    @AfterAll
    static void close() {
        VERTX.closeAndAwait();
    }

    @AfterEach
    void stop() {
        this.downloader.stop();
        this.server.stop(0);
    }

    @Test
    void anImageUpToTheSizeOfAnUploadIsLoadedOneByteMoreIsNot() {
        assertThat(this.downloader.download(this.url("/exactly"), HOST)).hasSize((int) MAX_BYTES);
        assertThat(this.downloader.download(this.url("/one-more"), HOST)).isNull();
    }

    /** The name leads somewhere only once, when it is checked: a second lookup (here: a name that does not exist, RFC 6761) would find nothing. */
    @Test
    void theImageComesFromTheAddressThatWasChecked() {
        final String site = "alte-praxis.invalid";
        this.downloader.lookup = host -> new InetAddress[] {InetAddress.getByName(HOST)};
        final String url = "http://" + site + ":" + this.server.getAddress().getPort() + "/exactly";
        assertThat(this.downloader.download(url, site)).hasSize(MAX_BYTES);
    }

    @Test
    void anAnswerOtherThanOkIsNoImage() {
        assertThat(this.downloader.download(this.url("/gone"), HOST)).isNull();
    }

    @Test
    void aServerSendingAByteNowAndThenIsCutOffAfterTheWholeTime() {
        final Instant start = Instant.now();
        assertThat(this.downloader.download(this.url("/slow"), HOST)).isNull();
        assertThat(Duration.between(start, Instant.now())).isLessThan(CUT_OFF_WITHIN);
    }

    @Test
    void oneImportLoadsAtMostItsNumberOfImages() {
        assertThat(WordPressImportService.mayLoadAnother(WordPressImportService.MAX_IMAGES - 1)).isTrue();
        assertThat(WordPressImportService.mayLoadAnother(WordPressImportService.MAX_IMAGES)).isFalse();
    }

    private void answer(final OutputStream body, final HttpExchange exchange, final long size) throws IOException {
        exchange.sendResponseHeaders(HTTP_OK, size);
        try (body) {
            body.write(new byte[(int) size]);
        } catch (final IOException exception) {
            // the downloader stopped reading at its limit: what the test wants
        }
    }

    private String url(final String path) {
        return "http://" + HOST + ":" + this.server.getAddress().getPort() + path;
    }
}
