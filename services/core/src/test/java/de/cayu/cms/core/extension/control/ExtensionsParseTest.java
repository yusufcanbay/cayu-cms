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

    /** One entry per line, as a Docker Compose file reads best — like the entries of the blocks (ExtensionBlocks). */
    @Test
    void entriesMayStandOnLinesOfTheirOwn() {
        assertThat(Extensions.parse("Laden|/laden/\nBuchung|/buchung/;\r\nKurse|/kurse/\n")).extracting(Extensions.Entry::href)
                .containsExactly("/laden/", "/buchung/", "/kurse/");
    }

    @Test
    void aNameExactlyAtTheLimitStays() {
        final String longest = "x".repeat(Extensions.NAME_MAX);
        assertThat(Extensions.parse(longest + "|/lang/")).containsExactly(new Extensions.Entry(longest, "/lang/", Extensions.DEFAULT_ICON));
    }

    @Test
    void anIconNameUpToItsLimitOfSmallLettersDigitsAndDashes() {
        // the first and last letter and digit of each range: a swapped "<" / "<=" leaves one of them out
        final String longest = "a".repeat(Extensions.ICON_MAX);
        assertThat(this.icon("az09-")).isEqualTo("az09-");
        assertThat(this.icon(longest)).isEqualTo(longest);
        assertThat(Extensions.parse("Shop|/shop/|" + longest + "a")).isEmpty();
        // just outside each range: "`" before "a", "{" after "z", "/" before "0", ":" after "9"
        assertThat(Extensions.parse("Shop|/shop/|a`;Shop|/shop/|a{;Shop|/shop/|a/;Shop|/shop/|a:")).isEmpty();
    }

    @Test
    void aPathUpToItsLimit() {
        final String longest = "/" + "a".repeat(Extensions.PATH_MAX - 1);
        assertThat(Extensions.parse("Shop|" + longest)).extracting(Extensions.Entry::href).containsExactly(longest);
        assertThat(Extensions.parse("Shop|" + longest + "a")).isEmpty();
        // letters only of plain ASCII: "ä" is a letter, but not one of the first 128 characters
        assertThat(Extensions.parse("Shop|/a_b.c-d/;Laden|/läden/")).extracting(Extensions.Entry::href).containsExactly("/a_b.c-d/");
    }

    private String icon(final String icon) {
        return Extensions.parse("Shop|/shop/|" + icon).getFirst().icon();
    }
}
