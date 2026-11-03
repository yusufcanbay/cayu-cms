package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Links out of the easy-language part say so — the others stay as they are. */
class EasyLinksTest {

    private static final String NOTE = "(in Alltags-Sprache)";

    @Test
    void linkToAPageInEverydayLanguageIsMarked() {
        final String html = "<p><a href=\"/eltern/\">Für Eltern</a></p>"
                + "<a class=\"cayu-button\" href=\"/termine/\"><span class=\"cayu-button__label\">Termine</span></a>";
        assertThat(EasyLinks.marked(html, "/leichte-sprache/", NOTE)).isEqualTo(
                "<p><a href=\"/eltern/\">Für Eltern <span class=\"cayu-link-note\">(in Alltags-Sprache)</span></a></p>"
                        + "<a class=\"cayu-button\" href=\"/termine/\"><span class=\"cayu-button__label\">Termine</span>"
                        + " <span class=\"cayu-link-note\">(in Alltags-Sprache)</span></a>");
    }

    @Test
    void linksWithinEasyLanguageAndElsewhereStayAsTheyAre() {
        final String html = "<a href=\"/leichte-sprache/kontakt/\">Kontakt</a> <a href=\"tel:030123\">030 123</a>"
                + " <a href=\"mailto:a@b.de\">E-Mail</a> <a href=\"https://www.berlin.de/\">Berlin</a>"
                + " <a href=\"/media/1/plan.pdf\">Plan</a> <a href=\"//cdn.example/\">x</a> <a href=\"#main\">Inhalt</a>";
        assertThat(EasyLinks.marked(html, "/leichte-sprache/", NOTE)).isEqualTo(html);
        assertThat(EasyLinks.marked("<p>Ohne Link</p>", "/leichte-sprache/", NOTE)).isEqualTo("<p>Ohne Link</p>");
    }
}
