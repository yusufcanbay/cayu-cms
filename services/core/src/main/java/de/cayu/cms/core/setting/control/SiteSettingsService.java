package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Typed access to the site settings. Setting {@code site}:
 * {@code {"name": "...", "defaultLanguage": "de", "languages": ["de", "en"], "easyLanguages": ["de"]}}.
 * Without the setting the site is German only, without easy language.
 */
@ApplicationScoped
public class SiteSettingsService {

    public static final String SITE = "site";
    public static final String HOME_PAGE = "homePage";
    private static final String FALLBACK_LANGUAGE = "de";

    @Inject
    SiteSettingRepository siteSettingRepository;

    public Uni<SiteLanguages> languages() {
        return this.siteSettingRepository.findById(SITE).map(this::toLanguages);
    }

    public Uni<SiteSetting> find(final String key) {
        return this.siteSettingRepository.findById(key);
    }

    public SiteLanguages toLanguages(final SiteSetting site) {
        final JsonNode value = site != null ? site.getValue() : null;
        final String defaultLanguage = this.language(value != null ? value.get("defaultLanguage") : null, FALLBACK_LANGUAGE);
        final Set<String> languages = new LinkedHashSet<>();
        languages.add(defaultLanguage);
        languages.addAll(this.languageList(value != null ? value.get("languages") : null));
        final Set<String> easy = new LinkedHashSet<>(this.languageList(value != null ? value.get("easyLanguages") : null));
        easy.retainAll(languages);
        return new SiteLanguages(defaultLanguage, List.copyOf(languages), Set.copyOf(easy));
    }

    private List<String> languageList(final JsonNode node) {
        final List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (final JsonNode entry : node) {
                final String language = this.language(entry, null);
                if (language != null) {
                    result.add(language);
                }
            }
        }
        return result;
    }

    private String language(final JsonNode node, final String fallback) {
        if (node == null || !node.isTextual() || !node.asText().matches(Languages.LANGUAGE_PATTERN)) {
            return fallback;
        }
        return node.asText();
    }
}
