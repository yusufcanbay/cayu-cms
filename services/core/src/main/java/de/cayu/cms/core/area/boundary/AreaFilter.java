package de.cayu.cms.core.area.boundary;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.common.TextRules;

/**
 * Refuses {@link InArea} actions on a page outside the person's area — on the server, for every request, whatever the admin shows. Runs
 * after the role check. An id that is no UUID passes: the resource answers that (404).
 */
public class AreaFilter {

    /** The path parameter with the page. */
    private static final String PAGE = "id";

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    @InArea
    @ServerRequestFilter
    public Uni<Response> requirePageInArea(final ContainerRequestContext request) {
        final UUID page = TextRules.uuidOrNull(request.getUriInfo().getPathParameters().getFirst(PAGE));
        if (page == null) {
            return Uni.createFrom().nullItem();
        }
        final Uni<Void> checked = this.areaService.requirePage(this.identity, page);
        // null: go on to the resource
        return checked.map(_ -> (Response) null)
                // the refusal (403 with its code) as the answer
                .onFailure(WebApplicationException.class).recoverWithItem(failure -> ((WebApplicationException) failure).getResponse());
    }
}
