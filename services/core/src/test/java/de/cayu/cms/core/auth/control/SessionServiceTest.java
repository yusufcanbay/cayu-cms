package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A session counts until its longest life is over or it is signed out — however often its cookie is used. */
class SessionServiceTest {

    private static final UUID ID = UUID.fromString("0190f5c4-1234-7000-8000-000000000001");
    private static final Instant SIGNED_IN = Instant.parse("2026-11-26T08:00:00Z");
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);

    private final SessionService sessions = new SessionService();

    @Test
    void endsAfterItsLongestLife() {
        final String principal = UserIds.principal(ID, 0, SIGNED_IN);
        this.at(SIGNED_IN.plus(SessionService.MAX_AGE).minus(ONE_SECOND));
        assertThat(this.sessions.valid(principal)).isTrue();
        this.at(SIGNED_IN.plus(SessionService.MAX_AGE));
        assertThat(this.sessions.valid(principal)).isFalse();
    }

    @Test
    void signedOutItNoLongerCountsOthersDo() {
        this.at(SIGNED_IN);
        final String principal = UserIds.principal(ID, 0, SIGNED_IN);
        final String otherDevice = UserIds.principal(ID, 0, SIGNED_IN.plus(ONE_SECOND));
        this.sessions.signOut(principal);
        assertThat(this.sessions.valid(principal)).isFalse();
        assertThat(this.sessions.valid(otherDevice)).isTrue();
        // no person's session: nothing to remember
        this.sessions.signOut("admin-token");
    }

    @Test
    void sessionsWithoutTimeOfSigningInDoNotCount() {
        this.at(SIGNED_IN);
        assertThat(this.sessions.valid(ID + ".0")).isFalse();
        assertThat(this.sessions.valid(ID.toString())).isFalse();
    }

    @Test
    void manySignOutsKeepTheNewestAndForgetExpiredOnes() {
        this.at(SIGNED_IN);
        for (int session = 0; session <= SessionService.MAX_SIGNED_OUT; session++) {
            this.sessions.signOut(UserIds.principal(ID, 0, SIGNED_IN.plusSeconds(session)));
        }
        // the oldest was pushed out, the newest is remembered
        assertThat(this.sessions.valid(UserIds.principal(ID, 0, SIGNED_IN))).isTrue();
        assertThat(this.sessions.valid(UserIds.principal(ID, 0, SIGNED_IN.plusSeconds(SessionService.MAX_SIGNED_OUT)))).isFalse();
        // once over their life, signed-out sessions are forgotten when the next one signs out
        this.at(SIGNED_IN.plus(SessionService.MAX_AGE).plus(SessionService.MAX_AGE));
        final Instant later = SIGNED_IN.plus(SessionService.MAX_AGE).plus(SessionService.MAX_AGE);
        this.sessions.signOut(UserIds.principal(ID, 0, later));
        assertThat(this.sessions.valid(UserIds.principal(ID, 0, later))).isFalse();
    }

    private void at(final Instant instant) {
        this.sessions.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }
}
