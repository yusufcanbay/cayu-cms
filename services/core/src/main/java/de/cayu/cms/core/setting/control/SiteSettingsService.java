package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Typed access to the site settings. Setting {@code site}:
 * {@code {"name": "...", "defaultLanguage": "de", "languages": ["de", "en"], "easyLanguages": ["de"], "theme": "klar"}}.
 * Without the setting the site is German only, without easy language. Setting {@code homePage}: {@code {"pageId": "..."}}.
 */
@ApplicationScoped
public class SiteSettingsService {

    public static final String SITE = "site";
    public static final String HOME_PAGE = "homePage";
    private static final String FALLBACK_LANGUAGE = "de";
    private static final String FALLBACK_NAME = "CaYu CMS";
    private static final String DEFAULT_THEME = "klar";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    public Uni<SiteLanguages> languages() {
        return this.siteSettingRepository.findById(SITE).map(this::toLanguages);
    }

    public Uni<SiteSetting> find(final String key) {
        return this.siteSettingRepository.findById(key);
    }

    @WithTransaction
    public Uni<SiteSettingsDto> getSite() {
        return this.siteSettingRepository.findById(SITE).map(this::toSiteDto);
    }

    /** The default language is always part of the languages; easy language only for enabled languages. */
    @WithTransaction
    public Uni<SiteSettingsDto> saveSite(final SiteSettingsDto dto) {
        final Set<String> languages = new LinkedHashSet<>();
        languages.add(dto.defaultLanguage());
        if (dto.languages() != null) {
            languages.addAll(dto.languages());
        }
        final Set<String> easy = new LinkedHashSet<>(dto.easyLanguages() != null ? dto.easyLanguages() : List.of());
        if (!Languages.SUPPORTED.containsAll(languages)) {
            throw ApiErrors.badRequest("settings.languageNotSupported");
        }
        if (!languages.containsAll(easy)) {
            throw ApiErrors.badRequest("settings.easyLanguageNotEnabled");
        }
        if (!Languages.EASY_SUPPORTED.containsAll(easy)) {
            throw ApiErrors.badRequest("settings.easyLanguageNotSupported");
        }
        final ObjectNode value = this.objectMapper.createObjectNode();
        value.put("name", dto.name().strip());
        value.put("defaultLanguage", dto.defaultLanguage());
        value.set("languages", this.objectMapper.valueToTree(languages));
        value.set("easyLanguages", this.objectMapper.valueToTree(easy));
        value.put("theme", dto.theme() != null ? dto.theme() : DEFAULT_THEME);
        return this.save(SITE, value).map(this::toSiteDto);
    }

    @WithTransaction
    public Uni<HomePageDto> getHomePage() {
        return this.siteSettingRepository.findById(HOME_PAGE).map(setting -> new HomePageDto(this.homePageId(setting)));
    }

    @WithTransaction
    public Uni<HomePageDto> saveHomePage(final HomePageDto dto) {
        final Uni<Void> check = dto.pageId() == null ? Uni.createFrom().voidItem()
                : this.pageRepository.findById(dto.pageId())
                        .invoke(page -> {
                            if (page == null) {
                                throw ApiErrors.badRequest("settings.pageNotFound");
                            }
                        })
                        .replaceWithVoid();
        final ObjectNode value = this.objectMapper.createObjectNode();
        if (dto.pageId() != null) {
            value.put("pageId", dto.pageId().toString());
        }
        return check.flatMap(ignored -> this.save(HOME_PAGE, value)).map(setting -> dto);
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

    private Uni<SiteSetting> save(final String key, final JsonNode value) {
        return this.siteSettingRepository.findById(key)
                .flatMap(existing -> {
                    if (existing != null) {
                        existing.setValue(value);
                        return Uni.createFrom().item(existing);
                    }
                    final SiteSetting setting = new SiteSetting();
                    setting.setKey(key);
                    setting.setValue(value);
                    return this.siteSettingRepository.persist(setting);
                })
                .call(setting -> this.auditService.record(AuditAction.UPDATED, "SiteSetting", key));
    }

    private SiteSettingsDto toSiteDto(final SiteSetting setting) {
        final SiteLanguages languages = this.toLanguages(setting);
        final JsonNode value = setting != null ? setting.getValue() : null;
        final String name = value != null && value.hasNonNull("name") ? value.get("name").asText() : FALLBACK_NAME;
        final String theme = value != null && value.hasNonNull("theme") ? value.get("theme").asText() : DEFAULT_THEME;
        return new SiteSettingsDto(name, languages.defaultLanguage(), languages.languages(),
                languages.languages().stream().filter(languages.easyLanguages()::contains).toList(), theme);
    }

    private UUID homePageId(final SiteSetting setting) {
        if (setting == null || !setting.getValue().hasNonNull("pageId")) {
            return null;
        }
        try {
            return UUID.fromString(setting.getValue().get("pageId").asText());
        } catch (final IllegalArgumentException e) {
            return null;
        }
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
