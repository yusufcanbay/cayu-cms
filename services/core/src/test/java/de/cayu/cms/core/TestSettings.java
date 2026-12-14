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
