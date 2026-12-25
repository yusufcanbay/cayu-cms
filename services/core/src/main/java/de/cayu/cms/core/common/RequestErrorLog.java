package de.cayu.cms.core.common;

import java.net.HttpURLConnection;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;

import org.jboss.resteasy.reactive.server.ServerResponseFilter;
import io.quarkus.logging.Log;

/**
 * Every refused or failed request in the log, with its reason — so "saving does not work" can be traced:
 * {@code PUT /api/admin/pages/… → 400 page.slugTaken {field=slug}}. Client errors at DEBUG (they are normal: wrong
 * input, not signed in), server errors at WARN (the exception itself is logged by Quarkus). Only method, path, status
 * and the error code — no request contents.
 */
public class RequestErrorLog {

    @ServerResponseFilter
    public void log(final ContainerRequestContext request, final ContainerResponseContext response) {
        final int status = response.getStatus();
        if (status < HttpURLConnection.HTTP_BAD_REQUEST) {
            return;
        }
        final String fullPath = request.getUriInfo().getPath();
        final String path = fullPath.startsWith("/") ? fullPath.substring(1) : fullPath;
        final String call = request.getMethod() + " /" + path;
        final String reason = response.getEntity() instanceof ErrorDto error ? reason(error) : "";
        if (status >= HttpURLConnection.HTTP_INTERNAL_ERROR) {
            Log.warnf("%s → %d %s", call, status, reason);
        } else {
            Log.debugf("%s → %d %s", call, status, reason);
        }
    }

    private static String reason(final ErrorDto error) {
        if (error.details() == null || error.details().isEmpty()) {
            return error.code();
        }
        return error.code() + " " + error.details();
    }
}
