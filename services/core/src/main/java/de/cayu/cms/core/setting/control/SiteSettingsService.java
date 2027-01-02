package de.cayu.cms.core.setting.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.publish.control.SiteAssets;
import de.cayu.cms.core.publish.control.ThemeRegistry;
import de.cayu.cms.core.setting.boundary.DesignChoice;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Typed access to the site settings. Setting {@code site}:
 * {@code {"name": "...", "defaultLanguage": "de", "languages": ["de", "en"], "easyLanguages": ["de"], "theme": "klar"}}.
 * Without the setting the site is German only, without easy language. Setting {@code homePage}: {@code {"pageId": "..."}}.
 */
@ApplicationScoped
public class SiteSettingsService {

    public static final String SITE = "site";
    public static final String HOME_PAGE = "homePage";
    /** The page in German Sign Language (§ 4 BITV 2.0), linked in the header of every page. */
    public static final String SIGN_LANGUAGE = "signLanguage";
    public static final String DESIGN = "design";
    private static final String FALLBACK_LANGUAGE = Languages.GERMAN;
    /** A colour that is no {@code #rrggbb}, or palettes not made from it. */
    private static final String INVALID_COLOR = "design.invalidColor";
    private static final String FALLBACK_NAME = "CaYu CMS";

    @Inject
    ThemeRegistry themeRegistry;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    public Uni<SiteLanguages> languages() {
        return this.siteSettingRepository.findById(SITE).map(this::toLanguages);
    }

