package de.cayu.cms.core.auth.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.SignInWays;
import de.cayu.cms.core.auth.entity.Role;

/**
 * The allowed ways to sign in (admins only): password + code and the login, each on or off; a passkey always works. Changing them needs a fresh
 * confirmation, like the other changes to signing in; switching a way off is refused (409) while someone would have no way in left — the answer names
 * them.
 */
@Path("/api/admin/sign-in/ways")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class SignInWaysAdminResource {

    @Inject
    SignInWays signInWays;

    /** The two switches. */
    public record SignInWaysDto(Boolean password, Boolean oidc) {

        /** Left out: on — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
        public SignInWaysDto {
            password = !Boolean.FALSE.equals(password);
            oidc = !Boolean.FALSE.equals(oidc);
        }

        static SignInWaysDto of(final SignInWays.Ways ways) {
            return new SignInWaysDto(ways.password(), ways.oidc());
        }
    }

    @GET
    public Uni<SignInWaysDto> get() {
        return this.signInWays.current().map(SignInWaysDto::of);
    }

    @PUT
    @Confirmed
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<SignInWaysDto> save(@NotNull final SignInWaysDto dto) {
        final SignInWays.Ways ways = new SignInWays.Ways(dto.password(), dto.oidc());
        return this.signInWays.save(ways).map(SignInWaysDto::of);
    }
}
