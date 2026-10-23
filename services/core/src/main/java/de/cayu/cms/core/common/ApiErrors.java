package de.cayu.cms.core.common;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Factory for client errors that carry an {@link ErrorDto} body.
 */
public final class ApiErrors {

    private ApiErrors() {
    }

    public static BadRequestException badRequest(final String code) {
        return new BadRequestException(response(Response.Status.BAD_REQUEST, code));
    }

    public static ClientErrorException conflict(final String code) {
        return new ClientErrorException(response(Response.Status.CONFLICT, code));
    }

    private static Response response(final Response.Status status, final String code) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(new ErrorDto(code)).build();
    }
}
