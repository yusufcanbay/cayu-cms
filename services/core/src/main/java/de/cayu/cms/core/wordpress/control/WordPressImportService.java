package de.cayu.cms.core.wordpress.control;

import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.WebApplicationException;

import org.jsoup.Jsoup;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Context;
import io.vertx.core.Vertx;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.wordpress.boundary.ImportReportDto;
import de.cayu.cms.core.wordpress.boundary.ImportWarningDto;

/**
 * Takes pages and posts of a WordPress export over as drafts (never online by themselves) in the site's default
 * language: content as CaYu blocks ({@link HtmlToBlocks}), images loaded once from the old site
 * ({@link ImageDownloader}) and prepared like uploads, with WordPress' alt texts; a post's featured image goes on top.
 * Addresses stay where possible (a taken one gets "-2"). Menus, comments, categories and plugins are not taken over.
 */
@ApplicationScoped
public class WordPressImportService {

    /** Key of a page or post by its WordPress id in the addresses ("p=12"), for links like "?p=12" or "?page_id=12". */
    private static final String ID_QUERY = "p=";
    private static final Set<String> ID_PARAMETERS = Set.of("p", "page_id");

    /** Statuses of content worth taking over — not trash, auto-drafts or revisions. */
    private static final Set<String> STATUSES = Set.of("publish", "draft", "pending", "future", "private");
    /**
     * WordPress' scaled copies: "-", width "x" height, then the ending (group 1) at the end of the address.
     * "praxis-1024x683.png" → "praxis.png", "team-2024.png" ✗ (no "x").
     */
    private static final Pattern SIZE_SUFFIX = Pattern.compile("-\\d+x\\d+(\\.[A-Za-z0-9]+)$");
    /** At most this many notes in the report of an import — more nobody reads. */
    private static final int MAX_WARNINGS = 200;
    /**
     * Images loaded at most in one import: a small website has some hundred; each may take a while (ImageDownloader), so a prepared export with
     * endless addresses must not hold the import for days. The rest is reported as not taken.
     */
    static final int MAX_IMAGES = 1000;

    /** Whether one more image may be loaded after {@code tried} of them. */
    static boolean mayLoadAnother(final int tried) {
        return tried < MAX_IMAGES;
    }

    @Inject
    PageService pageService;

    @Inject
    PageRepository pageRepository;

    @Inject
    MediaService mediaService;

    @Inject
    ImageDownloader imageDownloader;

    @Inject
    MenuService menuService;

    @Inject
    FooterService footerService;

    @Inject
    SiteSettingsService siteSettingsService;

