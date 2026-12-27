package de.cayu.cms.core.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The IBANs are the usual examples of the countries, no real accounts. */
class IbanTest {

    @ParameterizedTest
    // Germany as typed; Norway, the shortest (15); Malta, 31 with letters
    @ValueSource(strings = {"DE02120300000000202051", "de02 1203 0000 0000 2020 51", "DE02\u00a01203\u00a00000\u00a00000\u00a02020\u00a051", "NO9386011117947",
            "MT84MALT011000012345MTLCAST001S"})
    void aRightIbanIsValidHoweverItIsTyped(final String iban) {
        assertThat(Iban.isValid(iban)).isTrue();
    }

    @ParameterizedTest
    // one digit wrong, two swapped, one missing, no country, a sign that is none of an IBAN, nothing
    @ValueSource(strings = {"DE02120300000000202052", "DE02120300000000200251", "DE0212030000000020205", "02120300000000202051", "DE02-1203-0000-0000-2020-51", ""})
    void aTypingErrorIsFound(final String iban) {
        assertThat(Iban.isValid(iban)).isFalse();
    }

    @Test
    void theLengthEndsWhereTheStandardSays() {
        // made up, but with right check digits: 14 and 15 characters (the shortest there is), 34 (the longest) and 35
        assertThat(Iban.isValid(withCheckDigits(10))).isFalse();
        assertThat(Iban.isValid(withCheckDigits(11))).isTrue();
        assertThat(Iban.isValid(withCheckDigits(30))).isTrue();
        assertThat(Iban.isValid(withCheckDigits(31))).isFalse();
    }

    @Test
    void groupsOfFourWithoutASpaceAtTheEnd() {
        assertThat(Iban.grouped("DE02120300000000202051")).isEqualTo("DE02 1203 0000 0000 2020 51");
        // 16 characters (Belgium): the last group is full
        assertThat(Iban.grouped("BE68539007547034")).isEqualTo("BE68 5390 0754 7034");
        assertThat(Iban.grouped("")).isEmpty();
    }

    @Test
    void storedWithoutSpacesInCapitals() {
        assertThat(Iban.normalized(" de02 1203\u00a00000 ")).isEqualTo("DE0212030000");
    }

    /** "DE", check digits and an account of zeros: 98 minus the rest of "0…0DE00" (ISO 7064), D = 13, E = 14 — the zeros in front do not count. */
    private static String withCheckDigits(final int accountLength) {
        final int digitsOfDe00 = 131400;
        final int check = 98 - digitsOfDe00 % 97;
        return "DE%02d%s".formatted(check, "0".repeat(accountLength));
    }
}
