package de.cayu.cms.core.publish.control;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VCardTest {

    /** All fields filled — the card a practice with everything typed in gets. */
    private static final VCard.Values FULL = new VCard.Values("Praxis Sonne", "Lindenweg 3", "12345", "Musterstadt", "+4930123456",
            "praxis@example.org", "https://praxis.example.org", "", "");
    /** Octets of "ü" in UTF-8. */
    private static final int UMLAUT_OCTETS = 2;

    @Test
    void everyFieldOnItsLineInVersionThree() {
        assertThat(VCard.of(FULL)).isEqualTo("BEGIN:VCARD\r\n"
                + "VERSION:3.0\r\n"
                + "FN:Praxis Sonne\r\n"
                + "N:Praxis Sonne;;;;\r\n"
                + "ADR;TYPE=WORK:;;Lindenweg 3;Musterstadt;;12345;\r\n"
                + "TEL;TYPE=WORK,VOICE:+4930123456\r\n"
                + "EMAIL;TYPE=INTERNET:praxis@example.org\r\n"
                + "URL:https://praxis.example.org\r\n"
                + "END:VCARD\r\n");
    }

    @Test
    void whatTheAddressDoesNotHaveIsLeftOut() {
        final String card = VCard.of(new VCard.Values("Verein", "", "", "", "", "", "", "", ""));
        assertThat(card).isEqualTo("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Verein\r\nN:Verein;;;;\r\nEND:VCARD\r\n");
    }

    @Test
    void onlyACityStillGivesAnAddressLine() {
        // each of the three parts alone is enough for the line: a broken || would leave it out
        assertThat(VCard.of(new VCard.Values("A", "", "", "Ort", "", "", "", "", ""))).contains("ADR;TYPE=WORK:;;;Ort;;;\r\n");
        assertThat(VCard.of(new VCard.Values("A", "", "12345", "", "", "", "", "", ""))).contains("ADR;TYPE=WORK:;;;;;12345;\r\n");
        assertThat(VCard.of(new VCard.Values("A", "Weg 1", "", "", "", "", "", "", ""))).contains("ADR;TYPE=WORK:;;Weg 1;;;;\r\n");
    }

    @Test
    void commaSemicolonBackslashAndLineBreaksAreEscaped() {
        assertThat(VCard.escape("Müller, Schmidt; Partner")).isEqualTo("Müller\\, Schmidt\\; Partner");
        assertThat(VCard.escape("a\\b")).isEqualTo("a\\\\b");
        assertThat(VCard.escape("eins\r\nzwei\ndrei\rvier")).isEqualTo("eins\\nzwei\\ndrei\\nvier");
        // a semicolon in the name must not start a new part of N
        assertThat(VCard.of(new VCard.Values("Dr. A; B", "", "", "", "", "", "", "", ""))).contains("N:Dr. A\\; B;;;;\r\n");
    }

    @Test
    void aLineOfExactlyTheLimitStaysOneLineOneMoreIsFolded() {
        final String atLimit = "x".repeat(VCard.MAX_LINE_OCTETS);
        assertThat(VCard.fold(atLimit)).isEqualTo(atLimit);
        final String beyond = atLimit + "y";
        assertThat(VCard.fold(beyond)).isEqualTo(atLimit + "\r\n y");
        // a folded line has one octet less: its leading space counts
        final String continued = "y".repeat(VCard.MAX_LINE_OCTETS - 1);
        assertThat(VCard.fold(atLimit + continued)).isEqualTo(atLimit + "\r\n " + continued);
        assertThat(VCard.fold(atLimit + continued + "z")).isEqualTo(atLimit + "\r\n " + continued + "\r\n z");
    }

    @Test
    void foldingNeverSplitsACharacterAndCountsOctets() {
        // "ü" takes two octets in UTF-8: 74 of them fit 37 characters, 38 would be 76 octets
        final String umlauts = "ü".repeat(VCard.MAX_LINE_OCTETS);
        final String folded = VCard.fold(umlauts);
        for (final String line : folded.split("\r\n")) {
            assertThat(line.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(VCard.MAX_LINE_OCTETS);
        }
        assertThat(folded.replace("\r\n ", "")).isEqualTo(umlauts);
        assertThat(folded.split("\r\n")[0]).isEqualTo("ü".repeat(VCard.MAX_LINE_OCTETS / UMLAUT_OCTETS));
        // the next lines start with the space, which counts: one octet less for the characters
        assertThat(Arrays.stream(folded.split("\r\n")).skip(1)).allMatch(line -> line.startsWith(" "));
    }

    @Test
    void theNoteComesAfterTheUrlEscapedLikeEveryText() {
        final VCard.Values hours = withNote("Öffnungszeiten: Montag 08:00–12:00, 15:00–18:00; Dienstag 09:00–13:00");
        // unfolded (RFC 2425 section 5.8.1): the line is longer than 75 octets
        assertThat(VCard.of(hours).replace("\r\n ", "")).contains("URL:https://praxis.example.org\r\nNOTE:Öffnungszeiten: Montag 08:00–12:00\\, 15:00–18:00\\; Dienstag 09:00–13:00\r\n"
                + "END:VCARD\r\n");
        assertThat(VCard.of(FULL)).doesNotContain("NOTE");
    }

    @Test
    void theQrCodeKeepsTheNoteUpToTheLimit() {
        final int length = longestFittingNote();
        final VCard.Values atLimit = withNotes("x".repeat(length), "");
        final String atLimitCard = VCard.of(atLimit);
        assertThat(octets(atLimitCard)).isEqualTo(VCard.QR_MAX_OCTETS);
        assertThat(VCard.forQr(atLimit)).isEqualTo(atLimitCard);
    }

    @Test
    void oneOctetBeyondTheShortNoteIsTakenIfItFits() {
        final int length = longestFittingNote();
        final VCard.Values full = withNotes("x".repeat(length + 1), "y".repeat(length));
        assertThat(octets(VCard.of(full))).isEqualTo(VCard.QR_MAX_OCTETS + 1);
        final String qr = VCard.forQr(full);
        assertThat(octets(qr)).isEqualTo(VCard.QR_MAX_OCTETS);
        assertThat(qr.replace("\r\n ", "")).contains("NOTE:" + "y".repeat(length) + "\r\n").doesNotContain("xx");
    }

    @Test
    void aShortNoteOneOctetBeyondTooLeavesTheNoteOut() {
        final int length = longestFittingNote();
        final VCard.Values full = withNotes("x".repeat(length + 2), "y".repeat(length + 1));
        assertThat(octets(VCard.of(full.withNote(full.shortNote())))).isEqualTo(VCard.QR_MAX_OCTETS + 1);
        assertThat(VCard.forQr(full)).isEqualTo(VCard.of(FULL)).doesNotContain("NOTE");
        // no short note at all: no note either
        assertThat(VCard.forQr(withNotes("x".repeat(length + 1), ""))).isEqualTo(VCard.of(FULL));
    }

    /** The longest note with which the card still fits a QR code — searched, not computed: a folded line costs three octets more. */
    private static int longestFittingNote() {
        int length = 1;
        while (octets(VCard.of(withNote("x".repeat(length + 1)))) <= VCard.QR_MAX_OCTETS) {
            length++;
        }
        return length;
    }

    private static VCard.Values withNote(final String note) {
        return withNotes(note, "");
    }

    private static VCard.Values withNotes(final String note, final String shortNote) {
        return new VCard.Values(FULL.name(), FULL.street(), FULL.postalCode(), FULL.city(), FULL.phone(), FULL.email(), FULL.url(), note, shortNote);
    }

    private static int octets(final String card) {
        return card.getBytes(StandardCharsets.UTF_8).length;
    }
}
