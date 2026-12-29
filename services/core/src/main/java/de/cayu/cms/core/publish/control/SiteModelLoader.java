package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.event.control.EventRepository;
import de.cayu.cms.core.event.control.RegistrationRepository;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.footer.control.FooterBlocks;
import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.pinboard.control.PinboardNoteRepository;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.publish.control.SiteModel.Alternate;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.FormData;
import de.cayu.cms.core.publish.control.SiteModel.LanguageLink;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteModel.PostLink;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.CustomCss;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;

/**
 * Loads the published state of the site into a detached {@link SiteModel}: every published page in every
 * language view it is published in, plus all media. Settings: {@code site} (see {@link SiteSettingsService}),
 * {@code design} (palette, theme …) and {@code homePage = {"pageId": "..."}}.
 */
@ApplicationScoped
public class SiteModelLoader {

    private static final String FALLBACK_NAME = "CaYu CMS";

    /** Position of a link of the footer that is no entry of its own (the legal notice or privacy policy added) — the editor offers nothing on it. */
    static final int NO_ENTRY = -1;

    @Inject
    PageRepository pageRepository;

    @Inject
    EventRepository eventRepository;

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    PinboardNoteRepository pinboardNoteRepository;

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

    /** All that is stored and the model is made of. {@code drafts}: loaded for the editor preview, {@code footerBlocks}: the footer's draft then, else the one online. */
    private record Stored(Settings settings, List<Page> pages, List<MenuItem> main, List<MenuItem> footer, List<Media> media, List<Form> forms,
                          List<CalendarEvents.CalendarEvent> events, SiteSetting footerBlocks, boolean drafts) {
    }

    /** What the address of a page depends on: the languages and which page is the home page (as text, so a broken setting value cannot fail the generation). */
    private record Routes(SiteLanguages languages, SitePaths paths, String homePageId) {

        boolean isHome(final Page page) {
            return page.getId().toString().equals(this.homePageId);
        }

        String of(final Page page, final String slug, final String view) {
            return this.isHome(page) ? this.paths.home(view) : this.paths.of(page.getType(), slug, view);
        }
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
        // the own CSS of the experts (ticket #20) first, as far as it is switched on — in the editor preview too, as on the website
        final Uni<SiteSetting> customCss = this.siteSettingsService.find(CustomCss.KEY);
        // so are the notes of the pinboard: a combination takes at most nine
        return customCss.flatMap(setting -> this.loadWith(sequence, drafts, CustomCss.active(setting)))
                .flatMap(model -> this.pinboardNoteRepository.listNewestFirst().map(notes -> model.setPinboard(pinboard(notes, drafts))));
    }

    /** The notes the website gets: those online — with {@code drafts} (editor preview) all. */
    private static List<PinboardNotes.Note> pinboard(final List<PinboardNote> notes, final boolean drafts) {
        return notes.stream().filter(note -> drafts || note.isPublished()).map(PinboardNotes.Note::of).toList();
    }

