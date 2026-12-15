package de.cayu.cms.core.publish.control;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

import static org.assertj.core.api.Assertions.assertThat;

/** The opening hours of a contact card: long in the file, short and grouped for the QR code (with Quarkus: the texts are a message bundle). */
@QuarkusTest
class ContactCardHoursTest {

    private static final String GERMAN = "de";
    private static final String GERMANY = "de-DE";

    /** A practice as it is: mornings every weekday, afternoons on three of them — the card of a real website was 454 octets with them. */
    private static final List<Map<String, String>> PRACTICE = List.of(
            day("mon", "08:00", "12:00", "15:00", "18:00"),
            day("tue", "08:00", "12:00", "15:00", "18:00"),
            day("wed", "08:00", "12:00", "", ""),
            day("thu", "08:00", "12:00", "15:00", "18:00"),
            day("fri", "08:00", "12:00", "", ""));

    @Test
    void theShortNoteGroupsDaysWithTheSameTimesInTheOrderOfTheWeek() {
        assertThat(ContactCards.shortHoursNote(PRACTICE, GERMAN, GERMANY))
                .isEqualTo("Öffnungszeiten: Mo, Di, Do 08:00–12:00, 15:00–18:00; Mi, Fr 08:00–12:00");
        // typed in another order: still the order of the week
        final List<Map<String, String>> mixed = List.of(PRACTICE.get(4), PRACTICE.get(0), PRACTICE.get(2));
        assertThat(ContactCards.shortHoursNote(mixed, GERMAN, GERMANY)).isEqualTo("Öffnungszeiten: Mo 08:00–12:00, 15:00–18:00; Mi, Fr 08:00–12:00");
        assertThat(ContactCards.shortHoursNote(List.of(), GERMAN, GERMANY)).isEmpty();
    }

    @Test
    void aDifferentSecondTimeIsNoGroup() {
        final List<Map<String, String>> days = List.of(day("mon", "08:00", "12:00", "15:00", "18:00"), day("tue", "08:00", "12:00", "14:00", "18:00"));
        assertThat(ContactCards.shortHoursNote(days, GERMAN, GERMANY)).isEqualTo("Öffnungszeiten: Mo 08:00–12:00, 15:00–18:00; Di 08:00–12:00, 14:00–18:00");
    }

    @Test
    void theShortNamesAreThoseOfTheLanguage() {
        final List<Map<String, String>> days = List.of(day("sat", "09:00", "13:00", "", ""), day("sun", "10:00", "12:00", "", ""));
        assertThat(ContactCards.shortHoursNote(days, "en", "en-GB")).isEqualTo("Opening hours: Sat 09:00–13:00; Sun 10:00–12:00");
    }

    @Test
    void theRealCardKeepsItsHoursInTheQrCodeShortAndInTheFileLong() {
        final String note = ContactCards.hoursNote(PRACTICE, GERMAN, GERMANY);
        final String shortNote = ContactCards.shortHoursNote(PRACTICE, GERMAN, GERMANY);
        final VCard.Values values = new VCard.Values("Hausarztpraxis Dr. med. Sonnenschein", "Lindenstraße 23", "12345", "Musterstadt", "+4930123456789",
                "praxis@hausarzt-sonnenschein.example", "https://www.hausarzt-sonnenschein.example", note, shortNote);
        final String file = VCard.of(values);
        // too long with the whole note — the case that left a phone without hours
        assertThat(file.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(VCard.QR_MAX_OCTETS);
        assertThat(file.replace("\r\n ", "")).contains("NOTE:Öffnungszeiten: Montag 08:00–12:00\\, 15:00–18:00\\; Dienstag");
        final String qr = VCard.forQr(values);
        assertThat(qr.replace("\r\n ", "")).contains("NOTE:Öffnungszeiten: Mo\\, Di\\, Do 08:00–12:00\\, 15:00–18:00\\; Mi\\, Fr 08:00–12:00\r\n")
                .contains("TEL;TYPE=WORK,VOICE:+4930123456789").contains("EMAIL;TYPE=INTERNET:praxis@hausarzt-sonnenschein.example");
    }

    private static Map<String, String> day(final String day, final String from, final String to, final String from2, final String to2) {
        return Map.of(SiteLayout.DAY, day, SiteLayout.FROM, from, SiteLayout.TO, to, SiteLayout.FROM2, from2, SiteLayout.TO2, to2);
    }
}
