package de.cayu.cms.core.auth.control;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.AddressProblem;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.form.control.WebhookSender;
import de.cayu.cms.core.form.control.WebhookTarget;

/**
 * Checks the address of a login set up in the admin (#33). quarkus-oidc fetches from it on every sign-in (discovery, keys): like a webhook, it must
 * be https and on the internet — unless the installation allows its own network (CAYU_WEBHOOK_ALLOW_PRIVATE), e.g. a Keycloak next to it. "Check
 * connection" also fetches the discovery document and compares the issuer named there.
 */
@ApplicationScoped
public class OidcCheck {

    /** Where every provider describes itself (OpenID Connect Discovery 1.0 §4). */
    static final String DISCOVERY = "/.well-known/openid-configuration";
    /** As long as a provider may take to answer. */
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    /** A discovery document is a few KB; more is no provider — read no further. */
    private static final int MAX_ANSWER_BYTES = 64 * 1024;
    private static final String UNREACHABLE = "oidc.unreachable";
    private static final String NOT_OIDC = "oidc.notOidc";
    private static final String ISSUER_MISMATCH = "oidc.issuerMismatch";
    private static final String ISSUER = "issuer";

    @Inject
    WebhookSender webhookSender;

    @Inject
    ObjectMapper objectMapper;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();

    /** null if the address may be used, else the code of the problem (private network, unknown name). */
    public Uni<String> problem(final String issuer) {
        final Uni<AddressProblem> found = this.webhookSender.problem(issuer);
        return found.onItem().ifNotNull().transform(OidcCheck::addressProblem);
    }

    /** The provider answers at the address and names itself by it; fails with the code of the problem otherwise. */
    public Uni<Void> check(final String issuer) {
        final Uni<String> problem = this.problem(issuer);
        return problem.flatMap(found -> {
            if (found != null) {
                return Uni.createFrom().failure(ApiErrors.badRequest(found));
            }
            return Workers.blocking(() -> this.named(issuer));
        }).flatMap(named -> {
            if (!issuer.equals(named)) {
                return Uni.createFrom().failure(ApiErrors.badRequest(ISSUER_MISMATCH));
            }
            return Uni.createFrom().voidItem();
        });
    }

    /** The issuer the discovery document names, or the failure as the admin is told it. */
    String named(final String issuer) {
        return this.document(issuer).path(ISSUER).asString(null);
    }

    /**
     * Where to send people and where CaYu fetches from, as the provider set up in the admin names them — each checked like a webhook address (https,
     * not the own network), so the discovery document cannot point CaYu's calls into its own network; the issuer named must be the address stored.
     * Blocking (DNS, HTTP). Fails with the code of the problem.
     */
    Endpoints endpoints(final String issuer, final boolean allowPrivate) {
        final JsonNode document = this.document(issuer);
        if (!issuer.equals(document.path(ISSUER).asString(null))) {
            throw ApiErrors.badRequest(ISSUER_MISMATCH);
        }
        final Endpoints endpoints = new Endpoints(document.path("authorization_endpoint").asString(null), document.path("token_endpoint").asString(null),
                document.path("jwks_uri").asString(null));
        for (final String endpoint : endpoints.all()) {
            if (endpoint == null) {
                throw ApiErrors.badRequest(NOT_OIDC);
            }
            final AddressProblem problem = WebhookTarget.problem(endpoint, allowPrivate);
            if (problem != null) {
                Log.warnf("oidc provider %s names an endpoint CaYu must not use: %s (%s)", WebhookSender.serverOf(issuer), WebhookSender.serverOf(endpoint),
                        problem);
                throw ApiErrors.badRequest(addressProblem(problem));
            }
        }
        return endpoints;
    }

    /** The endpoints of a provider CaYu uses: the browser is sent to the first, CaYu itself fetches from the others. */
    record Endpoints(String authorization, String token, String jwks) {

        List<String> all() {
            return Arrays.asList(this.authorization, this.token, this.jwks);
        }
    }

    /** The discovery document with an issuer, or the failure as the admin is told it. */
    private JsonNode document(final String issuer) {
        final URI address = URI.create(TextRules.stripTrailing(issuer, '/') + DISCOVERY);
        final HttpRequest request = HttpRequest.newBuilder(address).timeout(TIMEOUT).header("Accept", "application/json").GET().build();
        try {
            final HttpResponse<InputStream> response = this.client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                    throw ApiErrors.badRequest(NOT_OIDC);
                }
                final byte[] read = body.readNBytes(MAX_ANSWER_BYTES);
                final JsonNode document = this.objectMapper.readTree(read);
                if (document.path(ISSUER).asString(null) == null) {
                    throw ApiErrors.badRequest(NOT_OIDC);
                }
                return document;
            }
        } catch (final JacksonException exception) {
            Log.debugf("oidc check %s: no JSON (%s)", WebhookSender.serverOf(issuer), exception.getOriginalMessage());
            throw ApiErrors.badRequest(NOT_OIDC);
        } catch (final IOException exception) {
            Log.debugf("oidc check %s: %s", WebhookSender.serverOf(issuer), exception.toString());
            throw ApiErrors.badRequest(UNREACHABLE);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw ApiErrors.badRequest(UNREACHABLE);
        }
    }

    /** The code of a problem as the admin is told it of a login — its address is checked like a webhook's. */
    static String addressProblem(final AddressProblem problem) {
        return switch (problem) {
            case PRIVATE_NETWORK -> "oidc.private";
            case UNKNOWN_HOST -> "oidc.unknownHost";
            // the message says that it must begin with https://
            case INVALID, HTTPS_NEEDED -> "oidc.invalidAddress";
        };
    }
}
