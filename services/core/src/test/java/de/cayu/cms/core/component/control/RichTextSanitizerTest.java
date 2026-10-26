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
}
