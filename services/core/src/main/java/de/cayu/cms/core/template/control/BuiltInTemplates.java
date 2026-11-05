package de.cayu.cms.core.template.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;

import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.content.control.BlockJson;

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

    @Inject
    ObjectMapper objectMapper;

    private final Map<String, JsonNode> templates = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        for (final String id : Resources.readJson(this.objectMapper, DIRECTORY + "index.json", new TypeReference<java.util.List<String>>() {
        })) {
            final JsonNode content = Resources.readJson(this.objectMapper, DIRECTORY + id + ".json", new TypeReference<>() {
            });
            for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
                if (this.componentRegistry.find(block.path(BlockJson.TYPE).asText()).isEmpty()) {
                    throw new IllegalStateException("page template " + id + ": unknown component " + block.path(BlockJson.TYPE));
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
}
