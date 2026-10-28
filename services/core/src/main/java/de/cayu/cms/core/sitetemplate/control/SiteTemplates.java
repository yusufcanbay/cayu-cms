package de.cayu.cms.core.sitetemplate.control;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Whole websites to start from (a practice, a craft business, a club …): {@code site-templates/index.json} + per template
 * {@code site-templates/<key>/site.json} with pages, menu, forms, design and the photos beside it. Texts in German with
 * {@code [[…]]} where something of one's own belongs. Names and descriptions live in the admin's language files. A
 * template with an unknown component or a missing photo stops the start.
 */
@Startup
@ApplicationScoped
public class SiteTemplates {

    static final String DIRECTORY = "site-templates/";

    @Inject
    ComponentRegistry componentRegistry;

    private final Map<String, JsonNode> templates = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        final ObjectMapper mapper = new ObjectMapper();
        final List<String> keys = this.read(mapper, DIRECTORY + "index.json", new TypeReference<>() {
        });
        for (final String key : keys) {
            final JsonNode template = this.read(mapper, DIRECTORY + key + "/site.json", new TypeReference<JsonNode>() {
            });
            for (final JsonNode page : template.path("pages")) {
                for (final JsonNode block : page.path("blocks")) {
                    if (this.componentRegistry.find(block.path("type").asText()).isEmpty()) {
                        throw new IllegalStateException("site template " + key + ": unknown component " + block.path("type"));
                    }
                }
            }
            for (final JsonNode photo : template.path("media")) {
                this.bytes(key, photo.path("file").asText());
            }
            this.templates.put(key, template);
        }
        Log.infof("%d site templates loaded: %s", this.templates.size(), this.templates.keySet());
    }

    public Map<String, JsonNode> all() {
        return this.templates;
    }

    public Optional<JsonNode> find(final String key) {
        return Optional.ofNullable(this.templates.get(key));
    }

    /** A photo of a template (only names from its site.json — never a path from outside). */
    public byte[] bytes(final String key, final String file) {
        if (!file.matches("^[a-z0-9-]+\\.(jpg|jpeg|png|webp)$")) {
            throw new IllegalStateException("site template " + key + ": bad file name " + file);
        }
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(DIRECTORY + key + "/" + file)) {
            if (in == null) {
                throw new IllegalStateException("site template " + key + ": missing " + file);
            }
            return in.readAllBytes();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private <T> T read(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return mapper.readValue(in, type);
        } catch (final IOException e) {
            throw new UncheckedIOException("cannot read " + resource, e);
        }
    }
}