    private Uni<SiteModel> loadWith(final long sequence, final boolean drafts, final String customCss) {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.loadSettings(), this.pageRepository.findWithTranslations(drafts),
                        this.menuItemRepository.findByMenu(Menu.MAIN), this.menuItemRepository.findByMenu(Menu.FOOTER),
                        this.mediaRepository.listAll(), this.formRepository.listAll(), this.eventRepository.listByStart(),
                        this.registrationRepository.listConfirmed(), this.siteSettingsService.find(drafts ? FooterJson.DRAFT : FooterJson.PUBLISHED))
                .usingConcurrencyOf(1)
                .with((settings, pages, main, footer, media, forms, events, confirmed, footerBlocks) -> new Stored(settings, pages, main, footer, media, forms,
                        calendar(events, confirmed, drafts), footerBlocks, drafts))
                .map(stored -> this.toModel(stored).setSequence(sequence).setCustomCss(customCss));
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
                new PageTranslation(entry.getValue().path(PageRevision.SLUG).stringValue(null),
                        entry.getValue().path(PageRevision.TITLE).asString(),
                        entry.getValue().path(PageRevision.DESCRIPTION).stringValue(null))));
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

    private SiteModel toModel(final Stored stored) {
        final Settings settings = stored.settings();
        final SiteSetting site = settings.site();
        final SiteLanguages languages = this.siteSettingsService.toLanguages(site);
        final Routes routes = new Routes(languages, SitePaths.of(languages.defaultLanguage()), this.text(settings.home(), SiteJson.PAGE_ID));
        final Map<UUID, Map<String, String>> pagePaths = this.publishedPaths(stored.pages(), routes);
        // the menus of the editor preview: also the views not online yet
        final Map<UUID, Map<String, String>> menuPaths = stored.drafts() ? this.draftPaths(stored.pages(), routes) : pagePaths;
        final List<PageView> views = this.publishedViews(stored.pages(), pagePaths, languages);
        final String name = this.text(site, SiteJson.NAME);
        final DesignDto design = this.siteSettingsService.toDesign(settings.design());
        final CountryDto country = this.countryService.toCountry(settings.country());
        final SiteSetting footerBlocks = stored.footerBlocks();
        return new SiteModel()
                .setTheme(design.theme())
                .setSiteName(name != null ? name : FALLBACK_NAME)
                .setSearchEngines(SiteSettingsService.searchEngines(site))
                .setDefaultLanguage(languages.defaultLanguage())
                .setPages(views)
                .setHomeHrefs(this.homeHrefs(pagePaths, routes))
                .setMainMenus(this.menuPerView(stored.main(), languages, menuPaths))
                .setFooterMenus(this.menuPerView(stored.footer(), languages, menuPaths))
                .setMedia(mediaFiles(stored.media()))
                .setDesign(design)
                .setForms(formData(stored.forms()))
                .setPosts(this.postsPerView(views))
                .setFooterTexts(this.footerTexts(site, languages))
                .setSignLanguagePageId(this.signLanguagePage(settings.signLanguage()))
                .setCountry(SiteModel.SiteCountry.of(country))
                .setAddresses(AddressService.book(settings.addresses()))
                .setFrames(FrameSettings.enabled(settings.frame()))
                .setLegalPages(FrameSettings.legalPages(settings.frame()))
                .setEvents(stored.events())
                .setRegistration(RegistrationSettings.toDto(settings.registration()))
                .setSocial(socialOf(settings, footerBlocks, stored.drafts()))
                .setFooter(this.footer(stored, design, languages, menuPaths))
                .setFooterColumns(footerColumns(footerBlocks))
                .setFooterTone(footerTone(footerBlocks));
    }

    /** Page id → view → path of the published pages, only for the views each is published in. */
    private Map<UUID, Map<String, String>> publishedPaths(final List<Page> pages, final Routes routes) {
        final Map<UUID, Map<String, String>> paths = new LinkedHashMap<>();
        for (final Page page : pages) {
            if (page.getStatus() == PageStatus.PUBLISHED) {
                paths.put(page.getId(), this.publishedPaths(page, routes));
            }
        }
        return paths;
    }

    /** Page id → view → path of all pages, for every view a page has texts in. */
    private Map<UUID, Map<String, String>> draftPaths(final List<Page> pages, final Routes routes) {
        final Map<UUID, Map<String, String>> paths = new LinkedHashMap<>();
        pages.forEach(page -> paths.put(page.getId(), this.draftPaths(page, routes)));
        return paths;
    }

    /** Every published page in every view it is published in. */
    private List<PageView> publishedViews(final List<Page> pages, final Map<UUID, Map<String, String>> pagePaths, final SiteLanguages languages) {
        final List<PageView> views = new ArrayList<>();
        for (final Page page : pages) {
            final Map<String, String> published = pagePaths.getOrDefault(page.getId(), Map.of());
            published.forEach((view, path) -> views.add(this.toView(page, view, path, published, languages)));
        }
        return views;
    }

    /** Where the home link of each view leads. */
    private Map<String, String> homeHrefs(final Map<UUID, Map<String, String>> pagePaths, final Routes routes) {
        final Map<String, String> homePaths = pagePaths.entrySet().stream()
                .filter(entry -> entry.getKey().toString().equals(routes.homePageId()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(Map.of());
        final Map<String, String> hrefs = new LinkedHashMap<>();
        for (final String view : routes.languages().views()) {
            hrefs.put(view, this.homeHref(view, homePaths, routes));
        }
        return hrefs;
    }

    private Map<String, List<MenuLink>> menuPerView(final List<MenuItem> menu, final SiteLanguages languages, final Map<UUID, Map<String, String>> paths) {
        final Map<String, List<MenuLink>> menus = new LinkedHashMap<>();
        languages.views().forEach(view -> menus.put(view, this.toLinks(menu, view, paths)));
        return menus;
    }

    private static Map<String, MediaFile> mediaFiles(final List<Media> media) {
        final Map<String, MediaFile> files = new LinkedHashMap<>();
        for (final Media medium : media) {
            final String id = medium.getId().toString();
            files.put(id, new MediaFile(id, medium.getFileName(), medium.getMimeType(), medium.getWidth(), medium.getHeight(), medium.variantWidths(),
                    medium.hasWebp(), medium.getAltTexts()));
        }
        return files;
    }

    private static Map<String, FormData> formData(final List<Form> forms) {
        return forms.stream()
                .map(form -> new FormData(form.getId().toString(), form.getDefinition()))
                .collect(Collectors.toMap(FormData::id, form -> form));
    }

    /**
     * The social media links the footer shows: in the editor preview those of the footer's draft (ticket #45) where it has its own, else — and always
     * on the website — those of the setting "social", which publishing the footer writes.
     */
    private static List<SocialLinkDto> socialOf(final Settings settings, final SiteSetting storedFooter, final boolean drafts) {
        if (drafts && storedFooter != null && storedFooter.getValue() != null && storedFooter.getValue().has(FooterJson.SOCIAL)) {
            return SocialLinks.read(storedFooter.getValue().get(FooterJson.SOCIAL));
        }
        return SocialService.links(settings.social());
    }

    /** The colour of the stored footer — light for one made from before. */
    private static FooterTone footerTone(final SiteSetting stored) {
        if (stored == null || stored.getValue() == null) {
            return FooterTone.LIGHT;
        }
        return FooterTone.of(stored.getValue());
    }

    /** The number of columns of the stored footer — as many as fit for one made from before. */
    private static int footerColumns(final SiteSetting stored) {
        if (stored == null || stored.getValue() == null) {
            return FooterColumns.NONE;
        }
        return FooterColumns.of(stored.getValue());
    }

    /**
     * The footer a website shows while none is saved (ticket #45): made from its footer menu, short text and social media links, so it looks as
     * before. {@code drafts}: with the pages not online yet (the editor) — else as the website has it.
     */
    @WithSession
    public Uni<ObjectNode> footerBefore(final boolean drafts) {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once
        return Uni.combine().all().unis(this.loadSettings(), this.pageRepository.findWithTranslations(drafts), this.menuItemRepository.findByMenu(Menu.FOOTER))
                .usingConcurrencyOf(1)
                .with((settings, pages, menu) -> this.footerBefore(settings, this.siteSettingsService.toDesign(settings.design()), menu, pages));
    }

    private ObjectNode footerBefore(final Settings settings, final DesignDto design, final List<MenuItem> menu, final List<Page> pages) {
        final JsonNode text = settings.site() == null ? null : settings.site().getValue().get(SiteJson.FOOTER_TEXT);
        final List<SocialLinkDto> social = SocialService.links(settings.social());
        return FooterBlocks.fromBefore(design.footer(), menu, text, social, slugsOf(pages));
    }

    /**
     * The blocks of the footer (ticket #45): the draft for the editor preview, else what is online — a website that has none yet gets the one
     * made from its footer menu, short text and social media links (FooterBlocks), so it looks as before. Links lead where the menus lead
     * ({@code paths}: in the editor preview also to pages not online yet).
     */
    private List<FooterPart> footer(final Stored stored, final DesignDto design, final SiteLanguages languages, final Map<UUID, Map<String, String>> paths) {
        final Map<UUID, Page> byId = new HashMap<>();
        stored.pages().forEach(page -> byId.put(page.getId(), page));
        final SiteSetting saved = stored.footerBlocks();
        final JsonNode footer;
        if (saved != null && saved.getValue() != null) {
            footer = saved.getValue();
        } else {
            footer = this.footerBefore(stored.settings(), design, stored.footer(), stored.pages());
        }
        final List<FooterPart> parts = new ArrayList<>();
        for (final JsonNode block : footer.path(BlockJson.BLOCKS)) {
            final String type = block.path(BlockJson.TYPE).asString();
            final JsonNode data = block.path(BlockJson.DATA);
            final Map<String, String> texts = new LinkedHashMap<>();
            final Map<String, List<MenuLink>> links = new LinkedHashMap<>();
            final List<MenuItem> entries = new ArrayList<>();
            if (FooterJson.TYPE_LINKS.equals(type)) {
                data.path(FooterJson.LINKS).forEach(entry -> entries.add(this.footerEntry(entry, byId)));
            } else if (FooterJson.TYPE_BUTTON.equals(type)) {
                entries.add(this.footerEntry(data, byId));
            }
            for (final String view : languages.views()) {
                links.put(view, this.toLinks(entries, view, paths));
                final String text = this.text(data.path(FooterJson.TEXT), view);
                final String fallback = this.text(data.path(FooterJson.TEXT), Languages.base(view));
                if (text != null || fallback != null) {
                    texts.put(view, text != null ? text : fallback);
                }
            }
            parts.add(new FooterPart(block.path(BlockJson.ID).asString(), type, data, block.path(BlockJson.OPTIONS), texts, links));
        }
        this.withLegalPages(parts, footer.path(FooterJson.LEGAL), byId, languages, paths);
        return parts;
    }

    /** The addresses of each page in any of its languages. */
    private static Map<UUID, Collection<String>> slugsOf(final List<Page> pages) {
        final Map<UUID, Collection<String>> slugs = new HashMap<>();
        for (final Page page : pages) {
            slugs.put(page.getId(), page.getTranslations().values().stream().map(PageTranslation::getSlug).filter(Objects::nonNull).toList());
        }
        return slugs;
    }

    /**
     * A link of the footer as a menu entry, so it becomes a link as menu entries do ({@code page:<id>} or an address). A link to a page that is gone
     * or not online here gets no label, so it is left out like a button's link to such a page — its place stays, so the entries keep their numbers
     * (the editor finds an entry by it).
     */
    private MenuItem footerEntry(final JsonNode entry, final Map<UUID, Page> pages) {
        final MenuItem item = new MenuItem();
        item.setLabels(entry.path(FooterJson.LABEL));
        item.setIcon(entry.path(FooterJson.ICON).asString(null));
        final String link = entry.path(FooterJson.LINK).asString("");
        if (!Urls.isPageLink(link)) {
            item.setUrl(link);
            return item;
        }
        final Page target = pages.get(TextRules.uuidOrNull(link.substring(Urls.PAGE_PREFIX.length())));
        if (target == null) {
            item.setLabels(JsonNodeFactory.instance.objectNode());
        }
        item.setPage(target);
        return item;
    }

    /**
     * The legal notice and privacy policy are linked from every page: where a view has them online and no link of the footer leads there, they
     * are added to its last links (a column of links of their own without any).
     */
    private void withLegalPages(final List<FooterPart> parts, final JsonNode legal, final Map<UUID, Page> pages, final SiteLanguages languages,
                                final Map<UUID, Map<String, String>> paths) {
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final Page page = pages.get(TextRules.uuidOrNull(legal.path(kind).asString("")));
            if (page == null) {
                continue;
            }
            for (final String view : languages.views()) {
                final Map<String, String> targets = paths.getOrDefault(page.getId(), Map.of());
                final String href = targets.containsKey(view) ? targets.get(view) : targets.get(Languages.base(view));
                final String id = page.getId().toString();
                final boolean linked = parts.stream().filter(part -> FooterJson.TYPE_LINKS.equals(part.type()))
                        .anyMatch(part -> part.links().getOrDefault(view, List.of()).stream().anyMatch(link -> id.equals(link.pageId())));
                if (href == null || linked) {
                    continue;
                }
                final List<MenuLink> into = this.lastLinks(parts, languages, view);
                into.add(new MenuLink(this.title(page, view), href, id, null, new ArrayList<>(), false, NO_ENTRY));
            }
        }
    }

    /** The links of the last column of links in this view — a new one at the end without any. */
    private List<MenuLink> lastLinks(final List<FooterPart> parts, final SiteLanguages languages, final String view) {
        for (int index = parts.size() - 1; index >= 0; index--) {
            if (FooterJson.TYPE_LINKS.equals(parts.get(index).type())) {
                return parts.get(index).links().get(view);
            }
        }
        final Map<String, List<MenuLink>> links = new LinkedHashMap<>();
        languages.views().forEach(each -> links.put(each, new ArrayList<>()));
        // made here, not stored: no id, so the editor leaves it alone
        parts.add(new FooterPart("", FooterJson.TYPE_LINKS, JsonNodeFactory.instance.objectNode(), JsonNodeFactory.instance.objectNode(), Map.of(), links));
        return links.get(view);
    }

    /** The page's title in the view — the easy variant falls back to its language. */
    private String title(final Page page, final String view) {
        PageTranslation translation = page.getTranslations().get(view);
        if (translation == null) {
            translation = page.getTranslations().get(Languages.base(view));
        }
        if (translation == null) {
            return page.getTranslations().values().iterator().next().getTitle();
        }
        return translation.getPublishedTitle() != null ? translation.getPublishedTitle() : translation.getTitle();
    }

    /**
     * The dates of the calendar: those online; with {@code drafts} (the editor preview) all — a new date shows where it will be. Each with its
     * confirmed registrations counted against its places (ticket #31).
     */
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
        return setting.getValue().path(SiteJson.PAGE_ID).asString(null);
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
    private String homeHref(final String view, final Map<String, String> homePaths, final Routes routes) {
        if (homePaths.containsKey(view)) {
            return homePaths.get(view);
        }
        if (homePaths.containsKey(Languages.base(view))) {
            return homePaths.get(Languages.base(view));
        }
        return routes.paths().home(routes.languages().defaultLanguage());
    }

    /** A view is published if its texts are; the easy variant additionally needs its published language (slug). */
    private Map<String, String> publishedPaths(final Page page, final Routes routes) {
        final Map<String, String> result = new LinkedHashMap<>();
        for (final String view : routes.languages().views()) {
            final PageTranslation translation = page.getTranslations().get(view);
            final PageTranslation base = page.getTranslations().get(Languages.base(view));
            if (translation == null || !translation.isPublished() || base == null || !base.isPublished()) {
                continue;
            }
            result.put(view, routes.of(page, base.getSlug(), view));
        }
        return result;
    }

    /** Every view the page has texts in (published or not) — for the menus of the editor preview. */
    private Map<String, String> draftPaths(final Page page, final Routes routes) {
        final Map<String, String> result = new LinkedHashMap<>();
        for (final String view : routes.languages().views()) {
            final PageTranslation base = page.getTranslations().get(Languages.base(view));
            if (page.getTranslations().get(view) == null || base == null || base.getSlug() == null && !routes.isHome(page)) {
                continue;
            }
            result.put(view, routes.of(page, base.getSlug(), view));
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
        if (value == null || !value.isString() || value.asString().isBlank()) {
            return null;
        }
        return value.asString();
    }
}
