package de.cayu.cms.core.auth.control;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Principal names: user id plus session generation.
 */
class UserIdsTest {

    private static final UUID ID = UUID.fromString("0190f5c4-1234-7000-8000-000000000001");
    /** Any session generation: "sign out everywhere" counted up three times. */
    private static final int GENERATION = 3;
    private static final Instant SIGNED_IN = Instant.parse("2026-11-26T08:00:00Z");

    @Test
    void principalCarriesIdGenerationAndTimeOfSigningIn() {
        final String principal = UserIds.principal(ID, GENERATION, SIGNED_IN);
        assertThat(principal).isEqualTo(ID + "." + GENERATION + "." + SIGNED_IN.toEpochMilli());
        assertThat(UserIds.parse(principal)).isEqualTo(ID);
        assertThat(UserIds.generation(principal)).isEqualTo(GENERATION);
        assertThat(UserIds.signedIn(principal)).isEqualTo(SIGNED_IN);
    }

    @Test
    void sessionsFromBeforeHaveNoTimeOfSigningIn() {
        // the earlier form <id>.<n>: a generation, but no time — such a session no longer counts (SessionService.valid)
        assertThat(UserIds.generation(ID + "." + GENERATION)).isEqualTo(GENERATION);
        assertThat(UserIds.signedIn(ID + "." + GENERATION)).isNull();
        assertThat(UserIds.signedIn(ID + "." + GENERATION + ".spaet")).isNull();
        assertThat(UserIds.generation(ID + ".1.2.3")).isEqualTo(-1);
    }

    @Test
    void plainIdIsAPersonButNoSession() {
        assertThat(UserIds.parse(ID.toString())).isEqualTo(ID);
        assertThat(UserIds.generation(ID.toString())).isEqualTo(-1);
        assertThat(UserIds.signedIn(ID.toString())).isNull();
    }

    @Test
    void anythingElseIsNobody() {
        assertThat(UserIds.parse(null)).isNull();
        assertThat(UserIds.parse("admin-token")).isNull();
        assertThat(UserIds.parse(ID + "x3")).isNull();
        assertThat(UserIds.parse("kein-uuid-kein-uuid-kein-uuid-kein-uu")).isNull();
        assertThat(UserIds.generation(ID + ".")).isEqualTo(-1);
        assertThat(UserIds.generation(ID + ".drei")).isEqualTo(-1);
        assertThat(UserIds.generation("admin-token")).isEqualTo(-1);
    }
}
