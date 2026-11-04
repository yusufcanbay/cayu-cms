package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.cayu.cms.core.content.control.BlockJson;

/**
 * Brings the statement page up to date without taking away what the people of the website did on it: CaYu makes its
 * blocks anew ({@code made}), and compares with the page ({@code page}) and with what it made last time
 * ({@code before}, null for a statement saved before this was kept):
 * <ul>
 *     <li>a block of CaYu nobody touched: the new one</li>
 *     <li>a block of CaYu someone changed (e.g. the law and the complaints body of a public body): theirs stays</li>
 *     <li>a block of CaYu someone deleted: stays deleted</li>
 *     <li>a block someone added: stays, after the block it followed</li>
 *     <li>a block of CaYu that is not needed any more (a barrier that is gone): goes — unless someone changed it</li>
 * </ul>
 */
final class StatementMerge {

    private StatementMerge() {
    }

    /** The blocks of the page after the update, and the ids of the blocks of CaYu kept as someone changed them. */
    record Result(List<JsonNode> blocks, List<String> keptChanged) {
    }

    static Result merge(final List<JsonNode> page, final List<JsonNode> made, final List<JsonNode> before) {
        final Map<String, JsonNode> onPage = byId(page);
        final Map<String, JsonNode> madeBefore = before == null ? null : byId(before);
        final List<String> keptChanged = new ArrayList<>();
        final List<JsonNode> result = new ArrayList<>();
        for (final JsonNode block : made) {
            final String id = id(block);
            final JsonNode current = onPage.get(id);
            final JsonNode last = madeBefore == null ? null : madeBefore.get(id);
            if (current == null && last != null) {
                // made before and deleted on the page since: deleted on purpose
                continue;
            }
            if (current != null && last != null && !current.equals(last)) {
                keptChanged.add(id);
                result.add(current);
                continue;
            }
            result.add(block);
        }
        final Map<String, JsonNode> madeNow = byId(made);
        JsonNode anchor = null;
        for (final JsonNode block : page) {
            final String id = id(block);
            if (madeNow.containsKey(id)) {
                anchor = block;
                continue;
            }
            if (isOwn(id, block, madeBefore)) {
                if (madeBefore != null && madeBefore.containsKey(id)) {
                    keptChanged.add(id);
                }
                final int at = anchor == null ? 0 : position(result, id(anchor)) + 1;
                result.add(at, block);
                anchor = block;
            }
        }
        return new Result(result, keptChanged);
    }

    /**
     * Whether a block on the page that CaYu does not make now stays: one someone added — or one of CaYu someone changed.
     * Without what was made before, every such block counts as added (nothing of the people may go), except the
     * barriers: CaYu makes them and they come and go with the check.
     */
    private static boolean isOwn(final String id, final JsonNode block, final Map<String, JsonNode> madeBefore) {
        if (madeBefore == null) {
            return !isBarrier(id);
        }
        final JsonNode last = madeBefore.get(id);
        return last == null || !last.equals(block);
    }

    /** {@code statement-barrier-0}, {@code statement-barrier-0-h} … — made by CaYu for each barrier found or named. */
    private static boolean isBarrier(final String id) {
        final String prefix = StatementService.ID_PREFIX + StatementService.BARRIER;
        if (!id.startsWith(prefix)) {
            return false;
        }
        final String rest = id.substring(prefix.length());
        final String number = rest.endsWith("-h") ? rest.substring(0, rest.length() - 2) : rest;
        return !number.isEmpty() && number.chars().allMatch(Character::isDigit);
    }

    /** Where the block of that id is in the result — its own blocks follow it. */
    private static int position(final List<JsonNode> blocks, final String id) {
        for (int index = blocks.size() - 1; index >= 0; index--) {
            if (id(blocks.get(index)).equals(id)) {
                return index;
            }
        }
        return -1;
    }

    private static Map<String, JsonNode> byId(final List<JsonNode> blocks) {
        final Map<String, JsonNode> found = new LinkedHashMap<>();
        blocks.forEach(block -> found.put(id(block), block));
        return found;
    }

    private static String id(final JsonNode block) {
        return block.path(BlockJson.ID).asText();
    }
}
