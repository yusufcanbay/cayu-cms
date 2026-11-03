package de.cayu.cms.core.common;

import java.io.InputStream;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Serves admin/index.html for all client-side routes under /admin/* (e.g. a reload on /admin/pages).
 * Real files (app.js, css …) are found first as static resources. The REST API lives under /api/admin/*.
 * Public on purpose: the admin page itself holds no data and shows the login to people who are not signed in.
 */
@Path("/admin")
@PermitAll
public class AdminSpaFallbackResource {

    private static final String INDEX = "/META-INF/resources/admin/index.html";

    /**
     * /admin without trailing slash — the address people type. A relative Location on purpose: an absolute one is
     * built behind Caddy without the port (http://localhost/admin/ instead of :8480).
     */
    @GET
    public Response root() {
        return Response.status(Response.Status.SEE_OTHER).header("Location", "/admin/").build();
    }

    @GET
    @Path("/{path:.+}")
    @Produces(MediaType.TEXT_HTML)
    public Response fallback(@PathParam("path") final String path) {
        final InputStream index = this.getClass().getResourceAsStream(INDEX);
        if (index == null) {
            // admin-gui not built (npm run build in services/admin-gui)
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        return Response.ok(index).build();
    }
}
