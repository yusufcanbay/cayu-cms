package de.cayu.cms.core.component.control;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RichTextSanitizerTest {

    @Test
    void plainTextBecomesParagraphsWithLineBreaks() {
        assertThat(RichTextSanitizer.fromPlain("Montag zu\nDienstag offen\n\nBitte <anrufen> & warten"))
                .isEqualTo("<p>Montag zu<br>Dienstag offen</p><p>Bitte &lt;anrufen&gt; &amp; warten</p>");
    }

    @Test
    void formattedTextStaysAsItIs() {
        assertThat(RichTextSanitizer.fromPlain("<p>Schon <strong>formatiert</strong></p>"))
                .isEqualTo("<p>Schon <strong>formatiert</strong></p>");
        assertThat(RichTextSanitizer.sanitize(RichTextSanitizer.fromPlain("a < b\nc"))).isEqualTo("<p>a &lt; b<br />c</p>");
    }

    @Test
    void subheadingsAreKeptAsH3OnlyWhereAllowed() {
        final String pasted = "<h1>Lebenslauf</h1><p>2014 Approbation</p><h4 class=\"x\">Fachgebiet</h4>";
        assertThat(RichTextSanitizer.sanitize(pasted, true))
                .isEqualTo("<h3>Lebenslauf</h3><p>2014 Approbation</p><h3>Fachgebiet</h3>");
        assertThat(RichTextSanitizer.sanitize(pasted))
                .isEqualTo("<p>Lebenslauf</p><p>2014 Approbation</p><p>Fachgebiet</p>");
    }

    @Test
    void emptyParagraphsForSpaceAreDroppedTheTextStays() {
        assertThat(RichTextSanitizer.sanitize("<p>Oben</p><p><br></p><p>&nbsp;</p><p> </p><p></p><p>Unten</p>"))
                .isEqualTo("<p>Oben</p><p>Unten</p>");
        assertThat(RichTextSanitizer.sanitize("<p>Zeile<br>zwei</p>")).isEqualTo("<p>Zeile<br />zwei</p>");
    }
}
