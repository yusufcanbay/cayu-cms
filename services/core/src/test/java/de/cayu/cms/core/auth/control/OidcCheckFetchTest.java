package de.cayu.cms.core.auth.control;

import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import jakarta.ws.rs.WebApplicationException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Fetching the discovery document of a login, against a small server on this machine (plain http: the rule "https, not the own network" is checked
 * before, OidcSettingsTest).
 */
class OidcCheckFetchTest {

    private static final int OK = 200;
    private static final int NOT_FOUND = 404;
    /** One byte more than OidcCheck reads of an answer (64 KB). */
    private static final int TOO_LONG = 64 * 1024 + 1;

    /** An address on the internet (an IP, so no name has to be looked up) and one in the own network (RFC 1918). */
    private static final String PUBLIC = "https://93.184.215.14";
    private static final String INSIDE = "https://10.0.0.1";

    private HttpServer server;
    private String base;
    private final OidcCheck check = new OidcCheck();

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.start();
        this.base = "http://127.0.0.1:" + this.server.getAddress().getPort();
        this.check.objectMapper = JsonMapper.builder().build();
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    @Test
    void theIssuerNamedInTheDocumentComesBackAlsoWithASlashAtTheEnd() {
        this.answer("/realms/schule" + OidcCheck.DISCOVERY, OK, "{\"issuer\":\"" + this.base + "/realms/schule\"}");
        assertThat(this.check.named(this.base + "/realms/schule")).isEqualTo(this.base + "/realms/schule");
        assertThat(this.check.named(this.base + "/realms/schule/")).isEqualTo(this.base + "/realms/schule");
    }

    @Test
    void noDocumentOrNoIssuerIsNoLogin() {
        this.answer("/missing" + OidcCheck.DISCOVERY, NOT_FOUND, "{}");
        this.answer("/html" + OidcCheck.DISCOVERY, OK, "<html>Anmelden</html>");
        this.answer("/empty" + OidcCheck.DISCOVERY, OK, "{\"authorization_endpoint\":\"x\"}");
        for (final String path : new String[] {"/missing", "/html", "/empty"}) {
            assertThatThrownBy(() -> this.check.named(this.base + path)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.notOidc"));
        }
    }

    @Test
    void anAnswerLongerThanALoginWritesIsNotReadToTheEnd() {
        // a valid document, padded beyond the limit: cut off, it is no JSON any more
        final String padding = " ".repeat(TOO_LONG);
        this.answer("/long" + OidcCheck.DISCOVERY, OK, padding + "{\"issuer\":\"x\"}");
        assertThatThrownBy(() -> this.check.named(this.base + "/long")).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.notOidc"));
    }

    @Test
    void nobodyAnsweringIsUnreachable() throws IOException {
        final int closed;
        try (ServerSocket free = new ServerSocket(0)) {
            closed = free.getLocalPort();
        }
        assertThatThrownBy(() -> this.check.named("http://127.0.0.1:" + closed)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.unreachable"));
    }

    @Test
    void endpointsOnTheInternetAreTakenAsTheProviderNamesThem() {
        this.document("/ok", PUBLIC + "/auth", PUBLIC + "/token", PUBLIC + "/certs");
        final OidcCheck.Endpoints endpoints = this.check.endpoints(this.base + "/ok", false);
        assertThat(endpoints).isEqualTo(new OidcCheck.Endpoints(PUBLIC + "/auth", PUBLIC + "/token", PUBLIC + "/certs"));
    }

    @Test
    void anEndpointInTheOwnNetworkIsRefusedUnlessTheInstallationAllowsIt() {
        // the token endpoint is called by CaYu itself: pointing it into the own network would let CaYu call a service there
        this.document("/inside", PUBLIC + "/auth", INSIDE + "/token", PUBLIC + "/certs");
        assertThatThrownBy(() -> this.check.endpoints(this.base + "/inside", false)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.private"));
        assertThat(this.check.endpoints(this.base + "/inside", true).token()).isEqualTo(INSIDE + "/token");
        // the same for the keys and for plain http
        this.document("/keys", PUBLIC + "/auth", PUBLIC + "/token", INSIDE + "/certs");
        assertThatThrownBy(() -> this.check.endpoints(this.base + "/keys", false)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.private"));
        this.document("/plain", PUBLIC + "/auth", "http://93.184.215.14/token", PUBLIC + "/certs");
        assertThatThrownBy(() -> this.check.endpoints(this.base + "/plain", false)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.invalidAddress"));
    }

    @Test
    void aMissingEndpointOrAnotherIssuerIsNoProviderToUse() {
        this.answer("/nokeys" + OidcCheck.DISCOVERY, OK, "{\"issuer\":\"" + this.base + "/nokeys\",\"authorization_endpoint\":\"" + PUBLIC
                + "/auth\",\"token_endpoint\":\"" + PUBLIC + "/token\"}");
        assertThatThrownBy(() -> this.check.endpoints(this.base + "/nokeys", false)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.notOidc"));
        this.answer("/other" + OidcCheck.DISCOVERY, OK, "{\"issuer\":\"https://login.schule.example/realms/x\"}");
        assertThatThrownBy(() -> this.check.endpoints(this.base + "/other", false)).satisfies(error -> assertThat(code(error)).isEqualTo("oidc.issuerMismatch"));
    }

    /** A discovery document naming the address it is served from as issuer, with these endpoints. */
    private void document(final String path, final String authorization, final String token, final String jwks) {
        this.answer(path + OidcCheck.DISCOVERY, OK, "{\"issuer\":\"" + this.base + path + "\",\"authorization_endpoint\":\"" + authorization
                + "\",\"token_endpoint\":\"" + token + "\",\"jwks_uri\":\"" + jwks + "\"}");
    }

    private void answer(final String path, final int status, final String body) {
        this.server.createContext(path, exchange -> {
            final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    private static String code(final Throwable error) {
        final ErrorDto answer = (ErrorDto) ((WebApplicationException) error).getResponse().getEntity();
        return answer.code();
    }
}
