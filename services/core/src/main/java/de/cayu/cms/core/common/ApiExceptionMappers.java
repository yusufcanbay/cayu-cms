package de.cayu.cms.core.common;

import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.core.Response;

import org.hibernate.StaleStateException;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import io.quarkus.logging.Log;
import io.quarkus.security.UnauthorizedException;

import de.cayu.cms.core.publish.control.SiteGenerationException;

/**
 * Maps exceptions to client errors (with an {@link ErrorDto} body where there is something to say).
 */
public class ApiExceptionMappers {

    /** Two saves at the same moment — the second one lost the race on the version column. */
    @ServerExceptionMapper({OptimisticLockException.class, StaleStateException.class})
    public Response mapVersionConflict(final RuntimeException exception) {
        return Response.status(Response.Status.CONFLICT).entity(new ErrorDto("versionConflict")).build();
    }

    /** The change is saved, only the website could not be rebuilt — the admin GUI offers "generate again". */
    @ServerExceptionMapper(SiteGenerationException.class)
    public Response mapSiteGeneration(final SiteGenerationException exception) {
        Log.error("website generation failed", exception);
        return Response.serverError().entity(new ErrorDto("site.generationFailed")).build();
    }

    /**
     * Not signed in (any more): a plain 401, the admin shows its login. Without this, a session that just ended
     * ("sign out everywhere", person removed) would get the WebAuthn extension's redirect to a login page CaYu has not.
     */
    @ServerExceptionMapper(UnauthorizedException.class)
    public Response mapUnauthorized(final UnauthorizedException exception) {
        return Response.status(Response.Status.UNAUTHORIZED).build();
    }
}
