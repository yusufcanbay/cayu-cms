package de.cayu.cms.core.wordpress.control;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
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
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.wordpress.boundary.ImportReportDto;

/**
 * Takes pages and posts of a WordPress export over as drafts (never online by themselves) in the site's default
 * language: content as CaYu blocks ({@link HtmlToBlocks}), images loaded once from the old site
 * ({@link ImageDownloader}) and prepared like uploads, with WordPress' alt texts; a post's featured image goes on top.
 * Addresses stay where possible (a taken one gets "-2"). Menus, comments, categories and plugins are not taken over.
 */
@ApplicationScoped
public class WordPressImportService {

    /** Statuses of content worth taking over — not trash, auto-drafts or revisions. */
    private static final int SLUG_LENGTH = 200;
    private static final Set<String> STATUSES = Set.of("publish", "draft", "pending", "future", "private");
    /**
     * WordPress' scaled copies: "-", width "x" height, then the ending (group 1) at the end of the address.
     * "praxis-1024x683.png" → "praxis.png", "team-2024.png" ✗ (no "x").
     */
    private static final Pattern SIZE_SUFFIX = Pattern.compile("-\\d+x\\d+(\\.[A-Za-z0-9]+)$");
    private static final int MAX_WARNINGS = 200;

    @Inject
    PageService pageService;

    @Inject
    PageRepository pageRepository;

    @Inject
    MediaService mediaService;

    @Inject
    ImageDownloader imageDownloader;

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
        // each image later goes back to this context, so it is kept for the whole import
        final Context context = Vertx.currentContext();
        return Workers.blocking(context, () -> this.parsed(file))
                .flatMap(export -> this.prepare(export, context))
                // outside that session: pages and media open their own transactions
                .flatMap(Run::start);
    }

    /** Language and the addresses already used — in one session, closed before pages and media are made. */
    @WithSession
    Uni<Run> prepare(final WxrExport export, final Context context) {
        return this.siteSettingsService.find(SiteSettingsService.SITE)
                .flatMap(site -> this.pageRepository.findAllSorted(null)
                        .map(pages -> new Run(export, this.siteSettingsService.toLanguages(site).defaultLanguage(),
                                takenSlugs(pages), context)));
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
        private final String oldHost;
        private final Map<Long, WxrExport.Item> attachments = new HashMap<>();
        private final Map<String, WxrExport.Item> attachmentsByUrl = new HashMap<>();
        /** original image address → medium id (null: could not be taken over) */
        private final Map<String, String> media = new HashMap<>();
        private final List<String> warnings = new ArrayList<>();
        private int pages;
        private int posts;
        private int skipped;

        Run(final WxrExport export, final String language, final Map<PageType, Set<String>> taken, final Context context) {
            this.export = export;
            this.language = language;
            this.taken = taken;
            this.context = context;
            this.oldHost = host(export.baseSiteUrl());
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
            final Set<String> images = new LinkedHashSet<>();
            content.forEach(item -> images.addAll(this.imagesOf(item)));
            return Multi.createFrom().iterable(images)
                    .onItem().transformToUniAndConcatenate(this::takeOverImage)
                    .collect().asList()
                    .flatMap(ignored -> Multi.createFrom().iterable(content)
                            .onItem().transformToUniAndConcatenate(this::takeOverItem)
                            .collect().asList())
                    .map(ignored -> new ImportReportDto(this.pages, this.posts,
                            (int) this.media.values().stream().filter(Objects::nonNull).count(), this.skipped,
                            this.warnings.size() > MAX_WARNINGS ? this.warnings.subList(0, MAX_WARNINGS) : this.warnings))
                    .invoke(report -> Log.infof("WordPress import: %d pages, %d posts, %d images, %d warnings",
                            report.pages(), report.posts(), report.media(), report.warnings().size()));
        }

        /** Original addresses of the images the item shows (scaled copies point to their original). */
        private Set<String> imagesOf(final WxrExport.Item item) {
            final Set<String> images = new LinkedHashSet<>();
            if (item.thumbnailId() != null && this.attachments.containsKey(item.thumbnailId())) {
                images.add(this.attachments.get(item.thumbnailId()).attachmentUrl());
            }
            Jsoup.parseBodyFragment(item.content(), this.export.baseSiteUrl() == null ? "" : this.export.baseSiteUrl())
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
                                .invoke(created -> this.media.put(url, created.id().toString()))
                                .onFailure().recoverWithItem(_ -> {
                                    this.media.put(url, null);
                                    return null;
                                })
                                .replaceWithVoid();
                    });
        }

        private Uni<Void> takeOverItem(final WxrExport.Item item) {
            final PageType type = item.isPost() ? PageType.POST : PageType.PAGE;
            final String title = item.title().isBlank() ? SiteTexts.messages(this.language).importUntitled() : item.title();
            final HtmlToBlocks.Result converted = HtmlToBlocks.convert(item.content(), this.language,
                    this.export.baseSiteUrl(), url -> this.media.get(this.original(url)));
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
            final String slug = this.freeSlug(type, item);
            final PageCreateDto dto = new PageCreateDto(type, Map.of(this.language, new TranslationDto(slug, cut(title, 255), null)),
                    content, null);
            return WordPressImportService.this.pageService.create(dto, item.date())
                    .invoke(_ -> {
                        if (type == PageType.POST) {
                            this.posts++;
                        } else {
                            this.pages++;
                        }
                    })
                    .replaceWithVoid()
                    .onFailure().recoverWithItem(failure -> {
                        this.warn(title, "nicht übernommen (" + reason(failure) + ")");
                        return null;
                    });
        }

        private String thumbnailId(final WxrExport.Item item) {
            final WxrExport.Item attachment = item.thumbnailId() == null ? null : this.attachments.get(item.thumbnailId());
            return attachment == null ? null : this.media.get(attachment.attachmentUrl());
        }

        /** WordPress' address (decoded, made safe), else from the title; a taken one gets -2, -3 … */
        private String freeSlug(final PageType type, final WxrExport.Item item) {
            String base = slugify(URLDecoder.decode(item.slug().replace("+", "%2B"), StandardCharsets.UTF_8));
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

        private void warn(final String title, final String warning) {
            this.warnings.add("„" + title + "“: " + warning);
        }
    }

    /** "Über uns!" → "ueber-uns" — the address rule of CaYu (a-z, 0-9, single hyphens); may be empty. */
    static String slugify(final String text) {
        return TextRules.slug(text, SLUG_LENGTH);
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

    private static String cut(final String text, final int length) {
        return text.length() <= length ? text : text.substring(0, length);
    }
}
