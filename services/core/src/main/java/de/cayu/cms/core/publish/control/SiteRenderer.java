package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Collator;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import io.quarkus.logging.Log;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Location;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.component.control.RichTextSanitizer;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.media.control.ImageCrops.Crop;
import de.cayu.cms.core.media.control.ImageCrops;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.setting.boundary.Background;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.Footer;
import de.cayu.cms.core.setting.boundary.Nav;
import de.cayu.cms.core.setting.boundary.Portraits;
import de.cayu.cms.core.setting.boundary.Width;
import de.cayu.cms.core.setting.boundary.Scheme;
import de.cayu.cms.core.setting.control.CustomPalette;

/**
 * Renders a {@link SiteModel} with the selected theme into the files of the public website (relative path →
 * bytes). All output is escaped by Qute; only rendered blocks and sanitized formatted text are inserted raw.
 *
 * <p>A theme lives in {@code services/themes/<theme>/}: {@code layout.html}, {@code blocks/<type>.html},
 * {@code theme.css}.</p>
 */
@ApplicationScoped
public class SiteRenderer {

    /**
     * How a page is rendered: the public website, or the editor preview (marks on, assets and media served by the admin API).
     * {@code keepsPageLinks}: links to pages in formatted text stay {@code page:<id>} — the editor saves a text as it stands in the page,
     * so there they must not turn into fixed addresses. {@code webp}: images also offer their WebP files — not through the admin API,
     * which serves the stored JPEG/PNG only.
     */
    record Mode(EditMarks edit, String assetBase, String mediaBase, boolean keepsPageLinks, boolean webp) {
    }

    private static final String PREVIEW_ASSETS = "/api/admin/preview/assets/";
    private static final String PREVIEW_MEDIA = "/api/admin/preview/media/";

    static final Mode PUBLIC = new Mode(EditMarks.OFF, "/assets/", "/media/", false, true);
    static final Mode PREVIEW = new Mode(EditMarks.ON, PREVIEW_ASSETS, PREVIEW_MEDIA, true, false);
    /** For the accessibility check: the blocks marked like in the editor, the links as visitors get them. */
    static final Mode CHECK = new Mode(EditMarks.ON, PREVIEW_ASSETS, PREVIEW_MEDIA, false, false);
    /** A draft as the website will show it — no edit marks, no empty fields to fill in (design preview), files through the admin API. */
    static final Mode AS_ON_WEBSITE = new Mode(EditMarks.OFF, PREVIEW_ASSETS, PREVIEW_MEDIA, false, false);

    /** Block type that lists posts — the blog index of each view is rendered with it. */
    /** Files and folders of the website and of the theme. */
    private static final String INDEX_HTML = "index.html";
    private static final String INDEX_JSON = "index.json";
    private static final String ASSETS = "assets/";
    private static final String MEDIA_FILES = "media/";
    private static final String THEMES = "themes/";
    private static final String TOKENS_CSS = "design-system/css/tokens.css";
    private static final String FONT_FILES = "design-system/fonts/";
    private static final String WEBP_ENDING = ".webp";
    /** Templates of a theme: the page around everything, one per block type ("blocks/text"), the search page. */
    private static final String LAYOUT = "layout";
    private static final String BLOCK_TEMPLATES = "blocks/";
    private static final String SEARCH_TEMPLATE = "search";
    /** The form block and its field with the form's id. */
    /** Latest posts: the posts chosen by hand (ids). */
    /** An entry of the opening hours: weekday, from, to — handed on to the footer with the same names. */
    private static final String DAY = "day";
    private static final String FROM = "from";
    private static final String TO = "to";
    /** Blog index: every post (the block itself offers 3, 6 or 9). */
    private static final int ALL_POSTS = 10_000;
    /** Type of a block, used as the name of its template file: small letters, digits, "-". "text-image" ✓, "../x" ✗. */
    private static final Pattern BLOCK_TYPE = Pattern.compile("^[a-z0-9-]{1,50}$");
    /**
     * A link to a page in sanitized formatted text, as the sanitizer writes it, in four parts (below; two are needed twice).
     * {@code <a href="page:0190…" rel="noopener">Kontakt</a>} ✓.
     */
    private static final Pattern PAGE_LINK_TAG = Pattern.compile("(<a href=\")page:([0-9a-f-]{36})(\"[^>]*>)(.*?)</a>", Pattern.DOTALL);
    /** {@code <a href="} */
    private static final int LINK_OPENING = 1;
    /** The id of the page after "page:". */
    private static final int LINK_PAGE_ID = 2;
    /** The rest of the opening tag: {@code " rel="noopener">}. */
    private static final int LINK_REST_OF_TAG = 3;
    /** The linked text — the shortest up to {@code </a>}, also over line breaks. */
    private static final int LINK_TEXT = 4;
    /** Characters not safe in a file name of a download: all but letters, digits, ".", "_", "-" (each becomes "-"). */
    private static final Pattern UNSAFE_FILE_CHARS = Pattern.compile("[^A-Za-z0-9._-]");
    private static final int SRC_MAX_WIDTH = 1600;
    /** Length of a UUID — what comes after it in the used media is a section ({@code -crop-…}). */
    private static final int MEDIA_ID_LENGTH = 36;
    private static final int LOGO_WIDTH = 480;
    /** The only script of the public site, on the search page. */
    private static final String SEARCH_SCRIPT = "search.js";
    /** Steps and conditions of forms — only on pages with such a form. */
    private static final String FORMS_SCRIPT = "forms.js";
    /** Text per page in the search index — enough to be found, small enough to load quickly. */
    private static final int SEARCH_TEXT_LENGTH = 3000;
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    @Inject
    Engine engine;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    ImageCrops imageCrops;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ThemeRegistry themeRegistry;

    @Inject
    ComponentValidator componentValidator;

    /** What every website gets from the design system — read once at the start (loadDesignSystemAssets). */
    private List<String> designSystemAssets;

    @Location("site/sitemap.xml")
    Template sitemap;

    /** Hash of tokens.css + theme.css per theme — files of the application, unchanged while it runs. */
    private final Map<String, String> themeAssetHashes = new ConcurrentHashMap<>();

    public SiteFiles render(final SiteModel model) {
        final String theme = this.themeOf(model);
        final Template layout = this.template(theme, LAYOUT);
        final Set<String> usedMedia = new LinkedHashSet<>();
        final Map<String, byte[]> files = new LinkedHashMap<>();
        for (final PageView page : model.pages()) {
            final String file = page.path().substring(1) + INDEX_HTML;
            if (files.containsKey(file)) {
                Log.warnf("page path %s used twice, second page skipped", page.path());
                continue;
            }
            files.put(file, this.utf8(this.renderPage(model, theme, layout, page, usedMedia, PUBLIC)));
        }
        this.renderBlogIndexes(model, theme, layout, files);
        // after all pages: the search index is made from their HTML
        this.renderSearch(model, theme, layout, files);
        files.put("404.html", this.utf8(this.renderNotFound(model, layout)));
        this.renderFrames(model, layout, files);
        this.renderFormResults(model, layout, files);
        files.put("sitemap.xml", this.utf8(this.renderSitemap(model)));
        files.put("robots.txt", this.utf8(this.robotsTxt(model)));
        for (final String asset : this.designSystemAssets) {
            files.put(ASSETS + asset, this.readAsset(asset));
        }
        files.put(ASSETS + SiteAssets.THEME_CSS, this.themeCss(theme));
        files.put(ASSETS + SEARCH_SCRIPT, this.readAsset(SEARCH_SCRIPT));
        files.put(ASSETS + FORMS_SCRIPT, this.readAsset(FORMS_SCRIPT));
        files.put(ASSETS + SiteAssets.DESIGN_CSS, this.utf8(this.designCss(model.design())));
        final MediaFile logo = this.logo(model);
        if (logo != null) {
            usedMedia.add(logo.id());
        }
        final Map<String, Path> media = new LinkedHashMap<>();
        for (final String used : usedMedia) {
            // "<id>" or "<id>-crop-…": a section of the medium (see resolveCrop)
            final MediaFile file = model.media().get(used.substring(0, Math.min(used.length(), MEDIA_ID_LENGTH)));
            final Crop crop = used.length() > MEDIA_ID_LENGTH ? Crop.ofName(used) : null;
            if (crop != null) {
                this.addCrop(file, crop, media);
            } else {
                this.addMedia(file, media);
            }
        }
        return new SiteFiles(files, media);
    }

