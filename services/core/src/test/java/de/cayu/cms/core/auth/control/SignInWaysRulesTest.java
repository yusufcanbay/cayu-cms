package de.cayu.cms.core.auth.control;

import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.WebApplicationException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.OidcLogin;
import de.cayu.cms.core.auth.entity.PasswordLogin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Who keeps a way in when a switch goes off (people without a passkey only — with one, nothing can lock them out): each case once with the last
 * way switched off (refused, naming the person) and once with one way more (allowed), so a swapped condition turns a test red.
 */
class SignInWaysRulesTest {

    private static final String ISSUER = "https://login.example.org";
    private static final SignInWays.Ways PASSWORD_OFF = new SignInWays.Ways(false, true);
    private static final SignInWays.Ways OIDC_OFF = new SignInWays.Ways(true, false);
    private static final SignInWays.Ways BOTH_OFF = new SignInWays.Ways(false, false);

    private static AppUser person(final String name) {
        final AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setName(name);
        return user;
    }

    private static PasswordLogin password(final AppUser user) {
        return PasswordLogin.of(user, user.getName(), "hash", "secret");
    }

    private static OidcLogin oidc(final AppUser user) {
        return OidcLogin.of(user, ISSUER, user.getName());
    }

    private static void refused(final SignInWays.Ways ways, final List<PasswordLogin> passwords, final List<OidcLogin> logins,
                                final String names) {
        assertThatThrownBy(() -> SignInWays.requireWayLeft(ways, passwords, logins))
                .isInstanceOf(WebApplicationException.class)
                .satisfies(error -> assertThat(((WebApplicationException) error).getResponse().getEntity().toString())
                        .contains(SignInWays.BLOCKED).contains(names));
    }

    private static void allowed(final SignInWays.Ways ways, final List<PasswordLogin> passwords, final List<OidcLogin> logins) {
        assertThatCode(() -> SignInWays.requireWayLeft(ways, passwords, logins)).doesNotThrowAnyException();
    }

    @Test
    void passwordOffLocksOutWhoHasOnlyAPassword() {
        final AppUser ed = person("Ed");
        refused(PASSWORD_OFF, List.of(password(ed)), List.of(), "Ed");
        // the same person also connected with the login: the login is left
        allowed(PASSWORD_OFF, List.of(password(ed)), List.of(oidc(ed)));
    }

    @Test
    void loginOffLocksOutWhoHasOnlyTheLogin() {
        final AppUser lena = person("Lena");
        refused(OIDC_OFF, List.of(), List.of(oidc(lena)), "Lena");
        // with password + code too: that way is left
        allowed(OIDC_OFF, List.of(password(lena)), List.of(oidc(lena)));
        // nothing off: the login works
        allowed(SignInWays.Ways.ALL, List.of(), List.of(oidc(lena)));
    }

    @Test
    void bothOffNamesEveryoneOnceAndPasskeysAlone() {
        final AppUser ed = person("Ed");
        final AppUser lena = person("Lena");
        refused(BOTH_OFF, List.of(password(ed), password(lena)), List.of(oidc(lena)), "Ed, Lena");
        // nobody without a passkey: only passkeys is fine
        allowed(BOTH_OFF, List.of(), List.of());
    }
}
