package de.cayu.cms.core.ai.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The parts of the AI check that need no service: what goes there, and what of the answer is kept. */
class AiPartsTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @Test
    void pageBecomesTextBlockByBlockWithItsImages() {
        final UUID photo = UUID.randomUUID();
        final String html = "<main><h1>Termine</h1>"
                + "<section data-cayu-block=\"b1\"><h2>Elternabend</h2><ul><li><p>Aula</p></li></ul>"
                + "<details><summary>Gibt es Hort?</summary><p>Ja.</p></details>"
                + "<img src=\"/api/admin/preview/media/" + photo + "/a-960.jpg\" alt=\"Aula mit Stühlen\">"
                + "<img src=\"/x.png\" alt=\"\"><a href=\"/kontakt/\">Kontakt</a>"
                + "<div class=\"cayu-hero__part--hidden\"><p>Ausgeblendet</p></div></section></main>";
        final AiPageContent content = AiPageContent.of(html);
        assertThat(content.text()).contains("# Termine", "[block b1]", "## Elternabend", "- Aula\n", "[question] Gibt es Hort?",
                "[image 1: description \"Aula mit Stühlen\"]", "[image 2: description \"\" (marked as decorative)]",
                "[link: \"Kontakt\" -> /kontakt/]").doesNotContain("Ausgeblendet");
        assertThat(content.images()).containsExactly(new AiPageContent.Image(photo, "Aula mit Stühlen"));
        assertThat(content.blockIds()).containsExactly("b1");
        assertThat(AiPageContent.of("<p>ohne main</p>").text()).isEmpty();
        assertThat(AiPageContent.of("<main><div data-cayu-block=\"b\"><p>" + "x".repeat(30_000) + "</p></div></main>").text())
                .hasSizeLessThan(AiPageContent.MAX_LETTERS + 10).endsWith("[…]");
    }

    @Test
    void instructionSaysWhatTheRulesCannotAndInWhichLanguage() {
        assertThat(AiPrompt.system(false, "German")).contains("in German", "At most 15").doesNotContain("Leichte Sprache", "{easy}", "{max}", "{language}");
        assertThat(AiPrompt.system(true, "English")).contains("Leichte Sprache", "in English");
    }

    @Test
    void onlyUsableHintsAreKept() {
        final String answer = "Hier ist meine Einschätzung:\n{\"hints\": [{\"block\": \"b1\", \"text\": \"" + "a".repeat(200)
                + "\", \"problem\": \"Zu lang\", \"suggestion\": \"Kürzer\"}, {\"block\": \"b1\", \"problem\": \"  \"}]}";
        final List<AiHint> hints = AiPrompt.hints(answer, List.of("b1"), JSON);
        assertThat(hints).hasSize(1);
        assertThat(hints.getFirst().text()).hasSize(120).endsWith("…");

        final StringBuilder many = new StringBuilder("{\"hints\": [");
        for (int index = 0; index < 20; index++) {
            many.append(index == 0 ? "" : ",").append("{\"text\": \"t").append(index).append("\", \"problem\": \"p").append(index).append("\"}");
        }
        assertThat(AiPrompt.hints(many.append("]}").toString(), List.of(), JSON)).hasSize(AiPrompt.MAX_HINTS);

        assertThatThrownBy(() -> AiPrompt.hints(null, List.of(), JSON)).isInstanceOf(AiPrompt.Unreadable.class);
        assertThatThrownBy(() -> AiPrompt.hints("{kaputt}", List.of(), JSON)).isInstanceOf(AiPrompt.Unreadable.class);
        assertThatThrownBy(() -> AiPrompt.hints("{\"other\": 1}", List.of(), JSON)).isInstanceOf(AiPrompt.Unreadable.class);
    }

    @Test
    void theSameWordsTwiceBecomeOneHint() {
        final String answer = "{\"hints\": [{\"block\": \"b1\", \"text\": \"rechtzeitig\", \"problem\": \"Wie früh?\", \"suggestion\": \"Zwei Wochen.\"},"
                + " {\"block\": \"b1\", \"text\": \"rechtzeitig\", \"problem\": \"Bei wem?\", \"suggestion\": \"\"},"
                + " {\"block\": \"b1\", \"text\": \"Hort\", \"problem\": \"Wann?\", \"suggestion\": \"\"}]}";
        final List<AiHint> hints = AiPrompt.hints(answer, List.of("b1"), JSON);
        assertThat(hints).containsExactly(new AiHint("b1", "rechtzeitig", "Wie früh? Bei wem?", "Zwei Wochen."),
                new AiHint("b1", "Hort", "Wann?", ""));
    }

    @Test
    void photoTypeIsTakenFromItsFirstBytes() {
        assertThat(AiCheckService.mediaType(new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0})).isEqualTo("image/jpeg");
        assertThat(AiCheckService.mediaType(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0})).isEqualTo("image/png");
        assertThat(AiCheckService.mediaType("RIFF0000WEBPVP8 ".getBytes())).isEqualTo("image/webp");
        assertThat(AiCheckService.mediaType("GIF89a0".getBytes())).isEqualTo("image/gif");
        assertThat(AiCheckService.mediaType("<svg></svg>".getBytes())).isNull();
        // a PDF is known, but no photo
        assertThat(AiCheckService.mediaType("%PDF-1.7".getBytes())).isNull();
    }
}
