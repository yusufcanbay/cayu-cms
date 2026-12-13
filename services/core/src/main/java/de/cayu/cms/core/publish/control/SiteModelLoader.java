package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageRevisionRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.event.control.EventRepository;
import de.cayu.cms.core.event.control.RegistrationRepository;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.publish.control.SiteModel.Alternate;
import de.cayu.cms.core.publish.control.SiteModel.FormData;
import de.cayu.cms.core.publish.control.SiteModel.LanguageLink;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteModel.PostLink;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.social.control.SocialService;

/**
 * Loads the published state of the site into a detached {@link SiteModel}: every published page in every
 * language view it is published in, plus all media. Settings: {@code site} (see {@link SiteSettingsService}),
 * {@code design} (palette, theme …) and {@code homePage = {"pageId": "..."}}.
 */
@ApplicationScoped
public class SiteModelLoader {

    private static final String FALLBACK_NAME = "CaYu CMS";

    @Inject
    PageRepository pageRepository;

    @Inject
    EventRepository eventRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    CountryService countryService;

    /** The settings the generator needs, loaded together. */
    private record Settings(SiteSetting site, SiteSetting design, SiteSetting home, SiteSetting signLanguage, SiteSetting country,
                            SiteSetting addresses, SiteSetting frame, SiteSetting registration, SiteSetting social) {
    }

    public Uni<SiteModel> load(final long sequence) {
        return this.load(sequence, false);
    }

