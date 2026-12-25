package de.cayu.cms.core.common;

import java.util.Map;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Factory for client errors that carry an {@link ErrorDto} body.
 */
public final class ApiErrors {

    private ApiErrors() {
    }

    public static BadRequestException badRequest(final String code) {
        return badRequest(code, null);
    }

    public static BadRequestException badRequest(final String code, final Map<String, String> details) {
        return new BadRequestException(response(Response.Status.BAD_REQUEST, new ErrorDto(code, details)));
    }

    public static ClientErrorException conflict(final String code) {
        return conflict(code, null);
    }

    public static ClientErrorException conflict(final String code, final Map<String, String> details) {
        return new ClientErrorException(response(Response.Status.CONFLICT, new ErrorDto(code, details)));
    }

    /** Signed in, but this is not theirs to change (e.g. a page outside one's area). */
    public static ForbiddenException forbidden(final String code) {
        return new ForbiddenException(response(Response.Status.FORBIDDEN, new ErrorDto(code)));
    }

    /** Too many attempts in a short time (e.g. signing in) — the answer says to wait a little. */
    public static ClientErrorException tooManyRequests(final String code) {
        return new ClientErrorException(response(Response.Status.TOO_MANY_REQUESTS, new ErrorDto(code)));
    }

    /** Something this needs does not work right now (OpenStreetMap does not answer, the disk is full) — worth trying again later. */
    public static ServiceUnavailableException unavailable(final String code) {
        return new ServiceUnavailableException(response(Response.Status.SERVICE_UNAVAILABLE, new ErrorDto(code)));
    }

    private static Response response(final Response.Status status, final ErrorDto error) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(error).build();
    }
}
