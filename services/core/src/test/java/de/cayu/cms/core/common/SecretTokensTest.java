package de.cayu.cms.core.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Only what could be a token made here is looked up: exactly the shortest and the longest length, not one character beyond. */
class SecretTokensTest {

    private static final char ANY = 'x';

    @Test
    void lengthIsCheckedExactlyAtBothEnds() {
        assertThat(SecretTokens.plausible(this.token(SecretTokens.MIN_LENGTH - 1))).as("one too short").isFalse();
        assertThat(SecretTokens.plausible(this.token(SecretTokens.MIN_LENGTH))).as("the shortest").isTrue();
        assertThat(SecretTokens.plausible(this.token(SecretTokens.MAX_LENGTH))).as("the longest").isTrue();
        assertThat(SecretTokens.plausible(this.token(SecretTokens.MAX_LENGTH + 1))).as("one too long").isFalse();
        assertThat(SecretTokens.plausible(null)).isFalse();
    }

    @Test
    void aNewTokenIsPlausible() {
        assertThat(SecretTokens.plausible(SecretTokens.newToken())).isTrue();
    }

    private String token(final int length) {
        return String.valueOf(ANY).repeat(length);
    }
}
