package de.cayu.cms.core.extension.boundary;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.RoleAugmentor;
import de.cayu.cms.core.extension.control.Extensions;

/**
 * Who is signed in, for another program next to CaYu (Caddy's {@code forward_auth} asks here with the session cookie of the request): 200 with
 * {@code X-Cayu-User} (id), {@code X-Cayu-Name} (UTF-8, percent-encoded: a header only takes ASCII safely) and {@code X-Cayu-Roles}
 * (e.g. {@code ADMIN,OWNER}); 401 without a valid session. Only while the frame for other programs is on (404 otherwise). Caddy keeps it closed to
 * the outside (docker/Caddyfile) — only the server's own proxy asks.
 */
@Path("/api/auth/check")
@Authenticated
public class AuthCheckResource {

    static final String USER = "X-Cayu-User";
    static final String NAME = "X-Cayu-Name";
    static final String ROLES = "X-Cayu-Roles";

    @Inject
    SecurityIdentity identity;

    @Inject
    Extensions extensions;

    @GET
    public Uni<Response> check() {
        final Uni<Boolean> open = this.extensions.open();
        return open.map(on -> {
            if (!on) {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
            if (this.identity.getRoles().isEmpty()) {
                // signed in, but the person no longer exists
                return Response.status(Response.Status.UNAUTHORIZED).build();
            }
            final String name = this.identity.getAttribute(RoleAugmentor.NAME_ATTRIBUTE);
            final String roles = String.join(",", new TreeSet<>(this.identity.getRoles()));
            return Response.ok()
                    .header(USER, this.identity.getPrincipal().getName())
                    .header(NAME, URLEncoder.encode(name == null ? "" : name, StandardCharsets.UTF_8))
                    .header(ROLES, roles)
                    .build();
        });
    }
}
