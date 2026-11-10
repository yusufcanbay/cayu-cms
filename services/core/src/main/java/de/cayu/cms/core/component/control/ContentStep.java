package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

import de.cayu.cms.core.content.control.BlockJson;

/**
 * One change of a component that stored content has to follow (see {@link ContentSteps}). A field is named by its path
 * in the block: {@code "data.heading"}, {@code "options.background"}, a field of a list item {@code "data.items.title"}.
 */
public sealed interface ContentStep {

    /** Changes the blocks of one page in place; {@code context}: where the website keeps what moves out of the blocks. */
    void apply(ArrayNode blocks, ContentContext context);

    /** The component {@code from} is now called {@code to}. */
    record RenameType(String from, String to) implements ContentStep {

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            for (final JsonNode block : blocks) {
                if (this.from.equals(block.path(BlockJson.TYPE).asText())) {
                    ((ObjectNode) block).put(BlockJson.TYPE, this.to);
                }
            }
        }
    }

    /** The component is gone — its blocks go too. */
    record RemoveType(String type) implements ContentStep {

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            for (int i = blocks.size() - 1; i >= 0; i--) {
                if (this.type.equals(blocks.get(i).path(BlockJson.TYPE).asText())) {
                    blocks.remove(i);
                }
            }
        }
    }

    /** The field at {@code path} is now called {@code to} — same place, same value. */
    record RenameField(String type, String path, String to) implements ContentStep {

        public RenameField {
            ContentStep.names(path);
        }

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            ContentStep.forEachHolder(blocks, this.type, this.path, this::rename);
        }

        private void rename(final ObjectNode holder, final String name) {
            if (holder.has(name)) {
                final JsonNode value = holder.remove(name);
                holder.set(this.to, value);
            }
        }
    }

    /** The field is gone — its values go too. */
    record RemoveField(String type, String path) implements ContentStep {

        public RemoveField {
            ContentStep.names(path);
        }

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            ContentStep.forEachHolder(blocks, this.type, this.path, ObjectNode::remove);
        }
    }

    /**
     * The field keeps its name but takes other values (other kind, a choice less, translatable or not): {@code converter}
     * turns an old value into a new one; {@code null} removes the value.
     */
    record ConvertField(String type, String path, UnaryOperator<JsonNode> converter) implements ContentStep {

        public ConvertField {
            ContentStep.names(path);
        }

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            ContentStep.forEachHolder(blocks, this.type, this.path, this::convert);
        }

        private void convert(final ObjectNode holder, final String name) {
            if (!holder.has(name)) {
                return;
            }
            final JsonNode converted = this.converter.apply(holder.get(name));
            if (converted == null || converted.isMissingNode()) {
                holder.remove(name);
            } else {
                holder.set(name, converted);
            }
        }
    }

    /**
     * The fields {@code fields} of the blocks of {@code type} are now one of the website's addresses: their values go there (an address with the same
     * values is used again) and the block names it in {@code to}. A block with all of them empty names none — it shows the main address.
     */
    record MoveToAddress(String type, List<String> fields, String to) implements ContentStep {

        public MoveToAddress {
            fields = List.copyOf(fields);
        }

        @Override
        public void apply(final ArrayNode blocks, final ContentContext context) {
            for (final JsonNode block : blocks) {
                if (this.type.equals(block.path(BlockJson.TYPE).asText()) && block.path(BlockJson.DATA) instanceof ObjectNode data) {
                    this.move(data, context);
                }
            }
        }

        private void move(final ObjectNode data, final ContentContext context) {
            final ObjectNode values = data.objectNode();
            for (final String field : this.fields) {
                final JsonNode value = data.remove(field);
                if (value != null && value.isTextual() && !value.asText().isBlank()) {
                    values.put(field, value.asText().strip());
                }
            }
            if (values.isEmpty()) {
                return;
            }
            final String address = context.address(values);
            if (address != null) {
                data.put(this.to, address);
            }
        }
    }

    /** The names of a path; it starts with "data" or "options" and has at least one field. */
    static List<String> names(final String path) {
        // splits at each dot: "data.items.title" ✓ → data, items, title; "data" ✗ (no field)
        final List<String> names = List.of(path.split("\\."));
        final boolean known = names.getFirst().equals(BlockJson.DATA) || names.getFirst().equals(BlockJson.OPTIONS);
        if (!known || names.size() < 2 || names.contains("")) {
            throw new IllegalArgumentException("field path must be data.<field> or options.<field>: " + path);
        }
        return names;
    }

    /**
     * Calls {@code action} with each object that holds the last name of {@code path} and that name, in every block of
     * {@code type} — for {@code "data.items.title"} each item of the list {@code data.items}.
     */
    private static void forEachHolder(final ArrayNode blocks, final String type, final String path, final BiConsumer<ObjectNode, String> action) {
        final List<String> names = names(path);
        for (final JsonNode block : blocks) {
            if (type.equals(block.path(BlockJson.TYPE).asText())) {
                visit(block, names, action);
            }
        }
    }

    private static void visit(final JsonNode node, final List<String> names, final BiConsumer<ObjectNode, String> action) {
        if (node instanceof ArrayNode items) {
            for (final JsonNode item : items) {
                visit(item, names, action);
            }
            return;
        }
        if (!(node instanceof ObjectNode holder)) {
            return;
        }
        if (names.size() == 1) {
            action.accept(holder, names.getFirst());
            return;
        }
        final JsonNode next = holder.path(names.getFirst());
        final List<String> rest = names.subList(1, names.size());
        visit(next, rest, action);
    }
}