    /**
     * {@code drafts}: for the editor preview — the menus also lead to pages that are not online yet (a website from a
     * template has none online before its legal pages), so the menu is there while the website is made.
     */
    @WithSession
    Uni<SiteModel> load(final long sequence, final boolean drafts) {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.loadSettings(), this.pageRepository.findWithTranslations(drafts),
                        this.menuItemRepository.findByMenu(Menu.MAIN), this.menuItemRepository.findByMenu(Menu.FOOTER),
                        this.mediaRepository.listAll(), this.formRepository.listAll(), this.eventRepository.listByStart(),
                        this.registrationRepository.listConfirmed())
                .usingConcurrencyOf(1)
                .with((settings, pages, main, footer, media, forms, events, confirmed) -> this.toModel(sequence, settings, pages, main, footer, media,
                        forms, calendar(events, confirmed, drafts), drafts));
    }

    private Uni<Settings> loadSettings() {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.siteSettingsService.find(SiteSettingsService.SITE), this.siteSettingsService.find(SiteSettingsService.DESIGN),
                        this.siteSettingsService.find(SiteSettingsService.HOME_PAGE), this.siteSettingsService.find(SiteSettingsService.SIGN_LANGUAGE),
                        this.siteSettingsService.find(CountryService.KEY), this.siteSettingsService.find(AddressService.KEY),
                        this.siteSettingsService.find(FrameSettings.KEY), this.siteSettingsService.find(RegistrationSettings.KEY),
                        this.siteSettingsService.find(SocialService.KEY))
                .usingConcurrencyOf(1)
                .with(Settings::new);
    }

    /** Site model (published state for menus etc.) plus one page's draft in one view, for the editor preview. */
    public record Preview(SiteModel model, PageView page) {
    }

    public Uni<Preview> loadPreview(final UUID pageId, final String view) {
        return this.load(0, true).flatMap(model -> this.draftPreview(model, pageId, view));
    }

    /** The model of the drafts once, for many previews in a row (the check of every page): each then loads only its own page ({@link #loadPreview(SiteModel, UUID, String)}). */
    public Uni<SiteModel> loadForPreviews() {
        return this.load(0, true);
    }

    /** Like {@link #loadPreview(UUID, String)}, with a model loaded before ({@link #loadForPreviews()}). */
    public Uni<Preview> loadPreview(final SiteModel model, final UUID pageId, final String view) {
        return this.draftPreview(model, pageId, view);
    }

    @WithSession
    Uni<Preview> draftPreview(final SiteModel model, final UUID pageId, final String view) {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.pageRepository.findById(pageId), this.siteSettingsService.find(SiteSettingsService.SITE),
                        this.siteSettingsService.find(SiteSettingsService.HOME_PAGE))
                .usingConcurrencyOf(1)
                .with((page, site, home) -> page == null ? null
                        : new Preview(model, this.draftView(page, page.getTranslations(), page.getContent(), view, site, home)));
    }

    /** Like {@link #loadPreview}, but with the texts and structure of an earlier revision; null if it has no such view. */
    public Uni<Preview> loadRevisionPreview(final UUID pageId, final UUID revisionId, final String view) {
        return this.load(0, true).flatMap(model -> this.revisionPreview(model, pageId, revisionId, view));
    }

    @WithSession
    Uni<Preview> revisionPreview(final SiteModel model, final UUID pageId, final UUID revisionId, final String view) {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.pageRevisionRepository.findOfPage(pageId, revisionId), this.siteSettingsService.find(SiteSettingsService.SITE),
                        this.siteSettingsService.find(SiteSettingsService.HOME_PAGE))
                .usingConcurrencyOf(1)
                .with((revision, site, home) -> this.revisionPreview(model, revision, view, site, home));
    }

    /** The preview with the texts and blocks of a revision; null without one or without that view in it. */
    private Preview revisionPreview(final SiteModel model, final PageRevision revision, final String view, final SiteSetting site,
                                    final SiteSetting home) {
        if (revision == null || !revision.getTranslations().has(view)) {
            return null;
        }
        final Map<String, PageTranslation> translations = new LinkedHashMap<>();
        revision.getTranslations().properties().forEach(entry -> translations.put(entry.getKey(),
                new PageTranslation(entry.getValue().path(PageRevision.SLUG).textValue(),
                        entry.getValue().path(PageRevision.TITLE).asText(),
                        entry.getValue().path(PageRevision.DESCRIPTION).textValue())));
        return new Preview(model, this.draftView(revision.getPage(), translations, revision.getContent(), view, site, home));
    }

    /** The draft of a page in one view: draft texts and structure, blocks filtered by "show". */
    private PageView draftView(final Page page, final Map<String, PageTranslation> translations, final JsonNode content,
                               final String view, final SiteSetting site, final SiteSetting home) {
        final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
        final SitePaths paths = SitePaths.of(languages.defaultLanguage());
        final PageTranslation translation = translations.get(view);
        final PageTranslation base = translations.get(Languages.base(view));
        final boolean isHome = page.getId().toString().equals(this.text(home, SiteJson.PAGE_ID));
        // a draft without a slug yet: shown at the address of the home page
        final String path;
        if (isHome || base == null || base.getSlug() == null) {
            path = paths.home(view);
        } else {
            path = paths.of(page.getType(), base.getSlug(), view);
        }
        final JsonNode blocks = this.blocksFor(content.path(BlockJson.BLOCKS), view);
        final String lead = this.lead(page.getType(), translation.getDescription());
        return new PageView(page.getId().toString(), page.getType(), view, Languages.base(view), path,
                translation.getTitle(), lead, this.description(lead, blocks, view), blocks, page.getPublishedAt(),
                page.getPostDate(), List.of(), List.of(), null, null);
    }

    private SiteModel toModel(final long sequence, final Settings settings, final List<Page> pages,
                              final List<MenuItem> main, final List<MenuItem> footer, final List<Media> media,
                              final List<Form> forms, final List<CalendarEvents.CalendarEvent> events, final boolean drafts) {
        final SiteSetting site = settings.site();
        final SiteSetting home = settings.home();
        final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
        final SitePaths paths = SitePaths.of(languages.defaultLanguage());
        final String homePageId = this.text(home, SiteJson.PAGE_ID);

        // page id → view → path, only for views the page is published in
        final Map<UUID, Map<String, String>> pagePaths = new LinkedHashMap<>();
        // the menus of the editor preview: also the views not online yet
        final Map<UUID, Map<String, String>> menuPaths = new LinkedHashMap<>();
        for (final Page page : pages) {
            final Map<String, String> published = this.publishedPaths(page, languages, paths, homePageId);
            if (page.getStatus() == PageStatus.PUBLISHED) {
                pagePaths.put(page.getId(), published);
            }
            menuPaths.put(page.getId(), drafts ? this.draftPaths(page, languages, paths, homePageId) : published);
        }

        final List<PageView> views = new ArrayList<>();
        for (final Page page : pages) {
            if (!pagePaths.containsKey(page.getId())) {
                continue;
            }
            final Map<String, String> published = pagePaths.get(page.getId());
            published.forEach((view, path) -> views.add(this.toView(page, view, path, published, languages)));
        }

        final Map<String, String> homeHrefs = new LinkedHashMap<>();
        final Map<String, List<MenuLink>> mainMenus = new LinkedHashMap<>();
        final Map<String, List<MenuLink>> footerMenus = new LinkedHashMap<>();
        // compared as text, so a broken setting value cannot fail the generation
        final Map<String, String> homePaths = pagePaths.entrySet().stream()
                .filter(entry -> entry.getKey().toString().equals(homePageId))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(Map.of());
        for (final String view : languages.views()) {
            homeHrefs.put(view, this.homeHref(view, homePaths, languages.defaultLanguage(), paths));
            mainMenus.put(view, this.toLinks(main, view, menuPaths));
            footerMenus.put(view, this.toLinks(footer, view, menuPaths));
        }
        final Map<String, MediaFile> mediaFiles = new LinkedHashMap<>();
        for (final Media medium : media) {
            final List<Integer> widths = medium.variantWidths();
            mediaFiles.put(medium.getId().toString(), new MediaFile(medium.getId().toString(), medium.getFileName(),
                    medium.getMimeType(), medium.getWidth(), medium.getHeight(), widths, medium.hasWebp(), medium.getAltTexts()));
        }
        final String name = this.text(site, SiteJson.NAME);
        final DesignDto design = this.siteSettingsService.toDesign(settings.design());
        return new SiteModel(sequence, design.theme(), name != null ? name : FALLBACK_NAME, SiteSettingsService.searchEngines(site),
                languages.defaultLanguage(), views, homeHrefs, mainMenus, footerMenus, mediaFiles,
                design,
                forms.stream().collect(Collectors.toMap(form -> form.getId().toString(),
                        form -> new FormData(form.getId().toString(), form.getDefinition()))),
                this.postsPerView(views), this.footerTexts(site, languages), this.signLanguagePage(settings.signLanguage()),
                SiteModel.SiteCountry.of(this.countryService.toCountry(settings.country())), AddressService.book(settings.addresses()),
                FrameSettings.enabled(settings.frame()), FrameSettings.legalPages(settings.frame()), events,
                RegistrationSettings.toDto(settings.registration()), Map.of(), List.of(), SocialService.links(settings.social()));
    }

    /** The dates of the calendar: those online; with {@code drafts} (the editor preview) all — a new date shows where it will be. */
    /** The dates shown, each with its confirmed registrations counted against its places (ticket #31). */
    private static List<CalendarEvents.CalendarEvent> calendar(final List<Event> events, final List<EventRegistration> confirmed, final boolean drafts) {
        final Map<UUID, List<EventRegistration>> byEvent = confirmed.stream().collect(Collectors.groupingBy(EventRegistration::getEventId));
        return events.stream().filter(event -> drafts || event.isPublished())
                .map(event -> CalendarEvents.CalendarEvent.of(event, byEvent.getOrDefault(event.getId(), List.of()))).toList();
    }

    /** The page in German Sign Language, if one was made (it shows in the header once it is online). */
    private String signLanguagePage(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            return null;
        }
        return setting.getValue().path(SiteJson.PAGE_ID).asText(null);
    }

    /** The footer text of each view — the easy-language view falls back to its language. */
    private Map<String, String> footerTexts(final SiteSetting site, final SiteLanguages languages) {
        final Map<String, String> texts = new LinkedHashMap<>();
        final JsonNode given = site == null ? null : site.getValue().get(SiteJson.FOOTER_TEXT);
        if (given == null) {
            return texts;
        }
        for (final String view : languages.views()) {
            final String text = this.text(given, view);
            final String fallback = this.text(given, Languages.base(view));
            if (text != null || fallback != null) {
                texts.put(view, text != null ? text : fallback);
            }
        }
        return texts;
    }

    /** Published posts per view, newest first (post date, then time of publishing). */
    private Map<String, List<PostLink>> postsPerView(final List<PageView> views) {
        final Comparator<PageView> newestFirst = Comparator
                .comparing((PageView view) -> view.postDate() != null ? view.postDate() : LocalDate.MIN)
                .thenComparing(view -> view.publishedAt() != null ? view.publishedAt() : Instant.MIN)
                .reversed();
        final Map<String, List<PostLink>> posts = new LinkedHashMap<>();
        views.stream()
                .filter(view -> view.type() == PageType.POST)
                .sorted(newestFirst)
                .forEach(view -> posts.computeIfAbsent(view.view(), _ -> new ArrayList<>())
                        .add(new PostLink(view.pageId(), view.title(), view.description(), view.path(), view.postDate())));
        return posts;
    }

    /** Home of the view if published there, else the home of its language, else the default home. */
    private String homeHref(final String view, final Map<String, String> homePaths, final String defaultLanguage,
                            final SitePaths paths) {
        if (homePaths.containsKey(view)) {
            return homePaths.get(view);
        }
        if (homePaths.containsKey(Languages.base(view))) {
            return homePaths.get(Languages.base(view));
        }
        return paths.home(defaultLanguage);
    }

    /** A view is published if its texts are; the easy variant additionally needs its published language (slug). */
    private Map<String, String> publishedPaths(final Page page, final SiteLanguages languages, final SitePaths paths,
                                               final String homePageId) {
        final Map<String, String> result = new LinkedHashMap<>();
        final boolean isHome = page.getId().toString().equals(homePageId);
        for (final String view : languages.views()) {
            final PageTranslation translation = page.getTranslations().get(view);
            final PageTranslation base = page.getTranslations().get(Languages.base(view));
            if (translation == null || !translation.isPublished() || base == null || !base.isPublished()) {
                continue;
            }
            result.put(view, isHome ? paths.home(view) : paths.of(page.getType(), base.getSlug(), view));
        }
        return result;
    }

    /** Every view the page has texts in (published or not) — for the menus of the editor preview. */
    private Map<String, String> draftPaths(final Page page, final SiteLanguages languages, final SitePaths paths,
                                           final String homePageId) {
        final Map<String, String> result = new LinkedHashMap<>();
        final boolean isHome = page.getId().toString().equals(homePageId);
        for (final String view : languages.views()) {
            final PageTranslation base = page.getTranslations().get(Languages.base(view));
            if (page.getTranslations().get(view) == null || base == null || base.getSlug() == null && !isHome) {
                continue;
            }
            result.put(view, isHome ? paths.home(view) : paths.of(page.getType(), base.getSlug(), view));
        }
        return result;
    }

    private PageView toView(final Page page, final String view, final String path, final Map<String, String> published,
                            final SiteLanguages languages) {
        final PageTranslation translation = page.getTranslations().get(view);
        final String language = Languages.base(view);
        final boolean easy = Languages.isEasy(view);

        final List<Alternate> alternates = new ArrayList<>();
        final List<LanguageLink> languageLinks = new ArrayList<>();
        for (final String other : languages.languages()) {
            final String otherPath = published.get(other);
            if (otherPath != null) {
                alternates.add(new Alternate(other, otherPath));
                languageLinks.add(new LanguageLink(other, SiteTexts.languageName(other), otherPath, other.equals(language)));
            }
        }
        final String defaultPath = published.get(languages.defaultLanguage());
        if (defaultPath != null && alternates.size() > 1) {
            alternates.add(new Alternate("x-default", defaultPath));
        }
        if (alternates.size() < 2 || easy) {
            // hreflang only between real language versions; the easy variant shares its language
            alternates.clear();
        }
        final String easyHref = easy ? null : published.get(Languages.easy(language));
        final String normalHref = easy ? published.get(language) : null;

        final JsonNode blocks = this.blocksFor(page.getPublishedContent().path(BlockJson.BLOCKS), view);
        final String lead = this.lead(page.getType(), translation.getPublishedDescription());
        return new PageView(page.getId().toString(), page.getType(), view, language, path,
                translation.getPublishedTitle(), lead, this.description(lead, blocks, view), blocks, page.getPublishedAt(),
                page.getPostDate(), alternates, languageLinks.size() > 1 ? languageLinks : List.of(), easyHref, normalHref);
    }

    /** The short text of a post (typed below its title); pages have none — theirs was a hidden field, no longer used. */
    private String lead(final PageType type, final String text) {
        return switch (type) {
            case POST -> TextRules.strippedOrNull(text);
            case PAGE -> null;
        };
    }

    /** The lead, else the beginning of the page's text — nothing to fill in for search engines and lists. */
    private String description(final String lead, final JsonNode blocks, final String view) {
        return lead != null ? lead : TextSummary.of(blocks, view);
    }

    /** The blocks shown in this view (see BlockJson.isShownIn). */
    private JsonNode blocksFor(final JsonNode blocks, final String view) {
        final ArrayNode result = JsonNodeFactory.instance.arrayNode();
        for (final JsonNode block : blocks) {
            if (BlockJson.isShownIn(block, view)) {
                result.add(block.deepCopy());
            }
        }
        return result;
    }

    /**
     * Menu of one view. Label: the view's own, the easy view falls back to its language. Page links point to the
     * same view of the page (easy view falls back to the normal page); unpublished targets and unsafe URLs are left out.
     * Sub entries go under their main entry; when that is left out in this view, they stand on their own.
     */
    private List<MenuLink> toLinks(final List<MenuItem> items, final String view, final Map<UUID, Map<String, String>> pagePaths) {
        final String language = Languages.base(view);
        final List<MenuLink> links = new ArrayList<>();
        final Map<UUID, List<MenuLink>> childrenOf = new HashMap<>();
        for (int position = 0; position < items.size(); position++) {
            final MenuItem item = items.get(position);
            String label = this.text(item.getLabels(), view);
            if (label == null) {
                label = this.text(item.getLabels(), language);
            }
            if (label == null) {
                continue;
            }
            if (item.getPage() != null) {
                final Map<String, String> targets = pagePaths.getOrDefault(item.getPage().getId(), Map.of());
                final String href = targets.containsKey(view) ? targets.get(view) : targets.get(language);
                if (href != null) {
                    this.addLink(links, childrenOf, item,
                            new MenuLink(label, href, item.getPage().getId().toString(), this.icon(item), new ArrayList<>(), item.isButton(), position));
                }
            } else if (Urls.isSafe(item.getUrl())) {
                this.addLink(links, childrenOf, item, new MenuLink(label, item.getUrl().strip(), null, this.icon(item), new ArrayList<>(), item.isButton(), position));
            } else {
                Log.warnf("menu item %s skipped: unsafe url", item.getId());
            }
        }
        return links;
    }

    /** SVG of the entry's icon, null without one (or with a name no longer in the set). */
    private String icon(final MenuItem item) {
        final String svg = SiteIcons.svg(item.getIcon());
        return svg.isEmpty() ? null : svg;
    }

    private void addLink(final List<MenuLink> links, final Map<UUID, List<MenuLink>> childrenOf, final MenuItem item,
                         final MenuLink link) {
        // below its parent (any level) — when the parent is left out in this view, it stands on its own
        final List<MenuLink> siblings = item.getParentId() != null ? childrenOf.get(item.getParentId()) : null;
        if (siblings != null) {
            siblings.add(link);
        } else {
            links.add(link);
        }
        childrenOf.put(item.getId(), link.children());
    }

    private String text(final SiteSetting setting, final String field) {
        return setting == null ? null : this.text(setting.getValue(), field);
    }

    private String text(final JsonNode json, final String field) {
        final JsonNode value = json != null ? json.get(field) : null;
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            return null;
        }
        return value.asText();
    }
}
