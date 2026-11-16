package de.cayu.cms.core.accessibility.control;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Every rule: what it finds, and what it leaves alone — a hint that cries wolf is soon ignored. */
class AccessibilityCheckTest {

    /** A few of CaYu's German words — the lists themselves are tested in AccessibilityWordsTest. */
    private static final AccessibilityWords.Words GERMAN = new AccessibilityWords.Words(
            Set.of("hier", "mehr", "weiter"), Set.of("bild", "foto"));


    @Test
    void imageDescriptionThatIsAFileNameOrJustImage() {
        final List<AccessibilityHint> hints = this.check("""
                <img src="a.jpg" alt="IMG_2034.JPG" data-cayu-field="image">
                <img src="b.jpg" alt="Foto">
                <img src="c.jpg" alt="DSC 0042">
                <img src="d.jpg" alt="Wartezimmer mit hellen Stühlen">
                <img src="e.jpg" alt="">""");
        assertThat(this.rules(hints)).containsExactly("altMeaningless", "altMeaningless", "altMeaningless");
        assertThat(hints.getFirst()).isEqualTo(new AccessibilityHint(AccessibilityRule.ALT_MEANINGLESS, "b1", "image", "IMG_2034.JPG", Map.of()));
    }

    @Test
    void linkTextsThatSayNothingAddressesAndDocuments() {
        final List<AccessibilityHint> hints = this.check("""
                <div class="cayu-text" data-cayu-field="text">
                  <p>Den Bogen finden Sie <a href="/bogen/">hier</a>. <a href="/a/">Mehr …</a>
                     <a href="https://www.beispiel.de/anmeldung">https://www.beispiel.de/anmeldung</a>
                     <a href="/media/1/aufnahmebogen.pdf">Aufnahmebogen</a>
                     <a href="/kontakt/">Zum Kontaktformular</a>
                     <a href="/team/" aria-label="Unser Team kennenlernen">mehr</a></p>
                </div>""");
        assertThat(this.rules(hints)).containsExactly("linkVague", "linkVague", "linkAddress", "linkPdf");
        assertThat(hints.getFirst().text()).isEqualTo("hier");
        assertThat(hints.getFirst().field()).isEqualTo("text");
    }

    @Test
    void sameLinkTextForDifferentTargets() {
        final List<AccessibilityHint> hints = this.check("""
                <p><a href="/impfen/">Termin</a> <a href="/vorsorge/">Termin</a> <a href="/impfen/">Termin</a></p>
                <p><a href="/kontakt/">Kontakt</a> <a href="/kontakt/">Kontakt</a></p>""");
        assertThat(hints).containsExactly(new AccessibilityHint(AccessibilityRule.LINK_SAME_TEXT, "b1", null, "Termin", Map.of("count", "2")));
    }

    @Test
    void headingThatSkipsALevel() {
        final String html = "<main><h1>Seite</h1>"
                + "<div data-cayu-block=\"b1\"><h2>Leistungen</h2><h4>Impfungen</h4><h3>Vorsorge</h3><h4> </h4></div></main>";
        assertThat(AccessibilityCheck.of(html, "de", GERMAN))
                .containsExactly(new AccessibilityHint(AccessibilityRule.HEADING_JUMP, "b1", null, "Impfungen", Map.of("from", "2", "to", "4")));
    }

    @Test
    void buttonWithATextButNowhereToGo() {
        final List<AccessibilityHint> hints = this.check("""
                <a class="cayu-button" href="#"><span class="cayu-button__label" data-cayu-field="buttonLabel">Termin anfragen</span></a>
                <a class="cayu-button" href="/kontakt/"><span class="cayu-button__label">Kontakt</span></a>
                <a class="cayu-button" href="#"><span class="cayu-button__label"></span></a>
                <a class="cayu-hero__part--hidden cayu-button" href="#"><span class="cayu-button__label">Ausgeblendet</span></a>""");
        assertThat(hints).containsExactly(new AccessibilityHint(AccessibilityRule.BUTTON_WITHOUT_TARGET, "b1", "buttonLabel", "Termin anfragen", Map.of()));
    }

    @Test
    void longTextOnAPhotoButNotBesideIt() {
        final String longText = "Wir sind eine Grundschule mit Ganztag. ".repeat(6);
        final List<AccessibilityHint> hints = this.check("""
                <section class="cayu-hero cayu-hero--cover"><div class="cayu-hero__lead" data-cayu-field="text"><p>%s</p></div></section>
                <section class="cayu-hero"><div class="cayu-hero__lead"><p>%s</p></div></section>
                <section class="cayu-hero cayu-hero--cover"><div class="cayu-hero__lead"><p>Willkommen!</p></div></section>"""
                .formatted(longText, longText));
        assertThat(this.rules(hints)).containsExactly("heroTextLong");
        assertThat(hints.getFirst().values()).containsEntry("max", "200");
    }

    @Test
    void videoWithoutSubtitles() {
        final List<AccessibilityHint> hints = this.check("""
                <video src="a.mp4"></video>
                <video src="b.mp4"><track kind="captions" src="b.vtt"></video>""");
        assertThat(this.rules(hints)).containsExactly("videoWithoutCaptions");
    }

