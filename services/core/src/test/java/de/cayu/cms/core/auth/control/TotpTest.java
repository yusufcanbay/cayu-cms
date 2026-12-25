package de.cayu.cms.core.auth.control;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** App codes as every authenticator app makes them (test values of RFC 6238), each counted once. */
class TotpTest {

    /** The secret of RFC 6238, appendix B ("12345678901234567890"). */
    private static final String SECRET = Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void codesOfTheRfc() {
        assertThat(SECRET).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        final byte[] key = Totp.decode(SECRET);
        // RFC: 94287082 (8 digits) at 59 s, 07081804 at 1111111109 s — the apps show the last 6
        assertThat(Totp.code(key, Totp.step(Instant.ofEpochSecond(59)))).isEqualTo(287082);
        assertThat(Totp.code(key, Totp.step(Instant.ofEpochSecond(1111111109)))).isEqualTo(81804);
    }

    @Test
    void codeBeforeNowAndAfterCountButOnlyOnce() {
        final Instant now = Instant.ofEpochSecond(1111111109);
        final long step = Totp.step(now);
        final byte[] key = Totp.decode(SECRET);
        assertThat(Totp.matchingStep(SECRET, "081804", now, 0)).isEqualTo(step);
        // used once: the same code again is refused
        assertThat(Totp.matchingStep(SECRET, "081804", now, step)).isEqualTo(-1);
        // as many apps show and copy it
        assertThat(Totp.matchingStep(SECRET, "081 804", now, 0)).isEqualTo(step);
        assertThat(Totp.matchingStep(SECRET, " 081804 ", now, 0)).isEqualTo(step);
        final String before = String.format("%06d", Totp.code(key, step - 1));
        final String after = String.format("%06d", Totp.code(key, step + 1));
        final String tooLate = String.format("%06d", Totp.code(key, step + 2));
        assertThat(Totp.matchingStep(SECRET, before, now, 0)).isEqualTo(step - 1);
        assertThat(Totp.matchingStep(SECRET, after, now, 0)).isEqualTo(step + 1);
        assertThat(Totp.matchingStep(SECRET, tooLate, now, 0)).isEqualTo(-1);
    }

    @Test
    void notACode() {
        final Instant now = Instant.ofEpochSecond(59);
        assertThat(Totp.matchingStep(SECRET, null, now, 0)).isEqualTo(-1);
        assertThat(Totp.matchingStep(SECRET, "12345", now, 0)).isEqualTo(-1);
        assertThat(Totp.matchingStep(SECRET, "12a456", now, 0)).isEqualTo(-1);
        assertThatThrownBy(() -> Totp.decode("abc!")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void newSecretAndLink() {
        final String secret = Totp.newSecret();
        assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
        assertThat(Totp.newSecret()).isNotEqualTo(secret);
        assertThat(Totp.uri("CaYu CMS", "Kenan", secret))
                .isEqualTo("otpauth://totp/CaYu%20CMS%3AKenan?secret=" + secret + "&issuer=CaYu%20CMS&digits=6&period=30");
    }

    @Test
    void base32OfTheRfcEachLengthOfTheRest() {
        // RFC 4648, section 10, without the "=" padding authenticator apps leave out: 1 to 5 bytes leave each a different rest of bits
        final Map<String, String> vectors = new LinkedHashMap<>();
        vectors.put("", "");
        vectors.put("f", "MY");
        vectors.put("fo", "MZXQ");
        vectors.put("foo", "MZXW6");
        vectors.put("foob", "MZXW6YQ");
        vectors.put("fooba", "MZXW6YTB");
        vectors.put("foobar", "MZXW6YTBOI");
        vectors.forEach((plain, encoded) -> {
            final byte[] bytes = plain.getBytes(StandardCharsets.US_ASCII);
            assertThat(Totp.base32(bytes)).as(plain).isEqualTo(encoded);
            assertThat(Totp.decode(encoded)).as(encoded).isEqualTo(bytes);
        });
        // "A" is the first letter of the alphabet, the value 0 — a valid one
        assertThat(Totp.decode("AA")).containsExactly(0);
    }
}
