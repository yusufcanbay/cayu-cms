package de.cayu.cms.core.component.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;

import de.cayu.cms.core.common.Resources;

/**
 * All known components, loaded at startup from {@code components/index.json} + {@code components/<type>.json}.
 * Broken schemas stop the start — better than wrong pages later.
 */
@Startup
@ApplicationScoped
public class ComponentRegistry {

    private static final String DIRECTORY = "components/";
    /** The components of the footer (ticket #45), in a folder of their own. */
    private static final String FOOTER_DIRECTORY = DIRECTORY + "footer/";
    @Inject
    ObjectMapper objectMapper;

    private final Map<String, ComponentSchema> components = new LinkedHashMap<>();
    private final Map<String, ComponentSchema> footerComponents = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        this.loadInto(DIRECTORY, ComponentSchema.PAGE, this.components);
        this.loadInto(FOOTER_DIRECTORY, ComponentSchema.FOOTER, this.footerComponents);
        Log.infof("%d components loaded: %s, %d for the footer", this.components.size(), this.components.keySet(), this.footerComponents.size());
    }

    private void loadInto(final String directory, final String place, final Map<String, ComponentSchema> into) {
        for (final String type : Resources.readIndex(this.objectMapper, directory)) {
            final ComponentSchema schema = Resources.readStrict(this.objectMapper, directory + type + ".json", new TypeReference<>() {
            });
            if (!type.equals(schema.type())) {
                throw new IllegalStateException("component " + type + ": type in file is " + schema.type());
            }
            if (!place.equals(schema.place())) {
                throw new IllegalStateException("component " + type + ": place in file is " + schema.place() + ", its folder is for " + place);
            }
            check(type, schema.fields());
            check(type, schema.options());
            into.put(type, schema);
        }
    }

    /** A component of a page — never one of the footer. */
    public Optional<ComponentSchema> find(final String type) {
        return Optional.ofNullable(this.components.get(type));
    }

    /** A component of the footer — never one of a page. */
    public Optional<ComponentSchema> findInFooter(final String type) {
        return Optional.ofNullable(this.footerComponents.get(type));
    }

    /** The components of the footer (ticket #45), in their order. */
    public Collection<ComponentSchema> allOfFooter() {
        return this.footerComponents.values();
    }

    public Collection<ComponentSchema> all() {
        return this.components.values();
    }

    /** The fields of one level checked — also those of an extension (ExtensionBlocks), which come from another program. */
    public static void check(final String type, final Map<String, FieldSchema> fields) {
        fields.forEach((name, field) -> {
            check(type, name, field);
            if (field.when() != null && (!fields.containsKey(field.when().field()) || field.when().field().equals(name) || field.when().is() == null)) {
                throw new IllegalStateException("component " + type + ", field " + name + ": when names no other field of its level");
            }
        });
    }

    private static void check(final String type, final String name, final FieldSchema field) {
        final String where = "component " + type + ", field " + name;
        if (field.kind() == null) {
            throw new IllegalStateException(where + ": kind missing");
        }
        if (field.kind() == FieldKind.CHOICE && (field.choices() == null || field.choices().isEmpty())) {
            throw new IllegalStateException(where + ": choice without choices");
        }
        if (field.choices() != null && field.choices().stream().anyMatch(choice -> choice.isObject() && !labelled(choice))) {
            throw new IllegalStateException(where + ": a choice as object needs a value and a label per language");
        }
        if (field.searchable() && field.kind() != FieldKind.CHOICE) {
            throw new IllegalStateException(where + ": searchable only for choice");
        }
        if (field.accept() != null && field.kind() != FieldKind.MEDIA) {
            throw new IllegalStateException(where + ": accept only for media");
        }
        if (field.kind() == FieldKind.LIST) {
            if (field.fields() == null || field.fields().isEmpty()) {
                throw new IllegalStateException(where + ": list without fields");
            }
            if (field.translatable()) {
                throw new IllegalStateException(where + ": a list itself cannot be translatable, its fields can");
            }
            check(type + "." + name, field.fields());
        }
    }

    /** {@code {"value": …, "label": {"de": "…", …}}}: a plain value and a text per language. */
    private static boolean labelled(final JsonNode choice) {
        final JsonNode value = choice.get(FieldSchema.CHOICE_VALUE);
        final JsonNode label = choice.get(FieldSchema.CHOICE_LABEL);
        if (value == null || !value.isValueNode() || value.isNull() || label == null || !label.isObject() || label.isEmpty()) {
            return false;
        }
        return label.valueStream().allMatch(JsonNode::isString);
    }
}