    @Test
    void shoutedTextButNotAbbreviations() {
        final List<AccessibilityHint> hints = this.check("""
                <h2>ÖFFNUNGSZEITEN AB DEM 1. MÄRZ</h2>
                <p>Wir rechnen mit AOK, TK und HNO-Praxen ab.</p>
                <p>BITTE MASKE TRAGEN</p>""");
        assertThat(hints).extracting(AccessibilityHint::text).containsExactly("ÖFFNUNGSZEITEN AB DEM 1. MÄRZ");
    }

    @Test
    void boldParagraphThatIsMeantAsAHeading() {
        final List<AccessibilityHint> hints = this.check("""
                <div class="cayu-text"><p><strong>Unsere Sprechzeiten</strong></p>
                <p><strong>Wichtig:</strong> bitte Karte mitbringen.</p>
                <p><strong>Dieser Satz ist ganz fett, aber ein Satz.</strong></p></div>
                <p><strong>Außerhalb von Fließtext</strong></p>""");
        assertThat(hints).extracting(AccessibilityHint::text).containsExactly("Unsere Sprechzeiten");
        assertThat(this.rules(hints)).containsExactly("boldParagraph");
    }

    @Test
    void easyLanguageWantsShortSentencesAndWordsOnlyThere() {
        final String text = "<p>Das ist ein sehr langer Satz mit vielen vielen Wörtern, die man in Leichter Sprache "
                + "lieber auf mehrere kurze Sätze verteilen sollte. Kurzer Satz. Die Krankenversicherungskarte bitte. "
                + "Die Kranken·versicherungs·karte geht.</p>";
        final List<AccessibilityHint> easy = this.check(text, "de-x-easy");
        assertThat(this.rules(easy)).containsExactly("easySentenceLong", "easyWordLong");
        assertThat(easy.getFirst().values()).isEqualTo(Map.of("words", "22", "max", "15"));
        assertThat(easy.get(1).text()).isEqualTo("Krankenversicherungskarte");
        assertThat(this.check(text, "de")).isEmpty();
    }

    @Test
    void addressesInEasyLanguageAreNoLongWords() {
        final String text = "<p>Schreiben Sie: sekretariat@grundschule-am-testweg.org</p><p>Mehr hier: https://www.grundschule-am-testweg.org/anmeldung</p>"
                + "<p>Oder hier: www.grundschulfoerderverein.de</p><p>Die Krankenversicherungskarte bitte.</p>";
        final List<AccessibilityHint> easy = this.check(text, "de-x-easy");
        assertThat(easy).extracting(AccessibilityHint::text).containsExactly("Krankenversicherungskarte");
    }

    @Test
    void addressesAreOneWordWhateverTheyLookLike() {
        // no "www.", a long path, in brackets, capitals — each one word; "/" still splits ordinary words
        final String text = "<p>Mehr hier: https://grundschulfoerdervereinmusterstadt.de/schulanmeldungsformulare</p>"
                + "<p>Oder (www.grundschulfoerdervereinmusterstadt.de) und Www.grundschulfoerdervereinmusterstadt.de.</p>"
                + "<p>Schreiben Sie an SEKRETARIAT@GRUNDSCHULE-AM-TESTWEG.ORG.</p><p>Eltern/Kinder/Großeltern/Lehrkräfte.</p>";
        assertThat(this.check(text, "de-x-easy")).isEmpty();
        final String many = "<p>Eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn vierzehn "
                + "https://a.de/b/c/d/e/f/g/h.</p>";
        assertThat(this.check(many, "de-x-easy")).isEmpty();
    }

    @Test
    void onlyTheBlocksAreChecked() {
        final String html = "<header><a href=\"/\">hier</a></header><main><h1>Seite</h1><p><a href=\"/x/\">hier</a></p></main>";
        assertThat(AccessibilityCheck.of(html, "de", GERMAN)).isEmpty();
        assertThat(AccessibilityCheck.of("<p>ohne main</p>", "de", GERMAN)).isEmpty();
    }

    @Test
    void longTextIsShortenedAndTheSameHintInABlockComesOnce() {
        final List<AccessibilityHint> hints = this.check("""
                <p>DIES IST EIN SEHR LANGER TEXT IN GROSSBUCHSTABEN, DER WEIT MEHR ALS SECHZIG ZEICHEN HAT</p>
                <p><a href="/a/">hier</a> und <a href="/a/">hier</a></p>""");
        assertThat(hints.getFirst().text()).hasSizeLessThanOrEqualTo(60).endsWith("…");
        assertThat(this.rules(hints)).containsExactly("capitals", "linkVague");
    }

    private List<AccessibilityHint> check(final String content) {
        return this.check(content, "de");
    }

    private List<AccessibilityHint> check(final String content, final String view) {
        return AccessibilityCheck.of("<main><h1>Seite</h1><div data-cayu-block=\"b1\">" + content + "</div></main>", view, GERMAN);
    }

    private List<String> rules(final List<AccessibilityHint> hints) {
        return hints.stream().map(hint -> hint.rule().key()).toList();
    }
}