    /**
     * tokens.css with the font files it names and their licences (fonts/index.json of the design system — a font is added there, not here); a
     * visitor's browser loads only the font in use.
     */
    @PostConstruct
    void loadDesignSystemAssets() {
        final List<String> fonts = Resources.readIndex(this.objectMapper, SiteAssets.resource(FONT_FILES));
        final List<String> assets = new ArrayList<>();
        assets.add(TOKENS_CSS);
        fonts.forEach(font -> assets.add(FONT_FILES + font));
        this.designSystemAssets = List.copyOf(assets);
    }

    /**
     * The colours chosen in the design settings: the checked palette ({@code design-system/css/colors/<key>.css}, the other variants
     * {@code <key>-vivid.css}, {@code <key>-brand.css}) or the own colour the admin computed. Corners and font are classes of {@code <html>}
     * (htmlClasses), their CSS is in tokens.css — no CSS is written here.
     */
    public String designCss(final DesignDto design) {
        final Scheme scheme = Objects.requireNonNullElse(design.scheme(), Scheme.CALM);
        if (design.usesComputedPalettes()) {
            // an own colour or an accent colour: the checked palettes the admin computed
            return CustomPalette.css(design.customPalettes(), scheme);
        }
        // the calm palette is the plain file (blue.css), the others carry their name (blue-vivid.css, blue-brand.css)
        final String suffix = switch (scheme) {
            case CALM -> "";
            case VIVID, BRAND -> "-" + scheme.key();
        };
        final String palette = design.color() + suffix;
        return new String(this.readAsset(SiteAssets.COLORS + palette + ".css"), StandardCharsets.UTF_8);
    }

    /**
     * Classes of {@code <html>} from the design: corners and font. On {@code <html>}, not {@code <body>}: the typescale tokens on {@code :root} are
     * made from the typeface tokens and would not follow a change further down (tokens.css).
     */
    private static String htmlClasses(final DesignDto design) {
        return design.corners().htmlClass() + " " + design.font().htmlClass();
    }

    /**
     * Classes of {@code <body>} from the design: menu, background, shape of portraits and width (each only when chosen), sticky header —
     * the themes and palettes style them (design-choices.json).
     */
    private static String bodyClasses(final DesignDto design) {
        final List<String> classes = new ArrayList<>(List.of(CoreClasses.BODY, design.nav().bodyClass(),
                Objects.requireNonNullElse(design.background(), Background.TINTED).bodyClass()));
        final Portraits portraits = Objects.requireNonNullElse(design.portraits(), Portraits.THEME);
        if (portraits != Portraits.THEME) {
            classes.add(portraits.bodyClass());
        }
        final Width width = Objects.requireNonNullElse(design.width(), Width.NORMAL);
        if (width != Width.NORMAL) {
            classes.add(width.bodyClass());
        }
        if (design.stickyHeader()) {
            classes.add(CoreClasses.STICKY_HEADER);
        }
        return String.join(" ", classes);
    }

    /**
     * Short hash of the stylesheets, appended as {@code ?v=} — browsers keep /assets/ for a week (Caddy), so a new
     * design or a new version of the theme must come under a new address to be seen at once.
     */
    private String assetVersion(final SiteModel model) {
        final String theme = this.themeOf(model);
        final String themeHash = this.themeAssetHashes.computeIfAbsent(theme, key -> this.sha256(
                this.readAsset(TOKENS_CSS), this.themeCss(key),
                this.readAsset(SEARCH_SCRIPT), this.readAsset(FORMS_SCRIPT)));
        return this.sha256(this.utf8(themeHash), this.utf8(this.designCss(model.design()))).substring(0, 12);
    }

