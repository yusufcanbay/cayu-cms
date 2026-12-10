package de.cayu.cms.core.extension.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What an entry for the admin may be: a short name and a path of the same website. */
class ExtensionsParseTest {

    @Test
    void goodEntriesStayTheOthersAreLeftOut() {
        final String text = " Laden | /laden/admin/ ;;Buchung|/buchung/;"
                // elsewhere, a script, no path, no name, too many parts, a name over the limit
                + "Fremd|//example.org/;Skript|javascript:alert(1);Leer|;|/ohne-name/;A|/a/|/b/;" + "x".repeat(Extensions.NAME_MAX + 1) + "|/lang/;"
                + "Umlaut|/läden/";
        assertThat(Extensions.parse(text)).containsExactly(new Extensions.Entry("Laden", "/laden/admin/"), new Extensions.Entry("Buchung", "/buchung/"));
        assertThat(Extensions.parse("")).isEmpty();
    }
}