    /** The setting, or null — in the caller's session, or in its own (e.g. for a form sent from the website). */
    @WithSession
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
        value.put(SiteJson.NAME, dto.name().strip());
        value.put(SiteJson.DEFAULT_LANGUAGE, dto.defaultLanguage());
        value.set(SiteJson.LANGUAGES, this.objectMapper.valueToTree(languages));
        value.set(SiteJson.EASY_LANGUAGES, this.objectMapper.valueToTree(easy));
        // the footer text is typed in the footer — a save without it (the settings page) keeps the one there is
        final Uni<SiteSetting> saved = this.siteSettingRepository.findById(SITE).flatMap(existing -> {
            final JsonNode footerText = dto.footerText() != null ? this.footerText(dto.footerText())
                    : existing != null ? existing.getValue().get(SiteJson.FOOTER_TEXT) : null;
            if (footerText != null) {
                value.set(SiteJson.FOOTER_TEXT, footerText);
            }
            value.put(SiteJson.SEARCH_ENGINES, this.searchEngines(dto, existing));
            return this.save(SITE, value);
        });
        return saved
                .invoke(stored -> Log.infof("site settings saved: languages %s, easy language %s, search engines %s", languages, easy,
                        searchEngines(stored)))
                .map(this::toSiteDto);
    }

    @WithTransaction
    public Uni<DesignDto> getDesign() {
        return this.siteSettingRepository.findById(DESIGN).map(this::toDesign);
    }

    /** Palette and theme must exist; a logo must be an uploaded image. */
    @WithTransaction
    public Uni<DesignDto> saveDesign(final DesignDto given) {
        final DesignDto dto = this.checkedDesign(given);
        final Uni<Void> check = dto.logoId() == null ? Uni.createFrom().voidItem()
                : this.mediaRepository.findById(dto.logoId())
                        .invoke(media -> {
                            if (media == null || !MediaKind.fitsAsLogo(media.getMimeType())) {
                                throw ApiErrors.badRequest("design.logoNotAnImage");
                            }
                        })
                        .replaceWithVoid();
        final JsonNode value = this.objectMapper.valueToTree(dto);
        return check
                .flatMap(ignored -> this.save(DESIGN, value))
                .invoke(() -> Log.infof("design saved: theme %s, colour %s (%s), nav %s", dto.theme(), dto.color(), dto.scheme().key(), dto.nav().key()))
                .map(this::toDesign);
    }

    /**
     * The design checked and completed, without the logo (that needs the database): palette and theme must exist; an own
     * colour or an accent colour needs its checked palettes. Also for a design that comes in a website template.
     */
    public DesignDto checkedDesign(final DesignDto given) {
        // without a theme or colour variant: the default ones
        // an own colour: its palettes are checked like the preset ones (all roles, contrast of every pair)
        // an accent colour needs the palettes the admin computed with it, like an own colour
        final boolean custom = CustomPalette.KEY.equals(given.color());
        if (custom && given.customColor() == null) {
            throw ApiErrors.badRequest(INVALID_COLOR);
        }
        // "customPalettes": null comes as a JSON null — no palettes, like a missing field
        final boolean hasPalettes = given.customPalettes() != null && !given.customPalettes().isNull();
        final JsonNode palettes = hasPalettes ? CustomPalette.validate(given.customPalettes()) : null;
        if ((custom || given.accentColor() != null) && palettes == null) {
            throw ApiErrors.badRequest(INVALID_COLOR);
        }
        final String customColor = given.customColor() == null ? null : given.customColor().toLowerCase(Locale.ROOT);
        final String accentColor = given.accentColor() == null ? null : given.accentColor().toLowerCase(Locale.ROOT);
        final DesignDto dto = new DesignDto(given.color(), given.scheme() != null ? given.scheme() : DesignDto.DEFAULT.scheme(),
                given.corners(), given.font(), given.nav(), given.logoId(), given.showName(),
                given.theme() != null ? given.theme() : ThemeRegistry.DEFAULT_THEME, customColor, palettes,
                given.background() != null ? given.background() : DesignDto.DEFAULT.background(), accentColor,
                given.portraits() != null ? given.portraits() : DesignDto.DEFAULT.portraits(), given.stickyHeader(), given.contactBar(),
                given.footer() != null ? given.footer() : DesignDto.DEFAULT.footer(),
                given.width() != null ? given.width() : DesignDto.DEFAULT.width(),
                given.headerTone() != null ? given.headerTone() : DesignDto.DEFAULT.headerTone(), given.headerOnPhoto());
        if (!custom && !paletteExists(dto.color())) {
            throw ApiErrors.badRequest("design.unknownColor");
        }
        if (!this.themeRegistry.exists(dto.theme())) {
            throw ApiErrors.badRequest("design.unknownTheme");
        }
        return dto;
    }

    /** Stored design; every missing or broken value falls back to its default on its own. */
    public DesignDto toDesign(final SiteSetting setting) {
        final DesignDto fallback = DesignDto.DEFAULT;
        final JsonNode value = setting != null ? setting.getValue() : null;
        if (value == null) {
            return fallback;
        }
        final String color = this.choice(value, SiteJson.COLOR, fallback.color());
        final String theme = this.choice(value, SiteJson.THEME, fallback.theme());
        final String customColor = CustomPalette.isColor(value.path(SiteJson.CUSTOM_COLOR).asString(null)) ? value.get(SiteJson.CUSTOM_COLOR).asString() : null;
        final JsonNode customPalettes = CustomPalette.isValid(value.get(SiteJson.CUSTOM_PALETTES)) ? value.get(SiteJson.CUSTOM_PALETTES) : null;
        final boolean customUsable = CustomPalette.KEY.equals(color) && customColor != null && customPalettes != null;
        String accentColor = null;
        if (customPalettes != null && CustomPalette.isColor(value.path(SiteJson.ACCENT_COLOR).asString(null))) {
            accentColor = value.get(SiteJson.ACCENT_COLOR).asString();
        }
        // a palette that is gone (or an own colour without its palettes): the default one
        final String shownColor;
        if (paletteExists(color) || customUsable) {
            shownColor = color;
        } else {
            shownColor = fallback.color();
        }
        // no logo or a broken id: the name is shown instead
        final UUID logoId = TextRules.uuidOrNull(value.path(SiteJson.LOGO_ID).asString(null));
        return new DesignDto(
                shownColor,
                DesignChoice.read(value, SiteJson.SCHEME, fallback.scheme()),
                DesignChoice.read(value, SiteJson.CORNERS, fallback.corners()),
                DesignChoice.read(value, SiteJson.FONT, fallback.font()),
                DesignChoice.read(value, SiteJson.NAV, fallback.nav()),
                logoId,
                value.has(SiteJson.SHOW_NAME) ? value.get(SiteJson.SHOW_NAME).asBoolean(true) : fallback.showName(),
                this.themeRegistry.exists(theme) ? theme : fallback.theme(),
                customColor, customPalettes,
                DesignChoice.read(value, SiteJson.BACKGROUND, fallback.background()), accentColor,
                DesignChoice.read(value, SiteJson.PORTRAITS, fallback.portraits()),
                value.path(SiteJson.STICKY_HEADER).asBoolean(fallback.stickyHeader()),
                value.path(SiteJson.CONTACT_BAR).asBoolean(fallback.contactBar()),
                DesignChoice.read(value, SiteJson.FOOTER, fallback.footer()),
                DesignChoice.read(value, SiteJson.WIDTH, fallback.width()),
                DesignChoice.read(value, SiteJson.HEADER_TONE, fallback.headerTone()),
                value.path(SiteJson.HEADER_ON_PHOTO).asBoolean(fallback.headerOnPhoto()));
    }

    private String choice(final JsonNode value, final String field, final String fallback) {
        final JsonNode node = value.get(field);
        if (node == null || !node.isString()) {
            return fallback;
        }
        return node.asString();
    }

    /** Keys of all palettes ({@code design-system/css/colors/index.json}, written by the palette script). */
    public List<String> paletteKeys() {
        try (InputStream in = SiteAssets.open(SiteAssets.COLORS + "index.json")) {
            return in == null ? List.of(DesignDto.DEFAULT.color())
                    : List.of(this.objectMapper.readValue(in, String[].class));
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Palettes are generated files ({@code design-system/css/colors/<key>.css}, WCAG AA checked). */
    public static boolean paletteExists(final String key) {
        // only a palette name (DesignDto.COLOR_KEY), so the key can never name a file outside that folder ("../x")
        return key != null && key.matches(DesignDto.COLOR_KEY)
                && SiteAssets.exists(SiteAssets.COLORS + key + ".css");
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
            value.put(SiteJson.PAGE_ID, dto.pageId().toString());
        }
        return check
                .flatMap(ignored -> this.save(HOME_PAGE, value))
                .invoke(() -> Log.infof("home page set: %s", dto.pageId()))
                .map(_ -> dto);
    }

    public SiteLanguages toLanguages(final SiteSetting site) {
        return this.toLanguages(site != null ? site.getValue() : null);
    }

    /** The languages of a setting {@code site} as stored — or as an export brings it (null: German only). */
    public SiteLanguages toLanguages(final JsonNode value) {
        final String defaultLanguage = this.language(value != null ? value.get(SiteJson.DEFAULT_LANGUAGE) : null, FALLBACK_LANGUAGE);
        final Set<String> languages = new LinkedHashSet<>();
        languages.add(defaultLanguage);
        languages.addAll(this.languageList(value != null ? value.get(SiteJson.LANGUAGES) : null));
        final Set<String> easy = new LinkedHashSet<>(this.languageList(value != null ? value.get(SiteJson.EASY_LANGUAGES) : null));
        easy.retainAll(languages);
        return new SiteLanguages(defaultLanguage, List.copyOf(languages), Set.copyOf(easy));
    }

    private Uni<SiteSetting> save(final String key, final JsonNode value) {
        return this.siteSettingRepository.upsert(key, value)
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, key));
    }

    private SiteSettingsDto toSiteDto(final SiteSetting setting) {
        final SiteLanguages languages = this.toLanguages(setting);
        final JsonNode value = setting != null ? setting.getValue() : null;
        final String name;
        if (value != null && value.hasNonNull(SiteJson.NAME)) {
            name = value.get(SiteJson.NAME).asString();
        } else {
            name = FALLBACK_NAME;
        }
        final Map<String, String> footerText = new LinkedHashMap<>();
        if (value != null) {
            value.path(SiteJson.FOOTER_TEXT).properties().forEach(entry -> footerText.put(entry.getKey(), entry.getValue().asString()));
        }
        return new SiteSettingsDto(name, languages.defaultLanguage(), languages.languages(),
                languages.languages().stream().filter(languages.easyLanguages()::contains).toList(), footerText, searchEngines(setting));
    }

    /** Whether search engines may take up the website — yes unless it was switched off. */
    public static boolean searchEngines(final SiteSetting site) {
        return site == null || site.getValue().path(SiteJson.SEARCH_ENGINES).asBoolean(true);
    }

    /** The choice sent, or — without one (a template, an import) — the one saved. */
    private boolean searchEngines(final SiteSettingsDto dto, final SiteSetting existing) {
        if (dto.searchEngines() != null) {
            return dto.searchEngines();
        }
        return searchEngines(existing);
    }

    /** The footer text per view: one line or a few, plain text (stripped; empty ones left out). */
    private JsonNode footerText(final Map<String, String> given) {
        final ObjectNode texts = this.objectMapper.createObjectNode();
        given.forEach((view, text) -> {
            if (text != null && !text.isBlank()) {
                texts.put(view, text.strip());
            }
        });
        return texts;
    }

    private UUID homePageId(final SiteSetting setting) {
        // none chosen or a broken id: the first page is the home page
        return setting == null ? null : TextRules.uuidOrNull(setting.getValue().path(SiteJson.PAGE_ID).asString(null));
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
        if (node == null || !node.isString() || !node.asString().matches(Languages.LANGUAGE_PATTERN)) {
            return fallback;
        }
        return node.asString();
    }
}
