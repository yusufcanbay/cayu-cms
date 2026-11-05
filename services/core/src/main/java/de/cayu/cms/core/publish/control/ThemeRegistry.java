package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    @Inject
    ObjectMapper objectMapper;

    private final Map<String, String> themes = new LinkedHashMap<>();

    /** theme.json: its id (the name of its folder), the theme it builds on (none for klar), the components it has templates for. */
    record ThemeFile(String id, String base, List<String> components) {
    }

    @PostConstruct
    void load() {
        for (final String id : Resources.readJson(this.objectMapper, DIRECTORY + "index.json", new TypeReference<List<String>>() {
        })) {
            // a field the file has that ThemeFile does not know ("bsae") fails here, instead of a theme silently without its base
            final ThemeFile theme = Resources.readStrict(this.objectMapper, DIRECTORY + id + "/theme.json", new TypeReference<>() {
            });
            if (!id.equals(theme.id())) {
                throw new IllegalStateException("theme " + id + ": theme.json says id " + theme.id());
            }
            this.themes.put(id, theme.base());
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
}
