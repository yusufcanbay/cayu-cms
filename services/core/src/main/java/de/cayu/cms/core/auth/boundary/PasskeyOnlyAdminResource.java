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

import de.cayu.cms.core.auth.control.PasskeyOnlySettings;
import de.cayu.cms.core.auth.entity.Role;

/**
 * The switch "sign in only with a passkey" (admins only). Changing it needs a fresh confirmation, like the other changes to signing in; switching on
 * is refused (409) while someone has no passkey — the answer names them.
 */
@Path("/api/admin/sign-in/passkey-only")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class PasskeyOnlyAdminResource {

    @Inject
    PasskeyOnlySettings passkeyOnly;

    /** The switch. */
    public record PasskeyOnlyDto(Boolean enabled) {

        /** Left out: off — Jackson 3 refuses a missing primitive, so this is a wrapper, never null after this. */
        public PasskeyOnlyDto {
            enabled = Boolean.TRUE.equals(enabled);
        }
    }

    @GET
    public Uni<PasskeyOnlyDto> get() {
        return this.passkeyOnly.enabled().map(PasskeyOnlyDto::new);
    }

    @PUT
    @Confirmed
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<PasskeyOnlyDto> save(@NotNull final PasskeyOnlyDto dto) {
        return this.passkeyOnly.save(dto.enabled()).map(PasskeyOnlyDto::new);
    }
}
