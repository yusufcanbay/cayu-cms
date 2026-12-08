package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The legal texts as plain text for another program (assets/legal-<lang>.json): only the content, no HTML left. */
class SiteLegalTest {

    @Test
    void contentBecomesPlainText() {
        final String html = """
                <html><body><header><p>Kopf</p></header><main>
                <h1>AGB</h1>
                <p>Es gilt   <strong>deutsches</strong> Recht.<br>Siehe <a href="https://example.org/">hier</a>.</p>
                <ul><li><p>Erstens</p></li><li>Zweitens<ul><li>darunter</li></ul></li></ul>
                <p>Mail: <a href="mailto:info@example.org">mailto:info@example.org</a></p>
                <p> </p>
                </main><footer><p>Fuß</p></footer></body></html>""";

        assertThat(SiteLegal.text(html)).isEqualTo("""
                AGB

                Es gilt deutsches Recht. Siehe hier (https://example.org/).

                - Erstens
                - Zweitens
                - darunter

                Mail: mailto:info@example.org""");
    }

    @Test
    void withoutContentNoText() {
        assertThat(SiteLegal.text("<html><body><p>nur Rahmen</p></body></html>")).isEmpty();
    }
}
