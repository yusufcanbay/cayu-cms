package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.IntNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Stored content must follow every change of the components. {@code component-snapshot.json} holds the components as
 * they were last time; a component or field that is gone or takes other values needs a step in {@link ContentSteps#STEPS}
 * — this test says which one. New components, fields and choices need none: the test writes them into the snapshot
 * (commit it with the change).
 */
class ComponentCompatibilityTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/component-snapshot.json");
    private static final String DATA_HEADING = "data.heading";
    private static final String DATA_TEXT = "data.text";
    private static final String DATA_TITLE = "data.title";
    private static final String DATA_ITEMS = "data.items";
    private static final String DATA_ITEMS_TITLE = "data.items.title";
    private static final String HERO = "hero";
    private static final String BANNER = "banner";
    private static final String TEXT = "text";
    private static final String LIST = "list";
    private static final String CHOICE = "choice";
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    /** What of a field stored content depends on — not limits like maxLength, which only apply when saving again. */
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    record FieldShape(String kind, boolean translatable, List<JsonNode> choices, String accept) {

        /** A field whose change a {@link ContentStep.ConvertField} took care of — whatever it is now is fine. */
        static final FieldShape CONVERTED = new FieldShape(null, false, null, null);

        static FieldShape of(final FieldSchema field) {
            final String accept = field.kind() == FieldKind.MEDIA ? field.mediaKind().json() : null;
            return new FieldShape(field.kind().json(), field.translatable(), field.choices(), accept);
        }

        /** What of this field old content would no longer fit in {@code now}, or null. */
        String breakingChange(final FieldShape now) {
            if (this.kind == null) {
                return null;
            }
            if (!this.kind.equals(now.kind)) {
                return "kind " + this.kind + " → " + now.kind;
            }
            if (this.translatable != now.translatable) {
                return now.translatable ? "now translatable" : "no longer translatable";
            }
            if (!Objects.equals(this.accept, now.accept)) {
                return "accepts " + this.accept + " → " + now.accept;
            }
            if (this.choices != null) {
                final List<JsonNode> gone = this.choices.stream().filter(choice -> now.choices == null || !now.choices.contains(choice)).toList();
                if (!gone.isEmpty()) {
                    return "choices gone: " + gone;
                }
            }
            return null;
        }
    }

    /** Components by type, each with its fields by path ({@code data.heading}, {@code data.items.title}, {@code options.background}). */
    record Snapshot(int version, Map<String, Map<String, FieldShape>> components) {
    }

    @Test
    void storedContentCanFollowTheComponents() throws IOException {
        final ComponentRegistry registry = new ComponentRegistry();
        registry.load();
        final Map<String, Map<String, FieldShape>> current = shapes(registry);
        final Snapshot now = new Snapshot(ContentSteps.VERSION, current);
        if (!Files.exists(SNAPSHOT)) {
            write(now);
            fail(SNAPSHOT + " was missing — written from the components of now. Check it, commit it and run the test again.");
        }
        final Snapshot stored = MAPPER.readValue(SNAPSHOT.toFile(), Snapshot.class);
        final List<String> problems = problems(stored, ContentSteps.STEPS, current);
        assertThat(problems).as(String.join("\n", "",
                "The components changed in a way stored content cannot follow by itself.",
                "Add the step to ContentSteps.STEPS (after the last one), adapt the templates in resources, then run the test again:", "")).isEmpty();
        if (!now.equals(stored)) {
            write(now);
        }
    }

    @Test
    void unchangedComponentsNeedNoStep() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text())));
        assertThat(problems(stored, List.of(), Map.of(HERO, Map.of(DATA_HEADING, text())))).isEmpty();
    }

    @Test
    void newComponentsFieldsAndChoicesNeedNoStep() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, choice(1, 2))));
        final Map<String, Map<String, FieldShape>> current = Map.of(HERO, Map.of(DATA_HEADING, choice(1, 2, 3), DATA_TEXT, text()),
                BANNER, Map.of(DATA_TEXT, text()));
        assertThat(problems(stored, List.of(), current)).isEmpty();
    }

    @Test
    void renamedComponentWithoutStepGetsARenameHint() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text())));
        final List<String> problems = problems(stored, List.of(), Map.of(BANNER, Map.of(DATA_HEADING, text())));
        assertThat(problems).singleElement().asString().contains("renameType(\"hero\", \"banner\")");
    }

    @Test
    void removedComponentWithoutStepGetsARemoveHint() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text())));
        final List<String> problems = problems(stored, List.of(), Map.of());
        assertThat(problems).singleElement().asString().contains("removeType(\"hero\")").doesNotContain("renameType");
    }

    @Test
    void renamedFieldWithoutStepGetsARenameHint() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text())));
        final List<String> problems = problems(stored, List.of(), Map.of(HERO, Map.of(DATA_TITLE, text())));
        assertThat(problems).singleElement().asString().contains("renameField(\"hero\", \"data.heading\", \"title\")");
    }

    @Test
    void renamedListGetsOneHintNotOnePerItemField() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_ITEMS, list(), DATA_ITEMS_TITLE, text())));
        final List<String> problems = problems(stored, List.of(), Map.of(HERO, Map.of("data.cards", list(), "data.cards.title", text())));
        assertThat(problems).singleElement().asString().contains("renameField(\"hero\", \"data.items\", \"cards\")");
    }

    @Test
    void changedValuesWithoutStepGetAConvertHint() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text(), DATA_TEXT, choice(1, 2))));
        final FieldShape translatable = new FieldShape(TEXT, true, null, null);
        final List<String> problems = problems(stored, List.of(), Map.of(HERO, Map.of(DATA_HEADING, translatable, DATA_TEXT, choice(1))));
        assertThat(problems).hasSize(2).allSatisfy(problem -> assertThat(problem).contains("convertField(\"hero\""));
        assertThat(String.join("\n", problems)).contains("now translatable").contains("choices gone: [2]");
    }

    @Test
    void stepsMakeTheChangesFit() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text(), DATA_ITEMS, list(), DATA_ITEMS_TITLE, text(),
                DATA_TEXT, text()), "old", Map.of(DATA_TEXT, text())));
        final List<ContentStep> steps = List.of(ContentSteps.renameField(HERO, DATA_ITEMS, "cards"), ContentSteps.removeField(HERO, DATA_HEADING),
                ContentSteps.convertField(HERO, DATA_TEXT, value -> value), ContentSteps.renameType(HERO, BANNER), ContentSteps.removeType("old"));
        final Map<String, Map<String, FieldShape>> current = Map.of(BANNER, Map.of("data.cards", list(), "data.cards.title", text(),
                DATA_TEXT, new FieldShape("richtext", false, null, null)));
        assertThat(problems(stored, steps, current)).isEmpty();
    }

    @Test
    void stepsAlreadyInTheSnapshotAreNotAppliedAgain() {
        final Snapshot stored = new Snapshot(2, Map.of(BANNER, Map.of(DATA_HEADING, text())));
        final List<ContentStep> steps = List.of(ContentSteps.renameType(HERO, BANNER));
        assertThat(problems(stored, steps, Map.of(BANNER, Map.of(DATA_HEADING, text())))).isEmpty();
    }

    @Test
    void stepForAnUnknownComponentOrFieldIsAProblem() {
        final Snapshot stored = new Snapshot(1, Map.of(HERO, Map.of(DATA_HEADING, text())));
        final List<ContentStep> steps = List.of(ContentSteps.renameType("heor", BANNER), ContentSteps.removeField(HERO, "data.haeding"));
        assertThat(problems(stored, steps, Map.of(HERO, Map.of(DATA_HEADING, text())))).hasSize(2)
                .anySatisfy(problem -> assertThat(problem).contains("step 1").contains("heor"))
                .anySatisfy(problem -> assertThat(problem).contains("step 2").contains("data.haeding"));
    }

    @Test
    void removedStepsAreAProblem() {
        final Snapshot stored = new Snapshot(3, Map.of());
        assertThat(problems(stored, List.of(), Map.of())).singleElement().asString().contains("version 3");
    }

    // --- the comparison ---

    static Map<String, Map<String, FieldShape>> shapes(final ComponentRegistry registry) {
        final Map<String, Map<String, FieldShape>> shapes = new LinkedHashMap<>();
        for (final ComponentSchema schema : registry.all()) {
            final Map<String, FieldShape> fields = new LinkedHashMap<>();
            addShapes(fields, "data", schema.fields());
            addShapes(fields, "options", schema.options());
            shapes.put(schema.type(), fields);
        }
        return shapes;
    }

    private static void addShapes(final Map<String, FieldShape> shapes, final String prefix, final Map<String, FieldSchema> fields) {
        fields.forEach((name, field) -> {
            final String path = prefix + "." + name;
            shapes.put(path, FieldShape.of(field));
            if (field.kind() == FieldKind.LIST) {
                addShapes(shapes, path, field.fields());
            }
        });
    }

    /** What keeps stored content from following: steps that do not fit, and changes without a step. */
    static List<String> problems(final Snapshot stored, final List<ContentStep> steps, final Map<String, Map<String, FieldShape>> current) {
        final List<String> problems = new ArrayList<>();
        if (stored.version() > steps.size() + 1) {
            problems.add("the snapshot is of version " + stored.version() + ", but there are only " + steps.size()
                    + " steps — a released step must never be removed");
            return problems;
        }
        final Map<String, Map<String, FieldShape>> before = new LinkedHashMap<>();
        stored.components().forEach((type, fields) -> before.put(type, new LinkedHashMap<>(fields)));
        for (int step = stored.version(); step <= steps.size(); step++) {
            final String problem = applyStep(before, steps.get(step - 1));
            if (problem != null) {
                problems.add("step " + step + " (" + steps.get(step - 1) + "): " + problem);
            }
        }
        before.forEach((type, fields) -> compare(type, fields, before, current, problems));
        return problems;
    }

    /** Applies a step to the snapshot; what does not fit, or null. */
    private static String applyStep(final Map<String, Map<String, FieldShape>> components, final ContentStep step) {
        return switch (step) {
            case ContentStep.RenameType rename -> {
                if (!components.containsKey(rename.from())) {
                    yield "no component \"" + rename.from() + "\"";
                }
                components.put(rename.to(), components.remove(rename.from()));
                yield null;
            }
            case ContentStep.RemoveType remove -> components.remove(remove.type()) == null ? "no component \"" + remove.type() + "\"" : null;
            case ContentStep.RenameField rename -> moveField(components, rename.type(), rename.path(), parent(rename.path()) + "." + rename.to());
            case ContentStep.RemoveField remove -> moveField(components, remove.type(), remove.path(), null);
            case ContentStep.ConvertField convert -> {
                final Map<String, FieldShape> fields = components.get(convert.type());
                if (fields == null || !fields.containsKey(convert.path())) {
                    yield "no field \"" + convert.path() + "\" in component \"" + convert.type() + "\"";
                }
                fields.put(convert.path(), FieldShape.CONVERTED);
                yield null;
            }
        };
    }

    /** Moves a field and the fields of its items to {@code to}, or removes them if {@code to} is null. */
    private static String moveField(final Map<String, Map<String, FieldShape>> components, final String type, final String path, final String to) {
        final Map<String, FieldShape> fields = components.get(type);
        if (fields == null || !fields.containsKey(path)) {
            return "no field \"" + path + "\" in component \"" + type + "\"";
        }
        final Map<String, FieldShape> moved = new LinkedHashMap<>();
        fields.forEach((name, shape) -> {
            if (name.equals(path) || name.startsWith(path + ".")) {
                if (to != null) {
                    moved.put(to + name.substring(path.length()), shape);
                }
            } else {
                moved.put(name, shape);
            }
        });
        fields.clear();
        fields.putAll(moved);
        return null;
    }

    private static void compare(final String type, final Map<String, FieldShape> before, final Map<String, Map<String, FieldShape>> all,
                                final Map<String, Map<String, FieldShape>> current, final List<String> problems) {
        final Map<String, FieldShape> now = current.get(type);
        if (now == null) {
            final List<String> renamed = current.keySet().stream()
                    .filter(candidate -> !all.containsKey(candidate) && current.get(candidate).keySet().equals(before.keySet())).toList();
            problems.add("component \"" + type + "\" is gone — "
                    + (renamed.size() == 1 ? "renamed? → renameType(\"" + type + "\", \"" + renamed.getFirst() + "\"), " : "")
                    + "removed on purpose? → removeType(\"" + type + "\")");
            return;
        }
        before.forEach((path, shape) -> {
            final boolean parentGone = before.containsKey(parent(path)) && !now.containsKey(parent(path));
            if (parentGone) {
                // the hint for the list says it all
                return;
            }
            if (!now.containsKey(path)) {
                final List<String> renamed = now.entrySet().stream()
                        .filter(entry -> !before.containsKey(entry.getKey()) && parent(entry.getKey()).equals(parent(path))
                                && shape.breakingChange(entry.getValue()) == null)
                        .map(entry -> entry.getKey().substring(parent(path).length() + 1)).toList();
                problems.add("component \"" + type + "\": field \"" + path + "\" is gone — "
                        + (renamed.size() == 1 ? "renamed? → renameField(\"" + type + "\", \"" + path + "\", \"" + renamed.getFirst() + "\"), " : "")
                        + "removed on purpose? → removeField(\"" + type + "\", \"" + path + "\")");
                return;
            }
            final String change = shape.breakingChange(now.get(path));
            if (change != null) {
                problems.add("component \"" + type + "\": field \"" + path + "\" changed (" + change + ") — old values need "
                        + "convertField(\"" + type + "\", \"" + path + "\", value -> …), or give the field a new name and add renameField / removeField");
            }
        });
    }

    private static String parent(final String path) {
        return path.substring(0, path.lastIndexOf('.'));
    }

    private static void write(final Snapshot snapshot) {
        try {
            MAPPER.writeValue(SNAPSHOT.toFile(), snapshot);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static FieldShape text() {
        return new FieldShape(TEXT, false, null, null);
    }

    private static FieldShape list() {
        return new FieldShape(LIST, false, null, null);
    }

    private static FieldShape choice(final int... values) {
        final List<JsonNode> choices = new ArrayList<>();
        for (final int value : values) {
            choices.add(IntNode.valueOf(value));
        }
        return new FieldShape(CHOICE, false, choices, null);
    }
}
