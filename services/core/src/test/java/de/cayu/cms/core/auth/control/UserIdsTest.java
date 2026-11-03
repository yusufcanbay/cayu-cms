package de.cayu.cms.core.auth.control;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.util.UUID;

/**
 * Principal names: user id plus session generation.
 */
class UserIdsTest {

    private static final UUID ID = UUID.fromString("0190f5c4-1234-7000-8000-000000000001");

    @Test
    void principalCarriesIdAndGeneration() {
        final String principal = UserIds.principal(ID, 3);
        assertThat(principal).isEqualTo(ID + ".3");
        assertThat(UserIds.parse(principal)).isEqualTo(ID);
        assertThat(UserIds.generation(principal)).isEqualTo(3);
    }

    @Test
    void plainIdIsAPersonButNoSession() {
        assertThat(UserIds.parse(ID.toString())).isEqualTo(ID);
        assertThat(UserIds.generation(ID.toString())).isEqualTo(-1);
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
