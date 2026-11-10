package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.UnaryOperator;

import de.cayu.cms.core.content.control.BlockJson;

/**
 * The format of stored content ({@code {"blocks": [...]}}) follows the components: renaming or removing a component or
 * one of its fields, or giving a field other values, adds a step to {@link #STEPS}; content of an older version goes
 * through every step up to now. A released step is never changed or removed — only added to.
 * {@code ComponentCompatibilityTest} compares the components with the last known ones and says which step is missing.
 */
public final class ContentSteps {

    /** {@code STEPS.get(i)} turns content of version {@code i + 1} into {@code i + 2}. */
    static final List<ContentStep> STEPS = List.of(
            // 1 → 2: the contact box shows one of the website's addresses (changed once, changed everywhere) instead of its own
            moveToAddress(ContactField.BLOCK, ContactField.keys(), ContactField.ADDRESS));

    /** The version of content written by this CaYu. */
    public static final int VERSION = STEPS.size() + 1;

    private ContentSteps() {
    }

    /** {@code from} is now called {@code to}. */
    public static ContentStep renameType(final String from, final String to) {
        return new ContentStep.RenameType(from, to);
    }

    /** The component is removed, with all its blocks. */
    public static ContentStep removeType(final String type) {
        return new ContentStep.RemoveType(type);
    }

    /** The field {@code path} ({@code "data.heading"}, {@code "data.items.title"}) is now called {@code to}. */
    public static ContentStep renameField(final String type, final String path, final String to) {
        return new ContentStep.RenameField(type, path, to);
    }

    /** The field is removed, with all its values. */
    public static ContentStep removeField(final String type, final String path) {
        return new ContentStep.RemoveField(type, path);
    }

    /** The field takes other values: {@code converter} turns an old one into a new one ({@code null} removes it). */
    public static ContentStep convertField(final String type, final String path, final UnaryOperator<JsonNode> converter) {
        return new ContentStep.ConvertField(type, path, converter);
    }

    /** The fields are now one of the website's addresses, named in {@code to} (see {@link ContentStep.MoveToAddress}). */
    public static ContentStep moveToAddress(final String type, final List<String> fields, final String to) {
        return new ContentStep.MoveToAddress(type, fields, to);
    }

    /** The content in the version of now — works on a copy; what moves out of the blocks goes to {@code context}. */
    public static ObjectNode current(final JsonNode content, final int version, final ContentContext context) {
        return upgrade(content, version, STEPS, context);
    }

    /** Brings the blocks of one page (or template page) of {@code version} up to now, in place. */
    public static void applyTo(final ArrayNode blocks, final int version, final ContentContext context) {
        applyTo(blocks, version, STEPS, context);
    }

    /** Refuses a version this CaYu cannot read: none, or a newer one (update CaYu first). */
    public static void check(final int version) {
        check(version, STEPS);
    }

    static ObjectNode upgrade(final JsonNode content, final int version, final List<ContentStep> steps, final ContentContext context) {
        if (!content.isObject()) {
            throw new IllegalArgumentException("content is not an object");
        }
        final ObjectNode upgraded = content.deepCopy();
        if (upgraded.path(BlockJson.BLOCKS) instanceof ArrayNode blocks) {
            applyTo(blocks, version, steps, context);
        } else {
            check(version, steps);
        }
        return upgraded;
    }

    static void applyTo(final ArrayNode blocks, final int version, final List<ContentStep> steps, final ContentContext context) {
        check(version, steps);
        for (int step = version; step <= steps.size(); step++) {
            steps.get(step - 1).apply(blocks, context);
        }
    }

    static void check(final int version, final List<ContentStep> steps) {
        if (version < 1 || version > steps.size() + 1) {
            throw new IllegalStateException("content of version " + version + ", this CaYu reads 1 to " + (steps.size() + 1));
        }
    }
}
