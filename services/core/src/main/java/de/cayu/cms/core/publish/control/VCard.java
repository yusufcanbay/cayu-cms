package de.cayu.cms.core.publish.control;

import java.nio.charset.StandardCharsets;

/**
 * One address of the website as a contact card (vCard), for the QR code and the "save contact" link of a contact box. Version 3.0 (RFC 2426), not
 * 4.0 (RFC 6350): the contacts app of Android reads 2.1 and 3.0 (its importer, com.android.vcard, knows no 4.0), iOS reads all — 3.0 works on both.
 * Lines without a value are left out; every text is escaped as RFC 2426 section 4 asks, long lines folded as in RFC 2425 section 5.8.1.
 */
public final class VCard {

    /** Line end of a vCard (RFC 2425 section 5.8.1). */
    static final String CRLF = "\r\n";
    /** Longest line in octets, without its line end — "SHOULD be folded" beyond (RFC 2425 section 5.8.1). */
    static final int MAX_LINE_OCTETS = 75;
    /** A line break in a text value — of any kind it comes as, it is escaped as {@code \n}. */
    private static final String LINE_BREAK = "\n";
    /** A folded line goes on with one white space, which takes an octet of the next line. */
    private static final String FOLD = CRLF + " ";

    /**
     * Longest card in a QR code, in octets: 412 is what a QR code of version 15 holds in byte mode at error correction M (ISO/IEC 18004, table 7) —
     * 77 modules and the quiet zone, so in the window of the contact box (at least 80 % of a phone's width, about 300 CSS pixels) a module stays at 3.5
     * pixels, which a phone camera reads at arm's length. A longer card goes into the QR code without its note (the opening hours); the file keeps it.
     */
    static final int QR_MAX_OCTETS = 412;

    /**
     * What a card needs — empty strings for what the address does not have; {@code phone} as dialled from abroad ({@code +4930…}); {@code note} the
     * opening hours as one line (RFC 2426 has no field for them), {@code shortNote} the same shorter (for the QR code, see {@link #forQr}).
     */
    public record Values(String name, String street, String postalCode, String city, String phone, String email, String url, String note, String shortNote) {

        /** The same card with this note (and no shorter one). */
        Values withNote(final String text) {
            return new Values(this.name, this.street, this.postalCode, this.city, this.phone, this.email, this.url, text, "");
        }
    }

    private VCard() {
    }

    /** The card, lines ended by CRLF. */
    public static String of(final Values values) {
        final StringBuilder card = new StringBuilder();
        line(card, "BEGIN:VCARD");
        line(card, "VERSION:3.0");
        line(card, "FN:" + escape(values.name()));
        // N is required in 3.0; the name of a practice or club has no first name, so all of it is the family name
        line(card, "N:" + escape(values.name()) + ";;;;");
        if (!values.street().isEmpty() || !values.postalCode().isEmpty() || !values.city().isEmpty()) {
            // post office box; extended address; street; locality; region; postal code; country
            line(card, "ADR;TYPE=WORK:;;" + escape(values.street()) + ";" + escape(values.city()) + ";;" + escape(values.postalCode()) + ";");
        }
        if (!values.phone().isEmpty()) {
            line(card, "TEL;TYPE=WORK,VOICE:" + escape(values.phone()));
        }
        if (!values.email().isEmpty()) {
            line(card, "EMAIL;TYPE=INTERNET:" + escape(values.email()));
        }
        if (!values.url().isEmpty()) {
            line(card, "URL:" + escape(values.url()));
        }
        if (!values.note().isEmpty()) {
            line(card, "NOTE:" + escape(values.note()));
        }
        line(card, "END:VCARD");
        return card.toString();
    }

    /**
     * The card for a QR code, still large enough to scan: the whole card up to {@link #QR_MAX_OCTETS}, else with the short note if that fits, else
     * without a note.
     */
    public static String forQr(final Values values) {
        final String card = of(values);
        if (fits(card)) {
            return card;
        }
        final String shorter = of(values.withNote(values.shortNote()));
        if (fits(shorter)) {
            return shorter;
        }
        return of(values.withNote(""));
    }

    private static boolean fits(final String card) {
        return card.getBytes(StandardCharsets.UTF_8).length <= QR_MAX_OCTETS;
    }

    /** A text value as RFC 2426 section 4 asks: backslash, comma and semicolon with a backslash before, a line break as {@code \n}. */
    static String escape(final String text) {
        return text.replace("\\", "\\\\")
                .replace(",", "\\,")
                .replace(";", "\\;")
                .replace(CRLF, LINE_BREAK)
                .replace("\r", LINE_BREAK)
                .replace(LINE_BREAK, "\\n");
    }

    /** One line, folded so no part is longer than {@link #MAX_LINE_OCTETS} — never inside a character of more than one octet. */
    static String fold(final String line) {
        final StringBuilder folded = new StringBuilder();
        int octets = 0;
        int index = 0;
        while (index < line.length()) {
            final int character = line.codePointAt(index);
            final String text = new String(Character.toChars(character));
            final int length = text.getBytes(StandardCharsets.UTF_8).length;
            if (octets + length > MAX_LINE_OCTETS) {
                folded.append(FOLD);
                // the space starting the next line counts
                octets = 1;
            }
            folded.append(text);
            octets += length;
            index += Character.charCount(character);
        }
        return folded.toString();
    }

    private static void line(final StringBuilder card, final String line) {
        card.append(fold(line)).append(CRLF);
    }
}
