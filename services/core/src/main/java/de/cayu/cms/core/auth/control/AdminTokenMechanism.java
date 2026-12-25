package de.cayu.cms.core.auth.control;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.Set;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.entity.Role;

/**
 * Optional token for scripts and automation ({@code Authorization: Bearer <token>}), acting as ADMIN.
 * Off unless {@code cayu.admin-token} is set (at least 32 characters) — equivalent to server access, keep it secret.
 */
@ApplicationScoped
@Priority(2000)
public class AdminTokenMechanism implements HttpAuthenticationMechanism {

    /** How the admin token comes: "Authorization: Bearer <token>". */
    private static final String BEARER = "Bearer ";

    public static final String PRINCIPAL = "admin-token";
    /** Shorter tokens are ignored: 32 random characters are not guessed. */
    static final int MIN_LENGTH = 32;

    private final byte[] token;

    public AdminTokenMechanism(@ConfigProperty(name = "cayu.admin-token") final Optional<String> token) {
        this.token = usable(token);
    }

    /** The token as bytes to compare with, or null: none set, or too short to be safe (then it is ignored, with a warning). */
    static byte[] usable(final Optional<String> token) {
        final String value = token.map(String::strip).orElse("");
        if (!value.isEmpty() && value.length() < MIN_LENGTH) {
            Log.warnf("cayu.admin-token ignored: shorter than %d characters", MIN_LENGTH);
        }
        if (value.length() < MIN_LENGTH) {
            return null;
        }
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Uni<SecurityIdentity> authenticate(final RoutingContext context, final IdentityProviderManager identityProviderManager) {
        final String header = context.request().getHeader("Authorization");
        if (this.token == null || header == null || !header.startsWith(BEARER)) {
            return Uni.createFrom().nullItem();
        }
        final byte[] given = header.substring(BEARER.length()).strip().getBytes(StandardCharsets.UTF_8);
        // constant time: the comparison must not reveal how many characters were right
        if (!MessageDigest.isEqual(this.token, given)) {
            return Uni.createFrom().failure(new AuthenticationFailedException("invalid admin token"));
        }
        return Uni.createFrom().item(QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(PRINCIPAL))
                .addRole(Role.ADMIN_NAME)
                .addAttribute(RoleAugmentor.NAME_ATTRIBUTE, "Admin-Token")
                .build());
    }

    @Override
    public Uni<ChallengeData> getChallenge(final RoutingContext context) {
        return Uni.createFrom().item(new ChallengeData(HttpURLConnection.HTTP_UNAUTHORIZED, null, null));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of();
    }
}
