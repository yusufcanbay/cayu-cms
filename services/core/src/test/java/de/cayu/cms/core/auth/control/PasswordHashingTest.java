package de.cayu.cms.core.auth.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Passwords only as salted PBKDF2; damaged entries never let anybody in. */
class PasswordHashingTest {

    @Test
    void rightAndWrongPassword() {
        final String stored = PasswordHashing.hash("ein langes Passwort".toCharArray());
        assertThat(stored).startsWith("pbkdf2-sha256$" + PasswordHashing.ROUNDS + "$").doesNotContain("Passwort");
        assertThat(PasswordHashing.matches("ein langes Passwort".toCharArray(), stored)).isTrue();
        assertThat(PasswordHashing.matches("ein langes passwort".toCharArray(), stored)).isFalse();
        // a new salt each time
        assertThat(PasswordHashing.hash("ein langes Passwort".toCharArray())).isNotEqualTo(stored);
    }

    @Test
    void fewerRoundsOfEarlierVersionsStillWork() {
        final String stored = PasswordHashing.hash("altes Passwort", 1000);
        assertThat(PasswordHashing.matches("altes Passwort".toCharArray(), stored)).isTrue();
    }

    @Test
    void damagedEntriesNeverMatch() {
        assertThat(PasswordHashing.matches("x".toCharArray(), "plain")).isFalse();
        assertThat(PasswordHashing.matches("x".toCharArray(), "bcrypt$1$a$b")).isFalse();
        assertThat(PasswordHashing.matches("x".toCharArray(), "pbkdf2-sha256$viele$a$b")).isFalse();
        assertThat(PasswordHashing.matches("x".toCharArray(), "pbkdf2-sha256$1000$!!$b")).isFalse();
        PasswordHashing.spendTime("x".toCharArray());
    }
}
