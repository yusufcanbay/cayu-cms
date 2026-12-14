package de.cayu.cms.core.accessibility.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatementMergeTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private static JsonNode block(final String id, final String text) {
        final ObjectNode block = MAPPER.createObjectNode().put("type", "text").put("id", id);
        block.putObject("data").putObject("text").put("de", text);
        return block;
    }

    private static List<String> ids(final StatementMerge.Result result) {
        return result.blocks().stream().map(block -> block.path("id").asString()).toList();
    }

    private static String text(final StatementMerge.Result result, final String id) {
        return result.blocks().stream().filter(block -> block.path("id").asString().equals(id)).findFirst().orElseThrow()
                .at("/data/text/de").asString();
    }

    @Test
    void untouchedBlocksOfCayuAreMadeAnew() {
        final List<JsonNode> before = List.of(block("scope", "alt"), block("created", "am 1. Mai"));
        final List<JsonNode> made = List.of(block("scope", "alt"), block("created", "am 4. November"));
        final StatementMerge.Result result = StatementMerge.merge(before, made, before);
        assertThat(ids(result)).containsExactly("scope", "created");
        assertThat(text(result, "created")).isEqualTo("am 4. November");
        assertThat(result.keptChanged()).isEmpty();
    }

    @Test
    void whatThePeopleChangedOrAddedStays() {
        final List<JsonNode> before = List.of(block("scope", "{organisation}"), block("created", "am 1. Mai"), block("feedback", "melden"));
        // the school wrote its law into the scope and added the complaints body after "feedback"
        final List<JsonNode> page = List.of(block("scope", "Schule nach BIKTG Bln"), block("created", "am 1. Mai"), block("feedback", "melden"),
                block("own-1", "Landesbeauftragte für digitale Barrierefreiheit"));
        final List<JsonNode> made = List.of(block("scope", "{organisation} neu"), block("created", "am 4. November"), block("feedback", "melden"));
        final StatementMerge.Result result = StatementMerge.merge(page, made, before);
        assertThat(ids(result)).containsExactly("scope", "created", "feedback", "own-1");
        assertThat(text(result, "scope")).isEqualTo("Schule nach BIKTG Bln");
        assertThat(text(result, "created")).isEqualTo("am 4. November");
        assertThat(result.keptChanged()).containsExactly("scope");
    }

    @Test
    void ownBlocksStayWhereTheyWereAlsoWhenBlocksComeAndGo() {
        final List<JsonNode> before = List.of(block("scope", "a"), block("barrier-0-h", "Alt"), block("barrier-0", "alt"), block("feedback", "f"));
        final List<JsonNode> page = List.of(block("own-top", "oben"), block("scope", "a"), block("own-law", "Gesetz"), block("barrier-0-h", "Alt"),
                block("barrier-0", "alt"), block("feedback", "f"));
        // the old barrier is gone, two new ones came
        final List<JsonNode> made = List.of(block("scope", "a"), block("barrier-0-h", "Neu"), block("barrier-0", "neu"), block("barrier-1-h", "Zwei"),
                block("barrier-1", "zwei"), block("feedback", "f"));
        final StatementMerge.Result result = StatementMerge.merge(page, made, before);
        assertThat(ids(result)).containsExactly("own-top", "scope", "own-law", "barrier-0-h", "barrier-0", "barrier-1-h", "barrier-1", "feedback");
        assertThat(text(result, "barrier-0")).isEqualTo("neu");
    }

    @Test
    void whatThePeopleDeletedStaysDeleted() {
        final List<JsonNode> before = List.of(block("scope", "a"), block("other-forms", "Leichte Sprache"), block("feedback", "f"));
        final List<JsonNode> page = List.of(block("scope", "a"), block("feedback", "f"));
        final StatementMerge.Result result = StatementMerge.merge(page, before, before);
        assertThat(ids(result)).containsExactly("scope", "feedback");
    }

    @Test
    void aBlockOfCayuNotNeededAnyMoreGoesUnlessSomeoneChangedIt() {
        final List<JsonNode> before = List.of(block("scope", "a"), block("barrier-0", "alt"), block("barrier-1", "auch alt"));
        final List<JsonNode> page = List.of(block("scope", "a"), block("barrier-0", "alt"), block("barrier-1", "von uns ergänzt"));
        final List<JsonNode> made = List.of(block("scope", "a"));
        final StatementMerge.Result result = StatementMerge.merge(page, made, before);
        assertThat(ids(result)).containsExactly("scope", "barrier-1");
        assertThat(result.keptChanged()).containsExactly("barrier-1");
    }

    @Test
    void withoutWhatWasMadeBeforeNothingOfThePeopleGoes() {
        // a statement saved before CaYu kept what it made: every block it does not make now stays — but old barriers
        final List<JsonNode> page = List.of(block("statement-scope", "geändert"), block("statement-enforcement", "Schlichtungsstelle"),
                block("statement-barrier-3", "alt"), block("statement-barrier-3-h", "Alt"));
        final List<JsonNode> made = List.of(block("statement-scope", "neu"), block("statement-barrier-0", "neu"));
        final StatementMerge.Result result = StatementMerge.merge(page, made, null);
        assertThat(ids(result)).containsExactly("statement-scope", "statement-enforcement", "statement-barrier-0");
        assertThat(text(result, "statement-scope")).isEqualTo("neu");
    }
}
