package de.cayu.cms.core.extension.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What an entry for the admin may be: a short name and a path of the same website. */
class ExtensionsParseTest {

    @Test
    void goodEntriesStayTheOthersAreLeftOut() {
        final String text = " Laden | /laden/admin/ ;;Buchung|/buchung/;"
                // elsewhere, a script, no path, no name, an icon that is no name, a name over the limit
                + "Fremd|//example.org/;Skript|javascript:alert(1);Leer|;|/ohne-name/;A|/a/|/b/;" + "x".repeat(Extensions.NAME_MAX + 1) + "|/lang/;"
                + "Umlaut|/läden/";
        assertThat(Extensions.parse(text)).containsExactly(new Extensions.Entry("Laden", "/laden/admin/", Extensions.DEFAULT_ICON),
                new Extensions.Entry("Buchung", "/buchung/", Extensions.DEFAULT_ICON));
        assertThat(Extensions.parse("Shop|/shop/admin/|shopping-bag;Kaputt|/k/|<svg>;Vier|/v/|a|b"))
                .containsExactly(new Extensions.Entry("Shop", "/shop/admin/", "shopping-bag"));
        assertThat(Extensions.parse("")).isEmpty();
    }

    @Test
    void aNameExactlyAtTheLimitStays() {
        final String longest = "x".repeat(Extensions.NAME_MAX);
        assertThat(Extensions.parse(longest + "|/lang/")).containsExactly(new Extensions.Entry(longest, "/lang/", Extensions.DEFAULT_ICON));
    }
}
