package de.cayu.cms.core.publish.control;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.QrCodes;

import static org.assertj.core.api.Assertions.assertThat;

class DonationTest {

    /** The usual German example, no real account. */
    private static final String IBAN = "DE02120300000000202051";
    private static final String HOLDER = "Förderverein Muster e. V.";

    @Test
    void theTextOfTheCodeHasALineForEachPart() {
        // EPC069-12: tag, version, UTF-8, SCT, BIC (none), name, IBAN, amount, purpose code (none), structured reference (none), text
        assertThat(Donation.transfer(HOLDER, IBAN, new BigDecimal("25.00"), "Spende"))
                .isEqualTo("BCD\n002\n1\nSCT\n\nFörderverein Muster e. V.\nDE02120300000000202051\nEUR25.00\n\n\nSpende");
    }

    @Test
    void withoutAnAmountItsLineStaysEmpty() {
        assertThat(Donation.transfer(HOLDER, IBAN, null, "Spende"))
                .isEqualTo("BCD\n002\n1\nSCT\n\nFörderverein Muster e. V.\nDE02120300000000202051\n\n\n\nSpende");
    }

    @Test
    void whatPeopleReadIsWhatTheCodeSays() {
        final Map<String, Object> shown = Donation.shown(Map.of("holder", HOLDER, "iban", IBAN, "purpose", "Spende", "amount", 12.5), Locale.GERMANY);

        assertThat(shown).containsEntry("ibanShown", "DE02 1203 0000 0000 2020 51");
        // Java puts a space that does not break before the sign
        assertThat(shown.get("amountShown")).isEqualTo("12,50\u00a0€");
        assertThat(shown.get("code")).isEqualTo(QrCodes.svg(Donation.transfer(HOLDER, IBAN, new BigDecimal("12.50"), "Spende")));
    }

    @Test
    void theAmountIsInEurosInEveryLanguage() {
        assertThat(Donation.shown(Map.of("amount", 5), Locale.US).get("amountShown")).isEqualTo("€5.00");
    }

    @Test
    void noCodeWithoutAHolderOrWithAWrongIban() {
        final Map<String, Object> values = new HashMap<>(Map.of("holder", HOLDER, "iban", IBAN));
        assertThat(Donation.shown(values, Locale.GERMANY).get("code")).isNotNull();

        values.put("iban", "DE02120300000000202052");
        assertThat(Donation.shown(values, Locale.GERMANY).get("code")).isNull();
        values.put("iban", IBAN);
        values.put("holder", " ");
        assertThat(Donation.shown(values, Locale.GERMANY).get("code")).isNull();
        assertThat(Donation.shown(Map.of(), Locale.GERMANY).get("code")).isNull();
    }
}
