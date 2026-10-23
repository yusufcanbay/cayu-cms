package de.cayu.cms.core.common;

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
}
