package de.cayu.cms.core.template.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.component.control.ComponentRegistry;
import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Templates that come with CaYu CMS: {@code page-templates/index.json} + {@code page-templates/<id>.json}, each
 * {@code {"blocks": [...]}} with sample texts in German and English. Names and descriptions live in the admin's
 * language files. A template with an unknown component stops the start.
 */
@Startup
@ApplicationScoped
public class BuiltInTemplates {

    private static final String DIRECTORY = "page-templates/";

    @Inject
    ComponentRegistry componentRegistry;

    private final Map<String, JsonNode> templates = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        final ObjectMapper mapper = new ObjectMapper();
        for (final String id : this.read(mapper, DIRECTORY + "index.json", new TypeReference<java.util.List<String>>() {
        })) {
            final JsonNode content = this.read(mapper, DIRECTORY + id + ".json", new TypeReference<>() {
            });
            for (final JsonNode block : content.path("blocks")) {
                if (this.componentRegistry.find(block.path("type").asText()).isEmpty()) {
                    throw new IllegalStateException("page template " + id + ": unknown component " + block.path("type"));
                }
            }
            this.templates.put(id, content);
        }
        Log.infof("%d page templates loaded: %s", this.templates.size(), this.templates.keySet());
    }

    public Map<String, JsonNode> all() {
        return this.templates;
    }

    public Optional<JsonNode> find(final String id) {
        return Optional.ofNullable(this.templates.get(id));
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