    private WxrExport parsed(final Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return WxrParser.parse(in);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Reads the uploaded export and takes it over. */
    public Uni<ImportReportDto> importFile(final Path file) {
        return this.importFile(file, ConcurrentHashMap.newKeySet());
    }

    /** The same; {@code made} gets the id of each medium made — also when the import fails afterwards. */
    public Uni<ImportReportDto> importFile(final Path file, final Set<UUID> made) {
        // each image later goes back to this context, so it is kept for the whole import
        final Context context = Vertx.currentContext();
        return Workers.blocking(context, () -> this.parsed(file))
                .flatMap(export -> this.prepare(export, context, made))
                // outside that session: pages and media open their own transactions
                .flatMap(Run::start);
    }

    /** Language and the addresses already used — in one session, closed before pages and media are made. */
    @WithSession
    Uni<Run> prepare(final WxrExport export, final Context context, final Set<UUID> made) {
        return this.siteSettingsService.find(SiteSettingsService.SITE)
                .flatMap(site -> this.pageRepository.findAllSorted(null)
                        .map(pages -> new Run(export, this.siteSettingsService.toLanguages(site).defaultLanguage(),
                                takenSlugs(pages), context, made)));
    }

    /** Addresses already used per kind (pages and posts live in different paths). */
    private static Map<PageType, Set<String>> takenSlugs(final List<Page> pages) {
        final Map<PageType, Set<String>> taken = new HashMap<>();
        taken.put(PageType.PAGE, SitePaths.reservedForPages());
        taken.put(PageType.POST, new HashSet<>());
        for (final Page page : pages) {
            for (final PageTranslation translation : page.getTranslations().values()) {
                if (translation.getSlug() != null) {
                    taken.get(page.getType()).add(translation.getSlug());
                }
            }
        }
        return taken;
    }

    /** One import: images first (each once), then pages and posts in the order of the export. */
    final class Run {

        private final WxrExport export;
        private final String language;
        private final Map<PageType, Set<String>> taken;
        private final Context context;
        /** The ids of the media made by this import. */
        private final Set<UUID> made;
        private final String oldHost;
        private final Map<Long, WxrExport.Item> attachments = new HashMap<>();
        private final Map<String, WxrExport.Item> attachmentsByUrl = new HashMap<>();
        /** original image address → medium id (null: could not be taken over) */
        private final Map<String, String> media = new HashMap<>();
        /** How many images were asked for so far (MAX_IMAGES). */
        private int imagesTried;
        private final List<ImportWarningDto> warnings = new ArrayList<>();
        /** The address each page and post gets here — given before any is made, so links between them can point to it. */
        private final Map<WxrExport.Item, String> slugs = new HashMap<>();
        /** The old address of a page or post (its path, "/2010/09/10/gallery/") or "p=<id>" → its address here. */
        private final Map<String, String> addresses = new HashMap<>();
        /** The same old addresses → the WordPress id of the page or post (for the menus, which point to pages, not addresses). */
        private final Map<String, Long> oldIds = new HashMap<>();
        /** WordPress id → the page or post it became here. */
        private final Map<Long, WxrMenus.Page> created = new HashMap<>();
        private int pages;
        private int posts;
        private int skipped;
        private int menus;

        Run(final WxrExport export, final String language, final Map<PageType, Set<String>> taken, final Context context, final Set<UUID> made) {
            this.export = export;
            this.language = language;
            this.taken = taken;
            this.context = context;
            this.made = made;
            this.oldHost = host(export.siteUrl());
            for (final WxrExport.Item item : export.items()) {
                if (item.isAttachment() && item.attachmentUrl() != null) {
                    this.attachments.put(item.id(), item);
                    this.attachmentsByUrl.put(item.attachmentUrl(), item);
                }
            }
        }

        Uni<ImportReportDto> start() {
            final List<WxrExport.Item> content = this.export.items().stream()
                    .filter(item -> (item.isPage() || item.isPost()) && STATUSES.contains(item.status()))
                    .toList();
            this.skipped = (int) this.export.items().stream()
                    .filter(item -> (item.isPage() || item.isPost()) && !STATUSES.contains(item.status())).count();
            content.forEach(this::addressed);
            // reading the HTML of every item is work for a worker thread, not for the event loop
            final Uni<Set<String>> found = Workers.blocking(this.context, () -> this.imagesOf(content));
            return found
                    .onItem().transformToMulti(images -> Multi.createFrom().iterable(images))
                    .onItem().transformToUniAndConcatenate(this::takeOverImage)
                    .collect().asList()
                    .flatMap(ignored -> Multi.createFrom().iterable(content)
                            .onItem().transformToUniAndConcatenate(this::takeOverItem)
                            .collect().asList())
                    .chain(ignored -> this.menusTakenOver())
                    .map(ignored -> new ImportReportDto(this.pages, this.posts,
                            (int) this.media.values().stream().filter(Objects::nonNull).count(), this.menus, this.skipped,
                            this.warnings.size() > MAX_WARNINGS ? this.warnings.subList(0, MAX_WARNINGS) : this.warnings, WxrColors.of(this.export.items()), this.export.title(), null))
                    .invoke(report -> Log.infof("WordPress import: %d pages, %d posts, %d images, %d warnings",
                            report.pages(), report.posts(), report.media(), report.warnings().size()));
        }

        /** The page or post gets its address here; its old ones (the path of its link, ?p= / ?page_id= with its id) lead to it. */
        private void addressed(final WxrExport.Item item) {
            final PageType type = item.isPost() ? PageType.POST : PageType.PAGE;
            final String slug = this.freeSlug(type, item);
            this.slugs.put(item, slug);
            final String address = SitePaths.of(this.language).of(type, slug, this.language);
            this.known(ID_QUERY + item.id(), address, item);
            final URI link = uri(item.link());
            if (link != null && link.getRawPath() != null) {
                this.known(pathKey(link.getRawPath()), address, item);
            }
            // a draft has no address of its own in WordPress ("?page_id=12"), yet links may name the one it gets: "/kontakt/" (the usual "/%postname%/")
            if (!item.slug().isBlank()) {
                this.addresses.putIfAbsent(pathKey("/" + item.slug() + "/"), address);
                this.oldIds.putIfAbsent(pathKey("/" + item.slug() + "/"), item.id());
            }
        }

        private void known(final String key, final String address, final WxrExport.Item item) {
            this.addresses.put(key, address);
            this.oldIds.put(key, item.id());
        }

        /** The WordPress id of the page or post an address of the old site names; 0: of the old site, but none of them; null: another site. */
        private Long oldIdOf(final String url) {
            final URI link = uri(url);
            if (link == null || link.getHost() == null || this.oldHost == null || !withoutWww(link.getHost()).equals(withoutWww(this.oldHost))) {
                return null;
            }
            final String key = this.keyOf(link);
            if (key == null) {
                return 0L;
            }
            return this.oldIds.getOrDefault(key, 0L);
        }

        /** Where a link to the old site leads here: by ?p= / ?page_id=, else by its path; null: to nothing that came along. */
        private String addressOf(final URI link) {
            final String key = this.keyOf(link);
            // the start page of the old site is the start page here
            if (key == null) {
                return "/";
            }
            return this.addresses.get(key);
        }

        /** The key of a link to the old site in the addresses: "p=<id>" for ?p= / ?page_id=, else its path; null for the start page. */
        private String keyOf(final URI link) {
            final String query = link.getRawQuery() == null ? "" : link.getRawQuery();
            for (final String part : query.split("&")) {
                final int equals = part.indexOf('=');
                if (equals > 0 && ID_PARAMETERS.contains(part.substring(0, equals))) {
                    return ID_QUERY + part.substring(equals + 1);
                }
            }
            if (link.getRawPath() == null || link.getRawPath().isEmpty() || "/".equals(link.getRawPath())) {
                return null;
            }
            return pathKey(link.getRawPath());
        }

        /** Original addresses of the images the items show. */
        private Set<String> imagesOf(final List<WxrExport.Item> items) {
            final Set<String> images = new LinkedHashSet<>();
            items.forEach(item -> images.addAll(this.imagesOf(item)));
            return images;
        }

        /** Original addresses of the images the item shows (scaled copies point to their original). */
        private Set<String> imagesOf(final WxrExport.Item item) {
            final Set<String> images = new LinkedHashSet<>();
            if (item.thumbnailId() != null && this.attachments.containsKey(item.thumbnailId())) {
                images.add(this.attachments.get(item.thumbnailId()).attachmentUrl());
            }
            Jsoup.parseBodyFragment(item.content(), this.export.siteUrl() == null ? "" : this.export.siteUrl())
                    .select("img[src]").forEach(img -> images.add(this.original(img.absUrl(HtmlToBlocks.SRC).isEmpty()
                            ? img.attr(HtmlToBlocks.SRC) : img.absUrl(HtmlToBlocks.SRC))));
            return images;
        }

        private String original(final String url) {
            if (this.attachmentsByUrl.containsKey(url)) {
                return url;
            }
            final String withoutSize = SIZE_SUFFIX.matcher(url).replaceFirst("$1");
            return this.attachmentsByUrl.containsKey(withoutSize) ? withoutSize : url;
        }

        private Uni<Void> takeOverImage(final String url) {
            if (!mayLoadAnother(this.imagesTried)) {
                this.media.put(url, null);
                return Uni.createFrom().voidItem();
            }
            this.imagesTried++;
            return Workers.blocking(this.context, () -> WordPressImportService.this.imageDownloader.download(url, this.oldHost))
                    .flatMap(bytes -> {
                        if (bytes == null) {
                            this.media.put(url, null);
                            return Uni.createFrom().voidItem();
                        }
                        final WxrExport.Item attachment = this.attachmentsByUrl.get(url);
                        final Map<String, String> alt;
                        if (attachment != null && attachment.altText() != null) {
                            alt = Map.of(this.language, attachment.altText());
                        } else {
                            alt = Map.of();
                        }
                        return WordPressImportService.this.mediaService.create(bytes, fileName(url), alt)
                                .invoke(created -> {
                                    this.made.add(created.id());
                                    this.media.put(url, created.id().toString());
                                })
                                .onFailure().recoverWithItem(failure -> {
                                    // refused (no picture CaYu takes): common, the report says so. Anything else is a fault here, not of the old website.
                                    if (!(failure instanceof ClientErrorException)) {
                                        Log.warnf(failure, "WordPress import: an image could not be stored");
                                    }
                                    this.media.put(url, null);
                                    return null;
                                })
                                .replaceWithVoid();
                    });
        }

        private Uni<Void> takeOverItem(final WxrExport.Item item) {
            // the HTML to blocks on a worker thread: a long page takes a while, the event loop serves others meanwhile
            final Uni<HtmlToBlocks.Result> conversion = Workers.blocking(this.context, () -> HtmlToBlocks.convert(item.content(), this.language,
                    this.export.siteUrl(), url -> this.media.get(this.original(url)), this::addressOf));
            return conversion.flatMap(converted -> this.takeOverItem(item, converted));
        }

        private Uni<Void> takeOverItem(final WxrExport.Item item, final HtmlToBlocks.Result converted) {
            final PageType type = item.isPost() ? PageType.POST : PageType.PAGE;
            final String title = item.title().isBlank() ? SiteTexts.messages(this.language).importUntitled() : item.title();
            final ArrayNode blocks = JsonNodeFactory.instance.arrayNode();
            final String thumbnail = this.thumbnailId(item);
            if (thumbnail != null) {
                final ObjectNode image = blocks.addObject().put(BlockJson.TYPE, Components.IMAGE).put(BlockJson.ID, "wp0");
                image.putObject(BlockJson.DATA).put(Components.FIELD_IMAGE, thumbnail);
            }
            blocks.addAll(converted.blocks());
            converted.warnings().forEach(warning -> this.warn(title, warning));
            final ObjectNode content = JsonNodeFactory.instance.objectNode();
            content.set(BlockJson.BLOCKS, blocks);
            final String slug = this.slugs.get(item);
            final PageCreateDto dto = new PageCreateDto(type, Map.of(this.language, new TranslationDto(slug, cut(title, 255), null)),
                    content, null, null);
            return WordPressImportService.this.pageService.create(dto, item.date())
                    .invoke(page -> this.created.put(item.id(), new WxrMenus.Page(page.id(), title)))
                    .invoke(_ -> {
                        if (type == PageType.POST) {
                            this.posts++;
                        } else {
                            this.pages++;
                        }
                    })
                    .replaceWithVoid()
                    .onFailure().recoverWithItem(failure -> {
                        this.warn(title, ImportWarning.PAGE_NOT_TAKEN.with(Map.of(ImportWarning.REASON, reason(failure))));
                        return null;
                    });
        }

        /** The menus (of classic themes and of block themes) — each only into an empty one: a menu made in CaYu stays as it is. */
        private Uni<Void> menusTakenOver() {
            final Uni<List<WxrExport.Item>> found = Workers.blocking(this.context, this::menuEntries);
            return found.flatMap(this::menusTakenOver);
        }

        /** Entries of classic menus and of navigation blocks (read from their HTML: worker thread). */
        private List<WxrExport.Item> menuEntries() {
            final List<WxrExport.Item> entries = new ArrayList<>(this.export.items());
            entries.addAll(WxrNavigation.entries(this.export.items()));
            return entries;
        }

        private Uni<Void> menusTakenOver(final List<WxrExport.Item> entries) {
            final WxrMenus.Result menus = WxrMenus.of(entries, this.created, this::oldIdOf, this.language);
            menus.warnings().forEach(warning -> this.warnings.add(warning));
            return Multi.createFrom().iterable(menus.menus().entrySet())
                    .onItem().transformToUniAndConcatenate(menu -> this.menuTakenOver(menu.getKey(), menu.getValue()))
                    .collect().last()
                    .chain(() -> this.socialTakenOver(menus.social()))
                    .replaceWithVoid();
        }

        /** The links of the social menu become the website's social media links — like a menu only where there are none yet. */
        private Uni<Void> socialTakenOver(final List<SocialLinkDto> links) {
            if (links.isEmpty()) {
                return Uni.createFrom().voidItem();
            }
            final Uni<Boolean> taken = WordPressImportService.this.footerService.takeSocialIfNone(links);
            return taken.invoke(done -> {
                if (done) {
                    this.menus++;
                } else {
                    this.warnings.add(ImportWarning.SOCIAL_HAS_ENTRIES.with(Map.of()));
                }
            }).replaceWithVoid();
        }

        private Uni<Void> menuTakenOver(final Menu menu, final List<MenuItemDto> items) {
            if (items.isEmpty()) {
                return Uni.createFrom().voidItem();
            }
            final Uni<List<MenuItemDto>> existing = WordPressImportService.this.menuService.find(menu);
            return existing.flatMap(found -> {
                if (!found.isEmpty()) {
                    this.warnings.add(ImportWarning.MENU_HAS_ENTRIES.with(Map.of(ImportWarning.MENU, menu.name())));
                    return Uni.createFrom().voidItem();
                }
                return WordPressImportService.this.menuService.replace(menu, items)
                        .invoke(_ -> this.menus++)
                        .replaceWithVoid()
                        .onFailure().recoverWithItem(failure -> {
                            this.warnings.add(ImportWarning.MENU_FAILED.with(Map.of(ImportWarning.MENU, menu.name(), ImportWarning.REASON, reason(failure))));
                            return null;
                        });
            });
        }

        private String thumbnailId(final WxrExport.Item item) {
            final WxrExport.Item attachment = item.thumbnailId() == null ? null : this.attachments.get(item.thumbnailId());
            return attachment == null ? null : this.media.get(attachment.attachmentUrl());
        }

        /** WordPress' address (decoded, made safe), else from the title; a taken one gets -2, -3 … */
        private String freeSlug(final PageType type, final WxrExport.Item item) {
            String base = slugify(decoded(item.slug()));
            if (base.isEmpty()) {
                base = slugify(item.title());
            }
            if (base.isEmpty()) {
                final SiteMessages texts = SiteTexts.messages(this.language);
                base = switch (type) {
                    case POST -> texts.importPostSlug();
                    case PAGE -> texts.importPageSlug();
                };
            }
            String slug = base;
            for (int number = 2; this.taken.get(type).contains(slug); number++) {
                slug = base + "-" + number;
            }
            this.taken.get(type).add(slug);
            return slug;
        }

        /** The warning, with the page it is on. */
        private void warn(final String title, final ImportWarningDto warning) {
            final Map<String, String> values = new LinkedHashMap<>(warning.values());
            values.put(ImportWarning.PAGE, title);
            this.warnings.add(new ImportWarningDto(warning.kind(), values));
        }
    }

    /** WordPress' address as text: "%c3%bcber-uns" → "über-uns"; one with a "%" that begins no sign ("100%-bio") is taken as it is written. */
    private static String decoded(final String slug) {
        try {
            // a "+" stands for itself here, not for a space
            return URLDecoder.decode(slug.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (final IllegalArgumentException _) {
            // not encoded: the address is made of the text itself
            return slug;
        }
    }

    /** "Über uns!" → "ueber-uns" — the address rule of CaYu (a-z, 0-9, single hyphens); may be empty. */
    static String slugify(final String text) {
        return TextRules.slug(text, TranslationDto.MAX_SLUG);
    }

    private static String fileName(final String url) {
        final String path = URI.create(url).getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String reason(final Throwable failure) {
        if (failure instanceof WebApplicationException web && web.getResponse().getEntity() instanceof ErrorDto error) {
            return error.code();
        }
        return failure.getClass().getSimpleName();
    }

    private static String host(final String url) {
        try {
            return url == null ? null : URI.create(url).getHost();
        } catch (final IllegalArgumentException _) {
            // a broken address in the export: no host, so the image is not taken as one of the old website
            return null;
        }
    }

    /** An address of the old site, null if broken. */
    private static URI uri(final String url) {
        if (url == null) {
            return null;
        }
        try {
            return URI.create(url.strip());
        } catch (final IllegalArgumentException _) {
            // a broken address in the export: links to it cannot be told apart, they become text
            return null;
        }
    }

    /** "/Ueber-Uns" and "/ueber-uns/" are the same page in WordPress. */
    private static String pathKey(final String path) {
        final String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith("/") ? lower : lower + "/";
    }

    private static String withoutWww(final String host) {
        final String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }

    private static String cut(final String text, final int length) {
        return text.length() <= length ? text : text.substring(0, length);
    }
}
