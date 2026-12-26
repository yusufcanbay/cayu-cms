package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

import de.cayu.cms.core.content.control.BlockJson;

/**
 * Some blocks have a page or file of their own (past dates, months, calendar file), told apart by the number of the block among those of the same
 * kind on its page. Counted here only, from the blocks alone: a block that cannot be shown keeps its number, so the links of the next one still
 * lead to its own page.
 */
final class NumberedBlocks {

    /** The number of a block that has none. */
    static final int NONE = 0;

    /** A block and its number on the page, from 1. */
    record Numbered(JsonNode block, int number) {
    }

    private NumberedBlocks() {
    }

    /** The blocks {@code wanted} takes (by their type and data), in the order of the page. */
    static List<Numbered> of(final JsonNode blocks, final BiPredicate<String, JsonNode> wanted) {
        final List<Numbered> numbered = new ArrayList<>();
        for (final JsonNode block : blocks) {
            if (wanted.test(block.path(BlockJson.TYPE).asString(), block.get(BlockJson.DATA))) {
                numbered.add(new Numbered(block, numbered.size() + 1));
            }
        }
        return numbered;
    }

    /** The number of this very block (two blocks may be equal in every value), {@link #NONE} when {@code wanted} does not take it. */
    static int numberOf(final JsonNode blocks, final JsonNode block, final BiPredicate<String, JsonNode> wanted) {
        for (final Numbered numbered : of(blocks, wanted)) {
            if (numbered.block() == block) {
                return numbered.number();
            }
        }
        return NONE;
    }
}
