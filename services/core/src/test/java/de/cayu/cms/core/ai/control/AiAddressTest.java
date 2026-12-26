package de.cayu.cms.core.ai.control;

import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.core.Vertx;

import de.cayu.cms.core.common.AddressProblem;
import de.cayu.cms.core.form.control.WebhookSender;
import de.cayu.cms.core.form.control.WebhookTarget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Where the page goes for the AI check: to the address that was checked, and nowhere when the check refuses it. */
class AiAddressTest {

    private static final String HERE = "127.0.0.1";
    /** A name that never leads anywhere (RFC 6761): looked up a second time, the call would fail. */
    private static final String NAME = "ki.invalid";
    private static final int OK = 200;

    private final Vertx vertx = Vertx.vertx();
    private final AiService service = new AiService();
    private final AtomicReference<String> askedAs = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(HERE, 0), 0);
        this.server.createContext("/", exchange -> {
            this.askedAs.set(exchange.getRequestHeaders().getFirst("Host"));
            final byte[] answer = "{\"choices\": [{\"message\": {\"content\": \"Hallo\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(OK, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        this.server.start();
        this.service.vertx = this.vertx;
        this.service.objectMapper = JsonMapper.builder().build();
        this.service.start();
    }

    @AfterEach
    void stop() {
        this.service.stop();
        this.server.stop(0);
        this.vertx.closeAndAwait();
    }

    @Test
    void thePageGoesToTheAddressThatWasChecked() throws UnknownHostException {
        this.checkAnswers(new WebhookTarget.Checked(null, InetAddress.getByName(HERE)));

        assertThat(this.ask()).isEqualTo("Hallo");
        // the service still sees its own name
        assertThat(this.askedAs.get()).isEqualTo(NAME + ":" + this.server.getAddress().getPort());
    }

    @Test
    void anAddressRefusedIsNotAskedAndSaysWhy() {
        this.checkAnswers(new WebhookTarget.Checked(AddressProblem.PRIVATE_NETWORK, null));

        assertThat(catchThrowableOfType(AiFailure.class, this::ask).code()).isEqualTo("ai.addressPrivate");
        assertThat(this.askedAs.get()).isNull();
    }

    @Test
    void everyProblemHasItsOwnText() {
        assertThat(AiFailure.addressProblem(AddressProblem.INVALID)).isEqualTo("ai.addressInvalid");
        assertThat(AiFailure.addressProblem(AddressProblem.HTTPS_NEEDED)).isEqualTo("ai.addressHttps");
        assertThat(AiFailure.addressProblem(AddressProblem.UNKNOWN_HOST)).isEqualTo("ai.addressUnknownHost");
    }

    private void checkAnswers(final WebhookTarget.Checked checked) {
        this.service.webhookSender = new WebhookSender() {
            @Override
            public Uni<WebhookTarget.Checked> checked(final String url) {
                return Uni.createFrom().item(checked);
            }
        };
    }

    private String ask() {
        final String url = "http://" + NAME + ":" + this.server.getAddress().getPort() + "/v1";
        final AiSettingsService.Active settings = new AiSettingsService.Active("openai", url, "test", null, false);
        return this.service.ask(settings, new AiRequest("system", "Seite", List.of())).await().indefinitely();
    }
}
