package de.cayu.cms.core.update.boundary;

import java.util.Optional;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.update.control.UpdateLock;

/**
 * While an update runs, the admin may look at everything but change nothing (UpdateLock) — "update.running", try again in a few minutes. Two ways in
 * that answer with a page instead ask the lock themselves: registrations for dates (PublicRegistrationResource) and connecting with the login of
 * the school or company (OidcResource). The answers of forms are only mailed, so forms go on.
 */
public class UpdateLockFilter {

    private static final String ADMIN_API = "/api/admin/";
    /** Outside the admin API, but they make a person, a passkey or a password — the way back of a failed update would remove it again. Signing in stays possible. */
    private static final Set<String> MAKING_ACCESS = Set.of("/api/auth/setup", "/api/auth/register", "/api/auth/register-password");
    /** Only looking: these change nothing. */
    private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS");

    @Inject
    UpdateLock updateLock;

    @ServerRequestFilter
    public Optional<Response> refuseChangesWhileUpdating(final ContainerRequestContext request) {
        final String path = request.getUriInfo().getPath();
        final boolean changing = path.startsWith(ADMIN_API) || MAKING_ACCESS.contains(path);
        if (!changing || READING.contains(request.getMethod()) || !this.updateLock.active()) {
            return Optional.empty();
        }
        Log.infof("%s %s refused: an update runs", request.getMethod(), path);
        final ErrorDto error = new ErrorDto("update.running");
        return Optional.of(Response.status(Response.Status.SERVICE_UNAVAILABLE).type(MediaType.APPLICATION_JSON).entity(error).build());
    }
}
