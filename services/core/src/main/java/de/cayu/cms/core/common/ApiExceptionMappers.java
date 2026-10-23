package de.cayu.cms.core.common;

import de.cayu.cms.core.publish.control.SiteGenerationException;
import io.quarkus.logging.Log;
import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.core.Response;
import org.hibernate.StaleStateException;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Maps persistence exceptions to client errors with an {@link ErrorDto} body.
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
}
