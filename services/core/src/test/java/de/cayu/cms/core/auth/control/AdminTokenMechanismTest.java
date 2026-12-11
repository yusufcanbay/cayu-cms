package de.cayu.cms.core.auth.control;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The admin token for scripts counts only from its shortest safe length on — one character less and it is ignored; spaces around do not count. */
class AdminTokenMechanismTest {

    private static final char ANY = 'x';

    @Test
    void tokenCountsFromItsShortestLengthOn() {
        assertThat(AdminTokenMechanism.usable(Optional.of(this.token(AdminTokenMechanism.MIN_LENGTH - 1)))).as("one too short").isNull();
        assertThat(AdminTokenMechanism.usable(Optional.of(this.token(AdminTokenMechanism.MIN_LENGTH)))).as("the shortest").hasSize(AdminTokenMechanism.MIN_LENGTH);
        // a space at the end of the file is no character of the token
        assertThat(AdminTokenMechanism.usable(Optional.of(this.token(AdminTokenMechanism.MIN_LENGTH - 1) + " "))).as("short with a space").isNull();
        assertThat(AdminTokenMechanism.usable(Optional.empty())).as("none set").isNull();
    }

    private String token(final int length) {
        return String.valueOf(ANY).repeat(length);
    }
}
