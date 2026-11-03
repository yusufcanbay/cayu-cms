package de.cayu.cms.core.status;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Minimal status endpoint — proves the skeleton runs, replaced by real health checks later.
 */
@Path("/api/status")
@PermitAll
public class StatusResource {

    public record Status(String name, String state) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Status status() {
        return new Status("CaYu CMS", "UP");
    }
}
