package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The number of a block among those with a page or file of their own: the page and its link must count alike. */
class NumberedBlocksTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** The first and the last are equal in every value — still two blocks, each with a page of its own. */
    private static final String BLOCKS = """
            [{"type": "events", "data": {"source": "calendar", "archive": true}},
             {"type": "text", "data": {"source": "calendar", "archive": true}},
             {"type": "events", "data": {"source": "calendar"}},
             {"type": "events"},
             {"type": "events", "data": {"source": "calendar", "archive": true}}]""";

    @Test
    void onlyTheWantedBlocksCountInTheirOrder() {
        final JsonNode blocks = JSON.readTree(BLOCKS);
        final int last = blocks.size() - 1;

        final List<NumberedBlocks.Numbered> numbered = NumberedBlocks.of(blocks, ArchivePages::wanted);

        assertThat(numbered).extracting(NumberedBlocks.Numbered::number).containsExactly(1, 2);
        assertThat(numbered.getFirst().block()).isSameAs(blocks.get(0));
        assertThat(numbered.getLast().block()).isSameAs(blocks.get(last));
        assertThat(NumberedBlocks.numberOf(blocks, blocks.get(0), ArchivePages::wanted)).isEqualTo(1);
        assertThat(NumberedBlocks.numberOf(blocks, blocks.get(last), ArchivePages::wanted)).isEqualTo(2);
        assertThat(NumberedBlocks.numberOf(blocks, blocks.get(1), ArchivePages::wanted)).isEqualTo(NumberedBlocks.NONE);
    }
}
