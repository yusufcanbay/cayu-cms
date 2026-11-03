package de.cayu.cms.core.auth.boundary;

import java.util.Optional;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;

import de.cayu.cms.core.auth.control.PasskeyConfirmation;

/**
 * Refuses {@link Confirmed} actions without a fresh passkey confirmation. Runs after the role check, so only people who
 * may do the action at all are asked.
 */
public class ConfirmationFilter {

    @Inject
    PasskeyConfirmation confirmation;

    @Inject
    SecurityIdentity identity;

    @Confirmed
    @ServerRequestFilter
    public Optional<Response> requireConfirmation(final ContainerRequestContext request) {
        final Cookie cookie = request.getCookies().get(PasskeyConfirmation.COOKIE);
        final String token = cookie == null ? null : cookie.getValue();
        if (this.confirmation.isConfirmed(this.identity, token)) {
            return Optional.empty();
        }
        Log.debugf("%s %s refused: passkey confirmation needed", request.getMethod(), request.getUriInfo().getPath());
        return Optional.of(PasskeyConfirmation.required().getResponse());
    }
}
