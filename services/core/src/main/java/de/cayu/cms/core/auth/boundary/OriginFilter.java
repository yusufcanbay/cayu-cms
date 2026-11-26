package de.cayu.cms.core.auth.boundary;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ErrorDto;

/**
 * Changes in the admin and at signing in only from the admin itself: a browser says where a request comes from (Sec-Fetch-Site, Origin), and a
 * page elsewhere — even on a neighbouring subdomain, which SameSite cookies let through — is refused. Requests without these headers (scripts
 * with the admin token, tests) are no browser and carry no cookie of a person by accident, so they pass.
 */
public class OriginFilter {

    private static final String ADMIN_API = "/api/admin/";
    private static final String AUTH_API = "/api/auth/";
    /** Only looking: these change nothing. */
    private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS");
    /** Sec-Fetch-Site values of the admin itself: the same origin, or typed / bookmarked by the person (Fetch Metadata, W3C). */
    private static final Set<String> OWN_FETCH = Set.of("same-origin", "none");
    private static final String FETCH_SITE = "Sec-Fetch-Site";
    private static final String ORIGIN = "Origin";

    @Inject
    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    @ServerRequestFilter
    public Optional<Response> refuseForeignOrigins(final ContainerRequestContext request) {
        final String path = request.getUriInfo().getPath();
        final boolean guarded = path.startsWith(ADMIN_API) || path.startsWith(AUTH_API);
        if (!guarded || READING.contains(request.getMethod()) || this.fromAdmin(request)) {
            return Optional.empty();
        }
        Log.warnf("%s %s refused: request from another origin", request.getMethod(), path);
        final ErrorDto error = new ErrorDto("auth.foreignOrigin");
        return Optional.of(Response.status(Response.Status.FORBIDDEN).type(MediaType.APPLICATION_JSON).entity(error).build());
    }

    private boolean fromAdmin(final ContainerRequestContext request) {
        final String fetchSite = request.getHeaderString(FETCH_SITE);
        if (fetchSite != null && !OWN_FETCH.contains(fetchSite)) {
            return false;
        }
        final String origin = request.getHeaderString(ORIGIN);
        return origin == null || this.origins.contains(origin);
    }
}