    private String sha256(final byte[]... parts) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (final byte[] part : parts) {
                digest.update(part);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Logo from the design settings, if it is an uploaded image. */
    private MediaFile logo(final SiteModel model) {
        final UUID logoId = model.design().logoId();
        final MediaFile file = logoId == null ? null : model.media().get(logoId.toString());
        if (file != null && file.isImage()) {
            return file;
        }
        return null;
    }

    /** One page as the editor shows it: same theme and templates, with edit markers, also for empty fields. */
    public String renderPreview(final SiteModel model, final PageView page) {
        final String theme = this.themeOf(model);
        return this.renderPage(model, theme, this.template(theme, LAYOUT), page,
                new LinkedHashSet<>(), PREVIEW);
    }

    /** One page draft as the website will show it — for the design preview, which has no editor around it. */
    public String renderAsOnWebsite(final SiteModel model, final PageView page) {
        final String theme = this.themeOf(model);
        return this.renderPage(model, theme, this.template(theme, LAYOUT), page, new LinkedHashSet<>(), AS_ON_WEBSITE);
    }

    /** One page with the blocks marked as in the editor and its links as on the website — for the accessibility check. */
    public String renderForCheck(final SiteModel model, final PageView page) {
        final String theme = this.themeOf(model);
        return this.renderPage(model, theme, this.template(theme, LAYOUT), page, new LinkedHashSet<>(), CHECK);
    }

    /**
     * One page of a website template before it is applied: as on the website (no edit markers), stylesheets and photos
     * from {@code base} ({@code <base>assets/…}, {@code <base>media/<key>/<file>}).
     */
    public String renderTemplatePreview(final SiteModel model, final PageView page, final String base) {
        final String theme = this.themeOf(model);
        final Mode mode = new Mode(EditMarks.OFF, base + "assets/", base + "media/", false, true);
        return this.renderPage(model, theme, this.template(theme, LAYOUT), page, new LinkedHashSet<>(), mode);
    }

    /** Search engines welcome (with the sitemap) — or, switched off in the settings, kept out of every page. */
    private String robotsTxt(final SiteModel model) {
        if (model.searchEngines()) {
            return "User-agent: *\nAllow: /\nSitemap: " + this.baseUrl() + "/sitemap.xml\n";
        }
        return "User-agent: *\nDisallow: /\n";
    }

    /** Theme from the settings if it exists, otherwise the default theme. */
    public String themeOf(final SiteModel model) {
        final String theme = model.theme();
        if (this.themeRegistry.exists(theme)) {
            return theme;
        }
        Log.warnf("theme '%s' not found, using '%s'", theme, ThemeRegistry.DEFAULT_THEME);
        return ThemeRegistry.DEFAULT_THEME;
    }

    /** {@code themes/<theme>/<name>}, else the same template of the theme it builds on; null if neither has it. */
    private Template template(final String theme, final String name) {
        final Template own = this.engine.getTemplate(THEMES + theme + "/" + name);
        if (own != null) {
            return own;
        }
        return this.themeRegistry.base(theme).map(base -> this.engine.getTemplate(THEMES + base + "/" + name)).orElse(null);
    }

    /** The theme's stylesheet — after the one of the theme it builds on, so it only needs to say what differs. */
    public byte[] themeCss(final String theme) {
        final byte[] own = this.readAsset(THEMES + theme + "/" + SiteAssets.THEME_CSS);
        final Optional<String> base = this.themeRegistry.base(theme);
        if (base.isEmpty()) {
            return own;
        }
        final byte[] parent = this.readAsset(THEMES + base.get() + "/" + SiteAssets.THEME_CSS);
        final byte[] combined = new byte[parent.length + 1 + own.length];
        System.arraycopy(parent, 0, combined, 0, parent.length);
        combined[parent.length] = '\n';
        System.arraycopy(own, 0, combined, parent.length + 1, own.length);
        return combined;
    }

    private String renderPage(final SiteModel model, final String theme, final Template layout, final PageView page,
                              final Set<String> usedMedia, final Mode mode) {
        final List<Map<String, String>> alternates = page.alternates().stream()
                .map(alternate -> Map.of(TemplateData.HREFLANG, alternate.hreflang(), TemplateData.HREF, this.baseUrl() + alternate.path()))
                .toList();
        final List<RawString> blocks = this.renderBlocks(model, theme, page, usedMedia, mode);
        // only a post shows its date
        Map<String, String> postDate = null;
        if (page.type() == PageType.POST && page.postDate() != null) {
            postDate = this.dateData(page.postDate(), model.country().locale(page.htmlLang()));
        }
        // the editor preview shows every step and field, so it needs no script
        final boolean formScript = !mode.edit().isActive() && this.needsFormScript(model, page);
        return this.layoutInstance(layout, model, page.view(), page.path(), mode)
                .data(TemplateData.POST_DATE, postDate)
                .data(TemplateData.HERO_FIRST, this.startsWithHero(page))
                .data(TemplateData.TITLE, page.title())
                .data(TemplateData.LEAD, page.lead())
                .data(TemplateData.IS_POST, page.type() == PageType.POST)
                .data(TemplateData.DESCRIPTION, page.description())
                .data(TemplateData.CANONICAL, this.baseUrl() + page.path())
                .data(TemplateData.ALTERNATES, alternates)
                .data(TemplateData.LANGUAGE_LINKS, page.languageLinks())
                .data(TemplateData.EASY_HREF, page.easyHref())
                .data(TemplateData.NORMAL_HREF, page.normalHref())
                .data(TemplateData.SCRIPTS, formScript ? List.of(FORMS_SCRIPT) : List.of())
                .data(TemplateData.BLOCKS, blocks)
                .render();
    }

    /** In easy language: links to pages in everyday language say so ({@link EasyLinks}). */
    private String withEasyNotes(final String html, final SiteModel model, final PageView page) {
        if (!Languages.isEasy(page.view())) {
            return html;
        }
        final String easyHome = this.paths(model).home(page.view());
        final String note = SiteTexts.messages(Languages.base(page.view())).everydayLanguageNote();
        return EasyLinks.marked(html, easyHome, note);
    }

    /** A published page in this view, else in another one (its language may not exist there); null if not online. */
    private PageView pageIn(final SiteModel model, final String pageId, final String view) {
        return model.pages().stream()
                .filter(page -> page.pageId().equals(pageId))
                .min(Comparator.comparing(page -> !page.view().equals(view)))
                .orElse(null);
    }

    /** A form on the page has several steps or conditions. */
    private boolean needsFormScript(final SiteModel model, final PageView page) {
        for (final JsonNode block : page.blocks()) {
            final SiteModel.FormData form = Components.FORM.equals(block.path(BlockJson.TYPE).asText())
                    ? model.forms().get(block.path(BlockJson.DATA).path(Components.FIELD_FORM).asText()) : null;
            if (form != null && (FormDefinition.stepsOf(form.definition()).size() > 1
                    || FormDefinition.fields(form.definition()).stream().anyMatch(field -> field.has(FormJson.CONDITION)))) {
                return true;
            }
        }
        return false;
    }

    private String renderNotFound(final SiteModel model, final Template layout) {
        final SiteMessages texts = SiteTexts.messages(model.defaultLanguage());
        return this.renderNotice(model, layout, model.defaultLanguage(), texts.notFoundTitle(), texts.notFoundText());
    }

    /**
     * Static pages the form endpoint redirects to: {@code …/form/<id>/sent/} and {@code …/failed/} per view. The thank-you
     * text can be set per form and view.
     */
    private void renderFormResults(final SiteModel model, final Template layout, final Map<String, byte[]> files) {
        final SitePaths paths = this.paths(model);
        for (final SiteModel.FormData form : model.forms().values()) {
            for (final String view : model.homeHrefs().keySet()) {
                final SiteMessages texts = SiteTexts.messages(Languages.base(view));
                final UUID id = UUID.fromString(form.id());
                final String own = this.textIn(form.definition().get(FormJson.SUCCESS_MESSAGE), view);
                files.put(paths.formResult(id, view, true).substring(1) + INDEX_HTML, this.utf8(this.renderNotice(model, layout, view,
                        texts.formSentTitle(), own.isEmpty() ? texts.formSentText() : own)));
                files.put(paths.formResult(id, view, false).substring(1) + INDEX_HTML, this.utf8(this.renderNotice(model, layout, view,
                        texts.formFailedTitle(), texts.formFailedText())));
            }
        }
    }

    /** A page with only a title and a short text (not found, form sent/failed) — not for search engines. */
    private String renderNotice(final SiteModel model, final Template layout, final String view, final String title,
                                final String text) {
        return this.layoutInstance(layout, model, view, null, PUBLIC)
                .data(TemplateData.NOTICE, Map.of(TemplateData.TITLE, title, TemplateData.TEXT, text))
                .render();
    }

    /**
     * The way to the current page through the main menu: "Rathaus › Bürgerservice › Ausweis" — only where the tabs show
     * the pages of an entry below a main entry (see section): then the tabs of the main entry are gone and the way leads
     * back up. On a main entry's page and its direct sub pages the menu and the tabs say it all — empty there.
     */
    static List<MenuLink> breadcrumbs(final List<MenuLink> menu, final String path) {
        final List<MenuLink> way = new ArrayList<>();
        if (!wayTo(menu, path, way)) {
            return List.of();
        }
        final MenuLink section = deepestWithChildren(way);
        if (section != null && section != way.getFirst()) {
            return way;
        }
        return List.of();
    }

    /**
     * The entry whose pages are the tabs below the header: the deepest one on the way to the current page that has entries
     * below it — on "Rathaus" its pages, on "Bürgerservice" (or one of its pages) those of "Bürgerservice". One row of
     * tabs only; the way back up is the breadcrumbs. Null outside a section.
     */
    static MenuLink section(final List<MenuLink> menu, final String path) {
        final List<MenuLink> way = new ArrayList<>();
        if (!wayTo(menu, path, way)) {
            return null;
        }
        return deepestWithChildren(way);
    }

    private static MenuLink deepestWithChildren(final List<MenuLink> way) {
        return way.reversed().stream().filter(link -> !link.children().isEmpty()).findFirst().orElse(null);
    }

    private static boolean wayTo(final List<MenuLink> links, final String path, final List<MenuLink> way) {
        for (final MenuLink link : links) {
            way.add(link);
            if (link.href().equals(path) || wayTo(link.children(), path, way)) {
                return true;
            }
            way.removeLast();
        }
        return false;
    }

    private TemplateInstance layoutInstance(final Template layout, final SiteModel model, final String view,
                                            final String currentPath, final Mode mode) {
        final String language = Languages.base(view);
        final MediaFile logo = this.logo(model);
        final TemplateInstance instance = layout.instance()
                .data(TemplateData.ASSET_BASE, mode.assetBase())
                .data(TemplateData.ASSET_VERSION, this.assetVersion(model))
                // scripts only where needed: search page, forms with steps or conditions
                .data(TemplateData.SCRIPTS, List.of())
                .data(TemplateData.SEARCH_HREF, this.hasSearch(this.themeOf(model)) ? this.paths(model).search(view) : null)
                .data(TemplateData.EDIT, mode.edit())
                .data(TemplateData.HTML_CLASSES, htmlClasses(model.design()))
                .data(TemplateData.BODY_CLASSES, bodyClasses(model.design()))
                .data(TemplateData.NAV_PANEL, model.design().nav() == Nav.PANEL)
                .data(TemplateData.SHOW_NAME, model.design().showName() || logo == null)
                .data(TemplateData.LOGO, logo == null ? null : Map.of(
                        TemplateData.SRC, this.mediaUrl(mode, logo, logo.variantWidths().contains(LOGO_WIDTH) ? LOGO_WIDTH : null),
                        TemplateData.WIDTH, String.valueOf(logo.width()),
                        TemplateData.HEIGHT, String.valueOf(logo.height())))
                .data(TemplateData.LANG, language)
                .data(TemplateData.SITE_NAME, model.siteName())
                .data(TemplateData.NOINDEX, !model.searchEngines())
                .data(TemplateData.HOME_HREF, model.homeHrefs().getOrDefault(view, "/"))
                .data(TemplateData.CURRENT_PATH, currentPath)
                .data(TemplateData.MAIN_MENU, model.mainMenus().getOrDefault(view, List.of()))
                .data(TemplateData.BREADCRUMBS, breadcrumbs(model.mainMenus().getOrDefault(view, List.of()), currentPath))
                .data(TemplateData.SECTION, section(model.mainMenus().getOrDefault(view, List.of()), currentPath))
                .data(TemplateData.FOOTER_MENU, model.footerMenus().getOrDefault(view, List.of()))
                .data(TemplateData.FOOTER_COLUMNS, model.design().footer() == Footer.COLUMNS)
                .data(TemplateData.FOOTER_TEXT, model.footerTexts().get(view))
                .data(TemplateData.FOOTER_CONTACT, this.footerContact(model))
                .data(TemplateData.COUNTRY, model.country())
                .data(TemplateData.FOOTER_HOURS, this.footerHours(model, view))
                .data(TemplateData.SIGN_HREF, this.signLanguageHref(model, view))
                // what a page sets; the callers only override what they have (a later data() wins)
                .data(TemplateData.NOTICE, null)
                .data(TemplateData.POST_DATE, null)
                .data(TemplateData.HERO_FIRST, false)
                .data(TemplateData.TITLE, null)
                .data(TemplateData.LEAD, null)
                .data(TemplateData.IS_POST, false)
                .data(TemplateData.DESCRIPTION, null)
                .data(TemplateData.CANONICAL, null)
                .data(TemplateData.ALTERNATES, List.of())
                .data(TemplateData.LANGUAGE_LINKS, List.of())
                .data(TemplateData.EASY_HREF, null)
                .data(TemplateData.NORMAL_HREF, null)
                .data(TemplateData.BLOCKS, List.of());
        instance.setLocale(Locale.forLanguageTag(language));
        return instance;
    }

    /** The page in German Sign Language, once it is online (in any view — it is the same video for every language). */
    private String signLanguageHref(final SiteModel model, final String view) {
        if (model.signLanguagePageId() == null) {
            return null;
        }
        final PageView page = this.pageIn(model, model.signLanguagePageId(), view);
        return page == null ? null : page.path();
    }

    /**
     * The footer with columns shows contact and opening hours of the website — nothing typed twice: its main address and the first opening hours on
     * its pages (the home page first). Null / empty when there is none.
     */
    private Map<String, String> footerContact(final SiteModel model) {
        return this.addressValues(model.addresses().main());
    }

    /** Every field of an address (empty when not given — the templates ask for each), or null for none. */
    private Map<String, String> addressValues(final JsonNode address) {
        if (address == null) {
            return null;
        }
        final Map<String, String> values = new LinkedHashMap<>();
        for (final ContactField field : ContactField.values()) {
            values.put(field.key(), address.path(field.key()).asText(""));
        }
        return values;
    }

    private List<Map<String, String>> footerHours(final SiteModel model, final String view) {
        final JsonNode data = this.firstBlock(model, view, Components.OPENING_HOURS);
        final List<Map<String, String>> days = new ArrayList<>();
        if (data == null) {
            return days;
        }
        for (final JsonNode entry : data.path(Components.FIELD_DAYS)) {
            final Map<String, String> day = new LinkedHashMap<>();
            for (final String field : List.of(DAY, FROM, TO, "from2", "to2")) {
                day.put(field, entry.path(field).asText(""));
            }
            if (!day.get(DAY).isEmpty() && !day.get(FROM).isEmpty() && !day.get(TO).isEmpty()) {
                days.add(day);
            }
        }
        return days;
    }

    /** The data of the first block of a type on the pages of this view — the home page first, then by address. */
    private JsonNode firstBlock(final SiteModel model, final String view, final String type) {
        final String home = model.homeHrefs().get(view);
        return model.pages().stream()
                .filter(page -> page.view().equals(view))
                .sorted(Comparator.comparing((PageView page) -> !page.path().equals(home)).thenComparing(PageView::path))
                .flatMap(page -> StreamSupport.stream(page.blocks().spliterator(), false))
                .filter(block -> type.equals(block.path(BlockJson.TYPE).asText()))
                .map(block -> block.path(BlockJson.DATA))
                .findFirst().orElse(null);
    }

    /** A hero at the top carries the page's h1 — the layout then leaves out its own title (only one h1). */
    private boolean startsWithHero(final PageView page) {
        return !page.blocks().isEmpty() && Components.HERO.equals(page.blocks().get(0).path(BlockJson.TYPE).asText());
    }

    /**
     * Each block needs a component schema and a template {@code themes/<theme>/blocks/<type>.html}. Unknown types
     * and blocks that fail to render are skipped — one broken block must never take the whole website down.
     */
    private List<RawString> renderBlocks(final SiteModel model, final String theme, final PageView page,
                                         final Set<String> usedMedia, final Mode mode) {
        final List<RawString> rendered = new ArrayList<>();
        boolean first = true;
        int number = 0;
        for (final JsonNode block : page.blocks()) {
            final String type = block.path(BlockJson.TYPE).asText();
            final Optional<ComponentSchema> schema = this.componentRegistry.find(type);
            Template template = null;
            if (schema.isPresent() && BLOCK_TYPE.matcher(type).matches()) {
                template = this.template(theme, BLOCK_TEMPLATES + type);
            }
            if (template == null) {
                Log.warnf("block type '%s' unknown or not supported by theme '%s', skipped (page %s)", type, theme,
                        page.path());
                if (mode.edit().isActive()) {
                    // the editor shows a placeholder, so the block can still be moved or deleted
                    rendered.add(this.editWrapper(block, "", true));
                }
                continue;
            }
            try {
                final ObjectNode data = this.componentValidator.prepareData(schema.get(), block.get(BlockJson.DATA));
                this.resolveMedia(schema.get().fields(), data, page.view(), model, usedMedia, mode);
                final Map<String, Object> values = this.blockValues(type, data, model.country().locale(page.htmlLang()), mode);
                final String html = this.blockInstance(template, model, page.view(), page.htmlLang(), mode, values,
                        this.objectMapper.convertValue(this.componentValidator.prepareOptions(schema.get(), block.get(BlockJson.OPTIONS)), MAP),
                        first, false, number).render();
                rendered.add(mode.edit().isActive() ? this.editWrapper(block, html, false) : new RawString(this.withEasyNotes(html, model, page)));
                first = false;
                number++;
            } catch (final RuntimeException exception) {
                Log.warnf("block '%s' of type '%s' could not be rendered, skipped (page %s): %s",
                        block.path(BlockJson.ID).asText(), type, page.path(), exception.getMessage());
            }
        }
        return rendered;
    }

    /** The data of a block for its template; the dates of an events block in order, the past ones left out. */
    private Map<String, Object> blockValues(final String type, final ObjectNode data, final Locale locale, final Mode mode) {
        final Map<String, Object> values = this.objectMapper.convertValue(data, MAP);
        if (!Components.EVENTS.equals(type)) {
            return values;
        }
        final LocalDate today = this.siteClock.today();
        return EventList.upcoming(values, today, locale, mode.edit().isActive());
    }

    /**
     * Template of one block with everything a block may use: its data and options, the view and its language
     * ({@code lang}), and the posts of the
     * view ({@code posts}, {@code blogHref}; {@code index} = rendered as the blog index itself) and its position on the page
     * ({@code blockNumber}).
     */
    private TemplateInstance blockInstance(final Template template, final SiteModel model, final String view,
                                           final String htmlLang, final Mode mode, final Map<String, Object> data,
                                           final Map<String, Object> options, final boolean first, final boolean index, final int number) {
        final TemplateInstance instance = template.instance()
                .data(TemplateData.EDIT, mode.edit())
                .data(TemplateData.DATA, data)
                .data(TemplateData.OPTIONS, options)
                .data(TemplateData.VIEW, view)
                .data(TemplateData.LANG, htmlLang)
                .data(TemplateData.COUNTRY, model.country())
                .data(TemplateData.LOCALE, model.country().locale(htmlLang).toLanguageTag())
                .data(TemplateData.FIRST, first)
                .data(TemplateData.POSTS, this.postsFor(model, view, htmlLang, data))
                .data(TemplateData.BLOG_HREF, this.paths(model).blog(view))
                .data(TemplateData.INDEX, index)
                .data(TemplateData.BLOCK_NUMBER, number);
        instance.setLocale(Locale.forLanguageTag(htmlLang));
        return instance;
    }

    /**
     * The posts a block shows: those chosen by hand, in their order and only those online in this view
     * ({@code selection = "chosen"}), otherwise all of the view, newest first (the template takes as many as it shows).
     */
    private List<Map<String, Object>> postsFor(final SiteModel model, final String view, final String htmlLang,
                                               final Map<String, Object> data) {
        final List<Map<String, Object>> all = this.postsData(model, view, htmlLang);
        if (data == null || !"chosen".equals(data.get("selection"))) {
            return all;
        }
        final List<?> chosen = data.get(Components.FIELD_POSTS) instanceof final List<?> ids ? ids : List.of();
        final Map<Object, Map<String, Object>> byId = new HashMap<>();
        all.forEach(post -> byId.put(String.valueOf(post.get(TemplateData.PAGE_ID)), post));
        return chosen.stream().map(id -> byId.get(String.valueOf(id))).filter(java.util.Objects::nonNull).toList();
    }

    /** Posts of a view for templates: title, link, short description, date (ISO and written out in the language). */
    private List<Map<String, Object>> postsData(final SiteModel model, final String view, final String htmlLang) {
        return model.posts().getOrDefault(view, List.of()).stream()
                .map(post -> {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put(TemplateData.PAGE_ID, post.pageId());
                    entry.put(TemplateData.TITLE, post.title());
                    entry.put(TemplateData.DESCRIPTION, post.description());
                    entry.put(TemplateData.HREF, post.href());
                    entry.put(TemplateData.DATE, post.date() != null ? this.dateData(post.date(), model.country().locale(htmlLang)) : null);
                    return entry;
                })
                .toList();
    }

    /** {@code {iso: "2026-10-24", label: "24. Oktober 2026"}} — the label as written in the page language and the country. */
    private Map<String, String> dateData(final LocalDate date, final Locale locale) {
        return Map.of(TemplateData.ISO, DateTimeFormatter.ISO_LOCAL_DATE.format(date),
                TemplateData.LABEL, DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(date));
    }

    /**
     * {@code …/blog/} per view that has posts: all posts, newest first, rendered with the theme's latest-posts
     * template. Themes without it get no blog index (the posts themselves stay online). Like pages, the indexes
     * link each other: language switcher and hreflang between languages, link to/from the easy-language list.
     */
    private void renderBlogIndexes(final SiteModel model, final String theme, final Template layout,
                                   final Map<String, byte[]> files) {
        final Template list = this.template(theme, BLOCK_TEMPLATES + Components.LATEST_POSTS);
        if (list == null) {
            return;
        }
        // views in the order of the settings (as the switcher on pages); only those with posts have a blog index
        final List<String> views = model.homeHrefs().keySet().stream().filter(model.posts()::containsKey).toList();
        final List<String> languages = views.stream().filter(view -> !Languages.isEasy(view)).toList();
        for (final String view : views) {
            final String language = Languages.base(view);
            final String path = this.paths(model).blog(view);
            final List<Map<String, String>> alternates = new ArrayList<>();
            final List<SiteModel.LanguageLink> languageLinks = new ArrayList<>();
            if (languages.size() > 1) {
                for (final String other : languages) {
                    final String otherPath = this.paths(model).blog(other);
                    alternates.add(Map.of(TemplateData.HREFLANG, other, TemplateData.HREF, this.baseUrl() + otherPath));
                    languageLinks.add(new SiteModel.LanguageLink(other, SiteTexts.languageName(other), otherPath,
                            other.equals(language)));
                }
                if (languages.contains(model.defaultLanguage())) {
                    alternates.add(Map.of(TemplateData.HREFLANG, "x-default",
                            TemplateData.HREF, this.baseUrl() + this.paths(model).blog(model.defaultLanguage())));
                }
            }
            final boolean easy = Languages.isEasy(view);
            final Map<String, Object> options = new HashMap<>();
            options.put("count", ALL_POSTS);
            options.put("background", "surface");
            final Map<String, Object> data = new HashMap<>();
            data.put(Components.FIELD_HEADING, null);
            final String block = this.blockInstance(list, model, view, language, PUBLIC, data, options, true, true, 0).render();
            // the link to the other variant of this list, if the website has it
            String easyHref = null;
            String normalHref = null;
            if (!easy && views.contains(Languages.easy(language))) {
                easyHref = this.paths(model).blog(Languages.easy(language));
            } else if (easy && views.contains(language)) {
                normalHref = this.paths(model).blog(language);
            }
            final String html = this.layoutInstance(layout, model, view, path, PUBLIC)
                    .data(TemplateData.TITLE, SiteTexts.messages(language).posts())
                    .data(TemplateData.CANONICAL, this.baseUrl() + path)
                    // hreflang only between real language versions; the easy variant shares its language
                    .data(TemplateData.ALTERNATES, easy ? List.of() : alternates)
                    .data(TemplateData.LANGUAGE_LINKS, languageLinks)
                    .data(TemplateData.EASY_HREF, easyHref)
                    .data(TemplateData.NORMAL_HREF, normalHref)
                    .data(TemplateData.BLOCKS, List.of(new RawString(block)))
                    .render();
            files.put(path.substring(1) + INDEX_HTML, this.utf8(html));
        }
    }

    /**
     * The frame of the website per language (SiteFrame): the layout without content and without a current page (nothing marked as the
     * page one is on), the language menu with placeholders instead of addresses. Only the languages — the easy-language variant has none.
     */
    private void renderFrames(final SiteModel model, final Template layout, final Map<String, byte[]> files) {
        final List<String> languages = model.homeHrefs().keySet().stream().filter(view -> !Languages.isEasy(view)).toList();
        for (final String view : languages) {
            final List<SiteModel.LanguageLink> languageLinks = new ArrayList<>();
            if (languages.size() > 1) {
                for (final String other : languages) {
                    languageLinks.add(new SiteModel.LanguageLink(other, SiteTexts.languageName(other), SiteFrame.languageHref(other), other.equals(view)));
                }
            }
            final String html = this.layoutInstance(layout, model, view, null, PUBLIC)
                    .data(TemplateData.LANGUAGE_LINKS, languageLinks)
                    .render();
            final Map<String, Object> frame = SiteFrame.of(html, view, model.siteName());
            try {
                files.put(ASSETS + SiteFrame.FILE_PREFIX + view + SiteFrame.FILE_SUFFIX, this.objectMapper.writeValueAsBytes(frame));
            } catch (final JsonProcessingException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    private boolean hasSearch(final String theme) {
        return this.template(theme, SEARCH_TEMPLATE) != null;
    }

    /**
     * {@code …/search/} per view: the theme's search page with the list of all pages (works without JavaScript) and
     * {@code index.json} for {@code search.js} — title, address, description and the text of each page, taken from
     * its generated HTML, so every component is searchable as it is shown.
     */
    private void renderSearch(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        if (!this.hasSearch(theme)) {
            return;
        }
        final Template search = this.template(theme, SEARCH_TEMPLATE);
        for (final String view : model.homeHrefs().keySet()) {
            final String language = Languages.base(view);
            final String path = this.paths(model).search(view);
            final List<Map<String, String>> entries = new ArrayList<>();
            for (final PageView page : model.pages()) {
                final byte[] html = page.view().equals(view) ? files.get(page.path().substring(1) + INDEX_HTML) : null;
                final Element main = html == null ? null : Jsoup.parse(new String(html, StandardCharsets.UTF_8)).selectFirst("main");
                if (main != null) {
                    // the title is in the entry already — the text starts below it
                    main.select("h1").remove();
                    final String text = main.text();
                    // in a fixed order, not Map.of: its order changes with every start of Java — the file would differ after each update
                    final Map<String, String> entry = new LinkedHashMap<>();
                    entry.put(TemplateData.TITLE, page.title());
                    entry.put(TemplateData.URL, page.path());
                    entry.put(TemplateData.DESCRIPTION, page.description() == null ? "" : page.description());
                    entry.put(TemplateData.TEXT, text.length() <= SEARCH_TEXT_LENGTH ? text : text.substring(0, SEARCH_TEXT_LENGTH));
                    entries.add(entry);
                }
            }
            final Collator collator = Collator.getInstance(Locale.forLanguageTag(language));
            entries.sort(Comparator.comparing(entry -> entry.get(TemplateData.TITLE), collator));
            try {
                files.put(path.substring(1) + INDEX_JSON, this.objectMapper.writeValueAsBytes(entries));
            } catch (final JsonProcessingException exception) {
                throw new IllegalStateException(exception);
            }
            final TemplateInstance body = search.instance()
                    .data(TemplateData.SEARCH_HREF, path)
                    .data(TemplateData.INDEX_URL, path + INDEX_JSON)
                    .data(TemplateData.PAGES, entries);
            body.setLocale(Locale.forLanguageTag(language));
            final String html = this.layoutInstance(layout, model, view, path, PUBLIC)
                    .data(TemplateData.TITLE, SiteTexts.messages(language).search())
                    .data(TemplateData.CANONICAL, this.baseUrl() + path)
                    .data(TemplateData.SCRIPTS, List.of(SEARCH_SCRIPT))
                    .data(TemplateData.BLOCKS, List.of(new RawString(body.render())))
                    .render();
            files.put(path.substring(1) + INDEX_HTML, this.utf8(html));
        }
    }

    private SitePaths paths(final SiteModel model) {
        return SitePaths.of(model.defaultLanguage());
    }

    /**
     * Replaces media ids: images by {@code {src, srcset, webp, width, height, alt, full}} ({@code webp} = srcset of the WebP
     * versions for a {@code <picture>} source, null if there are none; {@code alt} empty for a decorative image), videos
     * and subtitles by
     * {@code {src, type}}. Alt text: the block's own {@code alt} field in this view if filled, else the medium's alt
     * text (the easy-language view falls back to its language). Unknown media and media of the wrong kind are removed.
     * Also icons (their SVG), forms and links to pages (their address in this view).
     */
    private void resolveMedia(final Map<String, FieldSchema> fields, final ObjectNode data, final String view,
                              final SiteModel model, final Set<String> usedMedia, final Mode mode) {
        fields.forEach((name, field) -> {
            final JsonNode value = data.get(name);
            if (value != null && !value.isNull()) {
                this.resolveField(fields, data, name, field, value, view, model, usedMedia, mode);
            } else if (field.kind() == FieldKind.ADDRESS) {
                // naming none: the main address
                this.resolveAddress(data, name, null, model);
            }
        });
    }

    /** One filled field of a block — a switch over every kind, so a new kind does not compile until it is decided here. */
    private void resolveField(final Map<String, FieldSchema> fields, final ObjectNode data, final String name, final FieldSchema field,
                              final JsonNode value, final String view, final SiteModel model, final Set<String> usedMedia,
                              final Mode mode) {
        switch (field.kind()) {
            case LIST -> {
                if (value.isArray()) {
                    for (final JsonNode item : value) {
                        if (item.isObject()) {
                            this.resolveMedia(field.fields(), (ObjectNode) item, view, model, usedMedia, mode);
                        }
                    }
                }
            }
            case FORM -> this.resolveForm(data, name, value.asText(), view, model);
            case ICON -> this.resolveIcon(data, name, value.asText());
            case URL -> this.resolveLink(data, name, value.asText(), view, model, mode);
            case RICHTEXT -> {
                if (!mode.keepsPageLinks()) {
                    data.set(name, this.withPageAddresses(value, view, model));
                }
            }
            case MEDIA -> this.resolveMediaFile(fields, data, name, field, value, view, model.media(), usedMedia, mode);
            case ADDRESS -> this.resolveAddress(data, name, value.asText(), model);
            // stay as they are: plain values; a form's further target only the server reads when the form is sent; posts are
            // added by postsFor
            case TEXT, MULTILINE, NUMBER, BOOLEAN, CHOICE, EMAIL, PHONE, TIME, DATE, TARGET, POSTS -> {
            }
        }
    }

    /**
     * The phone or mail of the website: of its main address as it is now — {@code tel:} that works from abroad too, {@code mailto:}. Without one
     * the link is left out (a button without a target is not shown).
     */
    private void resolveSiteContact(final ObjectNode data, final String name, final String link, final SiteModel model) {
        final JsonNode main = model.addresses().main();
        final boolean phone = Urls.SITE_PHONE.equals(link);
        final ContactField field;
        if (phone) {
            field = ContactField.PHONE;
        } else {
            field = ContactField.EMAIL;
        }
        final String value = main == null ? "" : main.path(field.key()).asText("");
        if (value.isEmpty()) {
            Log.debugf("the website has no %s for %s, link left out", field.key(), link);
            data.putNull(name);
        } else if (phone) {
            data.put(name, SiteTemplateExtensions.telHref(value, model.country()));
        } else {
            data.put(name, "mailto:" + value);
        }
    }

    /** One of the website's addresses: its fields — the main address for one that is gone; null while the website has none. */
    private void resolveAddress(final ObjectNode data, final String name, final String id, final SiteModel model) {
        final Map<String, String> values = this.addressValues(model.addresses().shown(id));
        if (values == null) {
            data.putNull(name);
        } else {
            data.set(name, this.objectMapper.valueToTree(values));
        }
    }

    /** The icon's SVG from the fixed set (an unknown name gives nothing). */
    private void resolveIcon(final ObjectNode data, final String name, final String icon) {
        final String svg = SiteIcons.svg(icon);
        if (svg.isEmpty()) {
            data.putNull(name);
        } else {
            data.put(name, svg);
        }
    }

    /** A medium: an image with its sizes and alt text, a video or subtitles as their file; unknown or of the wrong kind removed. */
    private void resolveMediaFile(final Map<String, FieldSchema> fields, final ObjectNode data, final String name, final FieldSchema field,
                                  final JsonNode value, final String view, final Map<String, MediaFile> media, final Set<String> usedMedia,
                                  final Mode mode) {
        // translatable media (subtitles per language): the medium of this view
        final String mediaId = field.translatable() ? this.textIn(value, view) : value.asText();
        final MediaKind kind = field.mediaKind();
        final MediaFile file = media.get(mediaId);
        if (file == null || !kind.matches(file.mimeType())) {
            Log.warnf("medium %s not found or not of kind %s, left out", mediaId, kind);
            data.putNull(name);
            return;
        }
        if (!kind.isImage()) {
            usedMedia.add(file.id());
            // video or subtitles: just the file
            data.putObject(name)
                    .put(TemplateData.SRC, this.mediaUrl(mode, file, null))
                    .put(TemplateData.TYPE, file.mimeType());
            return;
        }
        // a decorative image gets alt="" — screen readers skip it
        String alt = data.path(ComponentValidator.DECORATIVE).asBoolean(false) ? "" : this.textIn(data.get(ComponentValidator.ALT), view);
        if (alt.isEmpty() && !data.path(ComponentValidator.DECORATIVE).asBoolean(false)) {
            alt = this.textIn(file.altTexts(), view);
        }
        final ObjectNode resolved = data.putObject(name);
        // the whole image: the editor draws a new section from it while it is dragged (unused on the website)
        resolved.put(TemplateData.FULL, this.mediaUrl(mode, file, this.srcWidth(file)));
        if (this.resolveCrop(fields, data, name, file, resolved, usedMedia, mode)) {
            resolved.put(TemplateData.ALT, alt);
            return;
        }
        usedMedia.add(file.id());
        resolved.put(TemplateData.SRC, this.mediaUrl(mode, file, this.srcWidth(file)));
        resolved.put(TemplateData.SRCSET, this.srcset(mode, file));
        resolved.put(TemplateData.WEBP, mode.webp() ? this.webpSrcset(mode, file) : null);
        resolved.put(TemplateData.ALT, alt);
        if (file.width() != null && file.height() != null) {
            resolved.put(TemplateData.WIDTH, file.width());
            resolved.put(TemplateData.HEIGHT, file.height());
        } else {
            resolved.putNull(TemplateData.WIDTH);
            resolved.putNull(TemplateData.HEIGHT);
        }
    }

    /**
     * An image with a section chosen in the editor ({@code <name>CropX}, {@code <name>CropY}, {@code <name>CropZoom}
     * beside it, e.g. a face in the round photo of the team): the image becomes that square, made from the original.
     * False if there is none (or it cannot be made) — then the whole image is shown.
     */
    private boolean resolveCrop(final Map<String, FieldSchema> fields, final ObjectNode data, final String name,
                                final MediaFile file, final ObjectNode resolved, final Set<String> usedMedia,
                                final Mode mode) {
        if (!fields.containsKey(name + Crop.FIELD_ZOOM) || file.width() == null || file.height() == null) {
            return false;
        }
        final JsonNode cropX = data.get(name + Crop.FIELD_X);
        final JsonNode cropY = data.get(name + Crop.FIELD_Y);
        final JsonNode zoom = data.get(name + Crop.FIELD_ZOOM);
        if (cropX == null && cropY == null && zoom == null) {
            return false;
        }
        // not moved yet: the middle of the image
        final int x = cropX == null ? 50 : cropX.asInt();
        final int y = cropY == null ? 50 : cropY.asInt();
        final int scale = zoom == null ? Crop.MIN_ZOOM : zoom.asInt();
        final Crop crop = Crop.of(x, y, scale);
        if (crop == null) {
            return false;
        }
        final ImageCrops.Made made = this.imageCrops.ensure(UUID.fromString(file.id()), crop);
        if (made == null) {
            return false;
        }
        usedMedia.add(file.id() + crop.suffix());
        final int side = ImageCrops.side(file.width(), file.height(), crop);
        final String src = mode.mediaBase() + file.id() + "/" + this.cropFileName(file, crop, false);
        resolved.put(TemplateData.SRC, src);
        resolved.put(TemplateData.SRCSET, src + " " + side + "w");
        String webp = null;
        if (mode.webp() && made.webp() != null) {
            webp = mode.mediaBase() + file.id() + "/" + this.cropFileName(file, crop, true) + " " + side + "w";
        }
        resolved.put(TemplateData.WEBP, webp);
        resolved.put(TemplateData.WIDTH, side);
        resolved.put(TemplateData.HEIGHT, side);
        return true;
    }

    /** {@code <name>-crop-40-25-150.jpg} or {@code .webp} */
    private String cropFileName(final MediaFile file, final Crop crop, final boolean webp) {
        final String safe = this.safeFileName(file.fileName());
        final int dot = safe.lastIndexOf('.');
        final String base = dot < 0 ? safe : safe.substring(0, dot);
        final String ending;
        if (webp) {
            ending = WEBP_ENDING;
        } else if (dot < 0) {
            ending = "";
        } else {
            ending = safe.substring(dot);
        }
        return base + crop.suffix() + ending;
    }

    /** A section of a used medium and its WebP (made when the page was rendered). */
    private void addCrop(final MediaFile file, final Crop crop, final Map<String, Path> media) {
        final ImageCrops.Made made = this.imageCrops.ensure(UUID.fromString(file.id()), crop);
        if (made == null) {
            Log.warnf("section %s of medium %s missing, not copied", crop.suffix(), file.id());
            return;
        }
        media.put(MEDIA_FILES + file.id() + "/" + this.cropFileName(file, crop, false), made.file());
        if (made.webp() != null) {
            media.put(MEDIA_FILES + file.id() + "/" + this.cropFileName(file, crop, true), made.webp());
        }
    }

    /**
     * A link to a page ({@code page:<id>}) becomes its address in this view — so it follows a new address and leads to
     * the English page from the English one. A page that is gone (or not online) leaves no link — but in the editor, where it is changed.
     */
    private void resolveLink(final ObjectNode data, final String name, final String link, final String view, final SiteModel model, final Mode mode) {
        if (Urls.isSiteContact(link)) {
            this.resolveSiteContact(data, name, link, model);
            return;
        }
        if (!Urls.isPageLink(link)) {
            // checked on saving already — once more here, so a link that got in another way (an old version, the database) never says javascript:
            if (!link.isBlank() && !Urls.isSafe(link)) {
                Log.warnf("unsafe link left out");
                data.putNull(name);
            }
            return;
        }
        final PageView page = this.pageIn(model, Urls.pageIdOf(link), view);
        if (page == null && mode.keepsPageLinks()) {
            // a page not online yet (a draft): in the editor the link stays, so it can be seen and changed — on the website (and in the check) it is left out
            return;
        }
        if (page == null) {
            Log.warnf("linked page %s not online, link left out", Urls.pageIdOf(link));
            data.putNull(name);
            return;
        }
        data.put(name, page.path());
    }

    /** Formatted text (one text, or one per view) with the addresses of its page links in this view. */
    private JsonNode withPageAddresses(final JsonNode value, final String view, final SiteModel model) {
        if (value.isTextual()) {
            return TextNode.valueOf(this.withPageAddresses(value.asText(), view, model));
        }
        if (!value.isObject()) {
            return value;
        }
        final ObjectNode texts = this.objectMapper.createObjectNode();
        value.properties().forEach(entry -> texts.set(entry.getKey(), this.withPageAddresses(entry.getValue(), view, model)));
        return texts;
    }

    /**
     * Links to pages ({@code <a href="page:<id>">}) in formatted text get the page's address in this view, like the
     * links of buttons; a page that is not online leaves just the text.
     */
    private String withPageAddresses(final String html, final String view, final SiteModel model) {
        if (!html.contains(Urls.PAGE_PREFIX)) {
            return html;
        }
        final Matcher link = PAGE_LINK_TAG.matcher(html);
        final StringBuilder result = new StringBuilder();
        while (link.find()) {
            final PageView page = this.pageIn(model, link.group(LINK_PAGE_ID), view);
            final String replaced;
            if (page == null) {
                Log.warnf("linked page %s not online, link left out", link.group(LINK_PAGE_ID));
                replaced = link.group(LINK_TEXT);
            } else {
                replaced = link.group(LINK_OPENING) + attr(page.path()) + link.group(LINK_REST_OF_TAG) + link.group(LINK_TEXT) + "</a>";
            }
            link.appendReplacement(result, Matcher.quoteReplacement(replaced));
        }
        link.appendTail(result);
        return result.toString();
    }

    /**
     * Replaces a form id by everything the template needs: action, fields with texts in this view, consent link to the
     * chosen privacy page in this view. Unknown forms are left out.
     */
    private void resolveForm(final ObjectNode data, final String name, final String formId, final String view,
                             final SiteModel model) {
        final SiteModel.FormData form = model.forms().get(formId);
        if (form == null) {
            Log.warnf("form %s not found, left out", formId);
            data.putNull(name);
            return;
        }
        final SiteMessages texts = SiteTexts.messages(Languages.base(view));
        final ObjectNode resolved = data.putObject(name);
        resolved.put(TemplateData.ID, form.id());
        resolved.put(TemplateData.ACTION, "/api/form/" + form.id());
        // the end of the id (a UUID; in the preview of a template its key, which may be shorter)
        resolved.put(TemplateData.UID, "f" + form.id().substring(Math.max(0, form.id().length() - 8)));
        final String submit = this.textIn(form.definition().get(FormJson.SUBMIT_LABEL), view);
        resolved.put(TemplateData.SUBMIT_LABEL, submit.isEmpty() ? texts.formSubmit() : submit);
        final String consentPage = form.definition().path(FormJson.CONSENT_PAGE_ID).asText(null);
        final PageView consent = consentPage == null ? null : this.pageIn(model, consentPage, view);
        resolved.put(TemplateData.CONSENT_HREF, consent == null ? null : consent.path());
        final List<JsonNode> definitionSteps = FormDefinition.stepsOf(form.definition());
        // several steps: the script of the form shows them one after another (without it: one below the other)
        resolved.put(TemplateData.MULTI_STEP, definitionSteps.size() > 1);
        boolean conditions = false;
        boolean hasRequired = false;
        final ArrayNode steps = resolved.putArray(TemplateData.STEPS);
        for (final JsonNode definitionStep : definitionSteps) {
            final ObjectNode step = steps.addObject();
            step.put(TemplateData.ID, definitionStep.path(FormJson.ID).asText());
            final String title = this.textIn(definitionStep.get(FormJson.TITLE), view);
            step.put(TemplateData.TITLE, title.isEmpty() ? null : title);
            final ArrayNode fields = step.putArray(TemplateData.FIELDS);
            for (final JsonNode field : definitionStep.path(FormJson.FIELDS)) {
                final ObjectNode item = fields.addObject();
                this.formField(item, field, view, model);
                if (field.has(FormJson.CONDITION)) {
                    conditions = true;
                }
                if (item.path(TemplateData.REQUIRED).asBoolean(false) || FormJson.TYPE_CONSENT.equals(field.path(FormJson.TYPE).asText())) {
                    hasRequired = true;
                }
            }
        }
        resolved.put(TemplateData.NEEDS_SCRIPT, definitionSteps.size() > 1 || conditions);
        // required fields marked with a red star and one sentence above the form; in easy language with the word, which needs no explaining
        resolved.put(TemplateData.HAS_REQUIRED, hasRequired);
        resolved.put(TemplateData.REQUIRED_IN_WORDS, Languages.isEasy(view));
    }

    /** One field of a form as the template draws it: texts in this view, its hint, link, options and the condition it is shown on. */
    private void formField(final ObjectNode item, final JsonNode field, final String view, final SiteModel model) {
        final String type = field.path(FormJson.TYPE).asText();
        item.put(TemplateData.ID, field.path(FormJson.ID).asText());
        item.put(TemplateData.TYPE, type);
        final String label = this.textIn(field.get(FormJson.LABEL), view);
        if (FormJson.TYPE_NOTE.equals(type)) {
            // a note is formatted text — sanitized again before it reaches the page
            final String note = RichTextSanitizer.sanitize(label);
            item.put(TemplateData.LABEL, this.withPageAddresses(note, view, model));
        } else {
            item.put(TemplateData.LABEL, label);
        }
        item.put(TemplateData.REQUIRED, field.path(FormJson.REQUIRED).asBoolean(false));
        // formatted hint below the label (described-by the input)
        final String hintText = this.textIn(field.get(FormJson.HINT), view);
        final String clean = RichTextSanitizer.sanitize(hintText);
        final String hint = this.withPageAddresses(clean, view, model);
        item.put(TemplateData.HINT, hint.isBlank() ? null : hint);
        this.fieldLink(item, field, view, model);
        item.set(TemplateData.MAX_LENGTH, field.has(FormJson.MAX_LENGTH) ? field.get(FormJson.MAX_LENGTH) : null);
        item.set(TemplateData.AUTOCOMPLETE, field.has(FormJson.AUTOCOMPLETE) ? field.get(FormJson.AUTOCOMPLETE) : null);
        final ArrayNode options = item.putArray(TemplateData.OPTIONS);
        for (final JsonNode option : field.path(FormJson.OPTIONS)) {
            final String optionLabel = this.textIn(option.get(FormJson.LABEL), view);
            options.addObject().put(TemplateData.VALUE, option.path(FormJson.VALUE).asText()).put(TemplateData.LABEL, optionLabel);
        }
        fieldCondition(item, field.get(FormJson.CONDITION));
    }

    /** The link below a field (e.g. to the privacy page), if its page is online in this view; its label, else the title of the page. */
    private void fieldLink(final ObjectNode item, final JsonNode field, final String view, final SiteModel model) {
        final String linkPage = field.path(FormJson.LINK_PAGE_ID).asText(null);
        final PageView linked = linkPage == null ? null : this.pageIn(model, linkPage, view);
        if (linked == null) {
            item.putNull(TemplateData.LINK);
            return;
        }
        final String linkLabel = this.textIn(field.get(FormJson.LINK_LABEL), view);
        item.putObject(TemplateData.LINK).put(TemplateData.HREF, linked.path()).put(TemplateData.LABEL, linkLabel.isEmpty() ? linked.title() : linkLabel);
    }

    /** Shown only when an earlier answer fits: data attributes for the script, which also sets "required". Null: always shown. */
    private static void fieldCondition(final ObjectNode item, final JsonNode condition) {
        if (condition == null) {
            item.putNull(TemplateData.CONDITION);
            return;
        }
        final List<String> values = new ArrayList<>();
        condition.path(FormJson.VALUES).forEach(value -> values.add(value.asText()));
        if (condition.hasNonNull(FormJson.VALUE)) {
            values.add(condition.get(FormJson.VALUE).asText());
        }
        item.putObject(TemplateData.CONDITION)
                .put(TemplateData.CONDITION_FIELD, condition.path(FormJson.CONDITION_FIELD).asText())
                .put(TemplateData.TYPE, condition.path(FormJson.TYPE).asText())
                .put(TemplateData.MATCH, String.join(" ", values));
    }

    /** Width used for {@code src}: the largest version up to 1600 px (null = the original). */
    private Integer srcWidth(final MediaFile file) {
        if (file.width() != null && file.width() <= SRC_MAX_WIDTH) {
            return null;
        }
        return file.variantWidths().stream().filter(width -> width <= SRC_MAX_WIDTH).max(Integer::compare).orElse(null);
    }

    /** All versions with their widths — the browser picks the one that fits. */
    private String srcset(final Mode mode, final MediaFile file) {
        final List<String> entries = new ArrayList<>();
        file.variantWidths().stream().sorted().forEach(width -> entries.add(this.mediaUrl(mode, file, width) + " " + width + "w"));
        if (file.width() != null) {
            entries.add(this.mediaUrl(mode, file, null) + " " + file.width() + "w");
        }
        return String.join(", ", entries);
    }

    /** The WebP versions (every size up to 1600 px) with their widths; null if the medium has none. */
    private String webpSrcset(final Mode mode, final MediaFile file) {
        if (!file.webp()) {
            return null;
        }
        return String.join(", ", this.webpWidths(file).stream()
                .map(width -> mode.mediaBase() + file.id() + "/" + this.webpFileName(file, width) + " "
                        + (width == null ? file.width() : width) + "w")
                .toList());
    }

    /** Sizes that have a WebP: the smaller versions up to 1600 px, and the original (null) if it is not larger. */
    private List<Integer> webpWidths(final MediaFile file) {
        final List<Integer> widths = new ArrayList<>(file.variantWidths().stream()
                .filter(width -> width <= MediaProcessor.WEBP_MAX_WIDTH).sorted().toList());
        if (file.width() != null && file.width() <= MediaProcessor.WEBP_MAX_WIDTH) {
            widths.add(null);
        }
        return widths;
    }

    /** {@code <name>.webp} or {@code <name>-960.webp} */
    private String webpFileName(final MediaFile file, final Integer width) {
        final String safe = this.safeFileName(file.fileName());
        final int dot = safe.lastIndexOf('.');
        final String base = dot < 0 ? safe : safe.substring(0, dot);
        final String size = width == null ? "" : "-" + width;
        return base + size + WEBP_ENDING;
    }

    /** {@code /media/<id>/<name>.jpg} or {@code /media/<id>/<name>-960.jpg} */
    private String mediaUrl(final Mode mode, final MediaFile file, final Integer width) {
        return mode.mediaBase() + file.id() + "/" + this.fileName(file, width);
    }

    private String fileName(final MediaFile file, final Integer width) {
        final String safe = this.safeFileName(file.fileName());
        if (width == null) {
            return safe;
        }
        final int dot = safe.lastIndexOf('.');
        return dot < 0 ? safe + "-" + width : safe.substring(0, dot) + "-" + width + safe.substring(dot);
    }

    /** Editor only: wraps a block so the admin finds it (id and type are validated, safe in attributes). */
    private RawString editWrapper(final JsonNode block, final String html, final boolean unknown) {
        return new RawString("<div class=\"" + CoreClasses.EDIT_BLOCK + "\" " + EditMarks.BLOCK + "=\"" + attr(block.path(BlockJson.ID).asText())
                + "\" data-cayu-type=\"" + attr(block.path(BlockJson.TYPE).asText()) + "\""
                + (unknown ? " data-cayu-unknown" : "") + ">" + html + "</div>");
    }

    /** Escaped for an HTML attribute in double quotes. */
    static String attr(final String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Text in the view; the easy variant falls back to its language, anything else to the first text there is. */
    private String textIn(final JsonNode texts, final String view) {
        if (texts == null || !texts.isObject()) {
            return "";
        }
        final JsonNode own = texts.get(view);
        if (own != null && own.isTextual() && !own.asText().isBlank()) {
            return own.asText();
        }
        final JsonNode base = texts.get(Languages.base(view));
        if (base != null && base.isTextual()) {
            return base.asText();
        }
        return "";
    }

    /** Original and all versions of a used medium (their stored files — the writer links or copies them). */
    private void addMedia(final MediaFile file, final Map<String, Path> media) {
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        final List<Integer> widths = new ArrayList<>(file.variantWidths());
        widths.add(null);
        for (final Integer width : widths) {
            final Path source = dir.resolve(width == null ? file.id() : file.id() + "-" + width);
            if (Files.isRegularFile(source)) {
                media.put(MEDIA_FILES + file.id() + "/" + this.fileName(file, width), source);
            } else {
                Log.warnf("file of medium %s missing (%s), not copied", file.id(), source);
            }
        }
        if (file.webp()) {
            for (final Integer width : this.webpWidths(file)) {
                final Path source = dir.resolve(MediaStorage.webpName(file.id(), width));
                if (Files.isRegularFile(source)) {
                    media.put(MEDIA_FILES + file.id() + "/" + this.webpFileName(file, width), source);
                } else {
                    Log.warnf("WebP of medium %s missing (%s), not copied", file.id(), source);
                }
            }
        }
    }

    private String safeFileName(final String fileName) {
        final String safe = UNSAFE_FILE_CHARS.matcher(fileName).replaceAll("-");
        return safe.startsWith(".") ? "file" + safe : safe;
    }

    private String renderSitemap(final SiteModel model) {
        final List<Map<String, String>> entries = new ArrayList<>(model.pages().stream()
                .map(page -> {
                    final Map<String, String> entry = new LinkedHashMap<>();
                    entry.put(TemplateData.LOC, this.baseUrl() + page.path());
                    entry.put(TemplateData.LAST_MODIFIED, page.publishedAt() == null ? null
                            : DateTimeFormatter.ISO_LOCAL_DATE.format(page.publishedAt().atZone(ZoneOffset.UTC)));
                    return entry;
                })
                .toList());
        for (final String view : model.posts().keySet()) {
            final Map<String, String> entry = new LinkedHashMap<>();
            entry.put(TemplateData.LOC, this.baseUrl() + this.paths(model).blog(view));
            entry.put(TemplateData.LAST_MODIFIED, null);
            entries.add(entry);
        }
        return this.sitemap.data(TemplateData.ENTRIES, entries).render();
    }

    private String baseUrl() {
        final String url = this.siteConfig.baseUrl().strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private byte[] readAsset(final String asset) {
        try (InputStream in = SiteAssets.open(asset)) {
            if (in == null) {
                throw new IllegalStateException("site asset missing: " + asset);
            }
            return in.readAllBytes();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
