package de.cayu.cms.core;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Writes site settings for tests (insert or overwrite). All test classes share one database, so every class
 * that depends on settings sets them itself.
 */
public final class TestSettings {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    /** German (default) + English, Leichte Sprache for German, site name "Praxis Muster". */
    public static final String SITE = """
            {"name": "Praxis Muster", "defaultLanguage": "de", "languages": ["de", "en"], "easyLanguages": ["de"]}""";

    private TestSettings() {
    }

    public static void siteWithLanguages() {
        put("site", SITE);
    }

    /** The setting gone, as on a website that never had it. */
    public static void remove(final String key) {
        try {
            VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                    .flatMap(session -> session.find(SiteSetting.class, key)
                            .flatMap(existing -> existing == null ? Uni.createFrom().voidItem() : session.remove(existing)))));
        } catch (final Throwable exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The setting as JSON text, null when there is none. */
    public static String get(final String key) {
        try {
            final SiteSetting found = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession()
                    .flatMap(session -> session.find(SiteSetting.class, key))));
            return found == null ? null : MAPPER.writeValueAsString(found.getValue());
        } catch (final Throwable exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The setting with this value while the check runs, then as it was. */
    public static void whileSet(final String key, final String json, final Runnable check) {
        final String before = get(key);
        put(key, json);
        try {
            check.run();
        } finally {
            if (before == null) {
                remove(key);
            } else {
                put(key, before);
            }
        }
    }

    public static void put(final String key, final String json) {
        try {
            final JsonNode value = MAPPER.readTree(json);
            VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                    .flatMap(session -> session.find(SiteSetting.class, key)
                            .flatMap(existing -> {
                                if (existing != null) {
                                    existing.setValue(value);
                                    return Uni.createFrom().item(existing);
                                }
                                final SiteSetting setting = new SiteSetting();
                                setting.setKey(key);
                                setting.setValue(value);
                                return session.persist(setting).replaceWith(setting);
                            }))));
        } catch (final Throwable exception) {
            throw new IllegalStateException(exception);
        }
    }
}
