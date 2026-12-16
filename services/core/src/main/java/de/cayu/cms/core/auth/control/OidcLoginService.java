package de.cayu.cms.core.auth.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;

/** Who a person signed in at the provider is in CaYu (#33): only someone connected by an invitation — never matched by the mail address. */
@ApplicationScoped
public class OidcLoginService {

    @Inject
    OidcLoginRepository oidcLoginRepository;

    /** The person connected with this id at this provider, or null. Logs only the provider — never the id or a mail address. */
    @WithSession
    public Uni<AppUser> person(final String issuer, final String subject) {
        final Uni<OidcLogin> login = this.oidcLoginRepository.findWithUser(issuer, subject);
        return login.map(found -> {
            if (found == null) {
                Log.infof("oidc sign-in refused: nobody connected (provider %s)", issuer);
                return null;
            }
            Log.infof("user %s signed in over oidc", found.getUserId());
            return found.getUser();
        });
    }
}
