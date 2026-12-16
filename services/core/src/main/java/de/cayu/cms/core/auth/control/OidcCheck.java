package de.cayu.cms.core.auth.control;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.form.control.WebhookSender;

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
    private static final int OK = 200;
    private static final String UNREACHABLE = "oidc.unreachable";
    private static final String NOT_OIDC = "oidc.notOidc";

    @Inject
    WebhookSender webhookSender;

    @Inject
    ObjectMapper objectMapper;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();

    /** null if the address may be used, else the code of the problem (private network, unknown name). */
    public Uni<String> problem(final String issuer) {
        final Uni<String> found = this.webhookSender.problem(issuer);
        return found.map(OidcCheck::asOidcProblem);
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
                return Uni.createFrom().failure(ApiErrors.badRequest("oidc.issuerMismatch"));
            }
            return Uni.createFrom().voidItem();
        });
    }

    /** The issuer the discovery document names, or the failure as the admin is told it. */
    private String named(final String issuer) {
        final URI address = URI.create(TextRules.stripTrailing(issuer, '/') + DISCOVERY);
        final HttpRequest request = HttpRequest.newBuilder(address).timeout(TIMEOUT).header("Accept", "application/json").GET().build();
        try {
            final HttpResponse<InputStream> response = this.client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != OK) {
                    throw ApiErrors.badRequest(NOT_OIDC);
                }
                final byte[] read = body.readNBytes(MAX_ANSWER_BYTES);
                final JsonNode document = this.objectMapper.readTree(read);
                final String named = document.path("issuer").asString(null);
                if (named == null) {
                    throw ApiErrors.badRequest(NOT_OIDC);
                }
                return named;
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

    /** The problems of a webhook address, said for a login. */
    static String asOidcProblem(final String webhookProblem) {
        if (webhookProblem == null) {
            return null;
        }
        return switch (webhookProblem) {
            case "form.webhookPrivate" -> "oidc.private";
            case "form.webhookUnknownHost" -> "oidc.unknownHost";
            default -> "oidc.invalidAddress";
        };
    }
}
