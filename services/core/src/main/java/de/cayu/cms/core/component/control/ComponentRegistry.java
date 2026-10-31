package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * All known components, loaded at startup from {@code components/index.json} + {@code components/<type>.json}.
 * Broken schemas stop the start — better than wrong pages later.
 */
@Startup
@ApplicationScoped
public class ComponentRegistry {

    private static final String DIRECTORY = "components/";
    private final Map<String, ComponentSchema> components = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        final ObjectMapper mapper = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        final List<String> types = this.read(mapper, DIRECTORY + "index.json", new TypeReference<>() {
        });
        for (final String type : types) {
            final ComponentSchema schema = this.read(mapper, DIRECTORY + type + ".json", new TypeReference<>() {
            });
            if (!type.equals(schema.type())) {
                throw new IllegalStateException("component " + type + ": type in file is " + schema.type());
            }
            schema.fields().forEach((name, field) -> this.check(type, name, field));
            schema.options().forEach((name, field) -> this.check(type, name, field));
            this.components.put(type, schema);
        }
        Log.infof("%d components loaded: %s", this.components.size(), this.components.keySet());
    }

    public Optional<ComponentSchema> find(final String type) {
        return Optional.ofNullable(this.components.get(type));
    }

    public Collection<ComponentSchema> all() {
        return this.components.values();
    }

    private void check(final String type, final String name, final FieldSchema field) {
        final String where = "component " + type + ", field " + name;
        if (field.kind() == null) {
            throw new IllegalStateException(where + ": kind missing");
        }
        if (field.kind() == FieldKind.CHOICE && (field.choices() == null || field.choices().isEmpty())) {
            throw new IllegalStateException(where + ": choice without choices");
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
            field.fields().forEach((child, childField) -> this.check(type, name + "." + child, childField));
        }
    }

    private <T> T read(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return mapper.readValue(in, type);
        } catch (final IOException exception) {
            throw new UncheckedIOException("cannot read " + resource, exception);
        }
    }
}
