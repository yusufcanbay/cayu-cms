package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;

import de.cayu.cms.core.auth.entity.Role;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How long a passkey confirmation holds, and for whom.
 */
class PasskeyConfirmationTest {

    private static final Instant NOW = Instant.parse("2026-11-03T10:00:00Z");

    private final PasskeyConfirmation confirmation = new PasskeyConfirmation();

    private static SecurityIdentity signedIn(final UUID userId) {
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(userId.toString()))
                .addRole(Role.ADMIN_NAME)
                .addAttribute(RoleAugmentor.PASSKEY_ATTRIBUTE, Boolean.TRUE)
                .build();
    }

    private void at(final Instant instant) {
        this.confirmation.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }

    @Test
    void holdsFifteenMinutesForThePersonOnly() {
        final UUID me = UUID.randomUUID();
        this.at(NOW);
        final String token = this.confirmation.remember(me);

        assertThat(this.confirmation.isConfirmed(signedIn(me), token)).isTrue();
        assertThat(this.confirmation.isConfirmed(signedIn(UUID.randomUUID()), token)).isFalse();
        assertThat(this.confirmation.isConfirmed(signedIn(me), "erfunden")).isFalse();
        assertThat(this.confirmation.isConfirmed(signedIn(me), null)).isFalse();

        final Instant almost = NOW.plus(PasskeyConfirmation.VALIDITY).minusSeconds(1);
        this.at(almost);
        assertThat(this.confirmation.isConfirmed(signedIn(me), token)).isTrue();
        final Instant over = NOW.plus(PasskeyConfirmation.VALIDITY);
        this.at(over);
        assertThat(this.confirmation.isConfirmed(signedIn(me), token)).isFalse();
    }

    @Test
    void expiredConfirmationsAreForgotten() {
        final UUID me = UUID.randomUUID();
        this.at(NOW);
        final String old = this.confirmation.remember(me);
        final Instant later = NOW.plus(Duration.ofHours(1));
        this.at(later);
        final String fresh = this.confirmation.remember(me);
        // even back in time the old token is gone
        this.at(NOW);
        assertThat(this.confirmation.isConfirmed(signedIn(me), old)).isFalse();
        assertThat(this.confirmation.isConfirmed(signedIn(me), fresh)).isTrue();
    }

    @Test
    void onlyPeopleWithPasskeysAreAsked() {
        final SecurityIdentity adminToken = QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(AdminTokenMechanism.PRINCIPAL))
                .addRole(Role.ADMIN_NAME)
                .build();
        assertThat(this.confirmation.isConfirmed(adminToken, null)).isTrue();
        final SecurityIdentity anonymous = QuarkusSecurityIdentity.builder().setAnonymous(true).build();
        assertThat(this.confirmation.isConfirmed(anonymous, null)).isFalse();
        assertThat(this.confirmation.isConfirmed(null, null)).isFalse();
    }
}
