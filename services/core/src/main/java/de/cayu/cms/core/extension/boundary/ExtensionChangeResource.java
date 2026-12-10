package de.cayu.cms.core.extension.boundary;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.extension.control.ExtensionChanges;
import de.cayu.cms.core.extension.control.ExtensionClient;

/**
 * A program next to CaYu says it published a change ({@code POST /api/extensions/shop/stale} with its secret): CaYu builds the website again.
 * Only inside the Docker network — Caddy answers 404 from outside (nothing under /api is public unless named); without the right secret 404 too.
 */
@Path("/api/extensions")
public class ExtensionChangeResource {

    @Inject
    ExtensionChanges extensionChanges;

    @POST
    @Path("/{name}/stale")
    @PermitAll
    public Uni<Response> stale(@PathParam("name") final String name, @HeaderParam(ExtensionClient.SECRET_HEADER) final String secret) {
        final Uni<Boolean> taken = this.extensionChanges.changed(name, secret);
        return taken.map(yes -> {
            if (yes) {
                return Response.noContent().build();
            }
            return Response.status(Response.Status.NOT_FOUND).build();
        });
    }
}
