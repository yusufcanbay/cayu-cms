package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The themes that come with CaYu ({@code services/themes/index.json}). A theme may build on another one
 * ({@code "base"} in its {@code theme.json}): it then brings only what differs — its stylesheet, which is added to the
 * base's, and templates it wants to change; every other template comes from the base. One level only, so a theme
 * stays easy to follow. A broken list stops the start.
 */
@Startup
@ApplicationScoped
public class ThemeRegistry {

    public static final String DEFAULT_THEME = "klar";
    private static final String DIRECTORY = "themes/";

    /** id → base theme (null: a theme of its own) */
    private final Map<String, String> themes = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        final ObjectMapper mapper = new ObjectMapper();
        for (final String id : read(mapper, DIRECTORY + "index.json", new TypeReference<List<String>>() {
        })) {
            final JsonNode theme = read(mapper, DIRECTORY + id + "/theme.json", new TypeReference<>() {
            });
            this.themes.put(id, theme.hasNonNull("base") ? theme.get("base").asText() : null);
        }
        this.themes.forEach((id, base) -> {
            if (base != null && (!this.themes.containsKey(base) || this.themes.get(base) != null)) {
                throw new IllegalStateException("theme " + id + ": base " + base + " is missing or builds on another theme");
            }
        });
        if (!this.themes.containsKey(DEFAULT_THEME)) {
            throw new IllegalStateException("default theme " + DEFAULT_THEME + " is missing");
        }
        Log.infof("themes: %s", this.themes.keySet());
    }

    public List<String> ids() {
        return List.copyOf(this.themes.keySet());
    }

    public boolean exists(final String id) {
        return id != null && this.themes.containsKey(id);
    }

    public Optional<String> base(final String id) {
        return Optional.ofNullable(this.themes.get(id));
    }

    private static <T> T read(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException(resource + " missing");
            }
            return mapper.readValue(in, type);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
