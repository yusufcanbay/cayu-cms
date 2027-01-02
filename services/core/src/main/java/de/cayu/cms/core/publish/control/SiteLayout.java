package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;
import de.cayu.cms.core.setting.boundary.Background;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HeaderTone;
import de.cayu.cms.core.setting.boundary.Nav;
import de.cayu.cms.core.setting.boundary.Portraits;
import de.cayu.cms.core.setting.boundary.Scheme;
import de.cayu.cms.core.setting.boundary.Width;
import de.cayu.cms.core.setting.control.CustomPalette;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialPlatforms;

/**
 * What every page has around its content: the layout of the theme with the menus, logo, footer (contact, opening hours), the classes and
 * colours of the design, the version of the stylesheets.
 */
@ApplicationScoped
public class SiteLayout {

    /** An entry of the opening hours: weekday, from, to — handed on to the footer with the same names. */
    // the fields of a day of the block opening-hours (components/opening-hours.json): the day, its times and second times (after a break)
    static final String DAY = "day";
    static final String FROM = "from";
    static final String TO = "to";
    static final String FROM2 = "from2";
    static final String TO2 = "to2";
    /** Folder of a theme with the templates of the footer's blocks (footer/<type>.html). */
    private static final String FOOTER_TEMPLATES = "footer/";
    private static final String TEMPLATE_SUFFIX = ".html";
    /** Width of the logo version the header shows (pixels) — sharp on high-density screens at its shown size. */
    static final int LOGO_WIDTH = 480;

    @Inject
    SiteThemes themes;

    @Inject
    SiteMedia media;

    /** Hash of tokens.css + theme.css per theme — files of the application, unchanged while it runs. */
    private final Map<String, String> themeAssetHashes = new ConcurrentHashMap<>();

    /** The feed of the view, so feed apps find it from any page; only on the published website (a preview has no feed file) and with posts. */
    static String feedHref(final SiteModel model, final String view, final Mode mode) {
        if (mode != SiteRenderer.PUBLIC || !model.posts().containsKey(view)) {
            return null;
        }
        return SiteViews.paths(model).feed(view);
    }

    TemplateInstance layoutInstance(final Template layout, final SiteModel model, final String view,
                                            final String currentPath, final Mode mode) {
        final String language = Languages.base(view);
        final MediaFile logo = this.logo(model);
        final TemplateInstance instance = layout.instance()
                .data(TemplateData.ASSET_BASE, mode.assetBase())
                .data(TemplateData.ASSET_VERSION, this.assetVersion(model))
                .data(TemplateData.CUSTOM_CSS, model.customCss() != null)
                // scripts only where needed: search page, forms with steps or conditions
                .data(TemplateData.SCRIPTS, List.of())
                .data(TemplateData.SEARCH_HREF, this.themes.hasSearch(this.themes.themeOf(model)) ? SiteViews.paths(model).search(view) : null)
                .data(TemplateData.FEED_HREF, feedHref(model, view, mode))
                .data(TemplateData.EXTENSION_LINKS, extensionLinks(model, language))
                .data(TemplateData.EDIT, mode.edit())
                .data(TemplateData.HTML_CLASSES, htmlClasses(model.design()))
                .data(TemplateData.BODY_CLASSES, bodyClasses(model.design()))
                .data(TemplateData.NAV_PANEL, model.design().nav() == Nav.PANEL)
                .data(TemplateData.SHOW_NAME, model.design().showName() || logo == null)
                .data(TemplateData.LOGO, logo == null ? null : Map.of(
                        TemplateData.SRC, this.media.mediaUrl(mode, logo, this.logoWidth(logo)),
                        TemplateData.WIDTH, String.valueOf(logo.width()),
                        TemplateData.HEIGHT, String.valueOf(logo.height())))
                // the icons are files of the published website — the previews show no page of their own in a tab
                .data(TemplateData.ICONS, mode == SiteRenderer.PUBLIC)
                .data(TemplateData.ICON_SVG, logo == null || logo.isSvg())
                .data(TemplateData.LANG, language)
                .data(TemplateData.SITE_NAME, model.siteName())
                .data(TemplateData.NOINDEX, !model.searchEngines())
                .data(TemplateData.HOME_HREF, model.homeHrefs().getOrDefault(view, "/"))
                .data(TemplateData.CURRENT_PATH, currentPath)
                .data(TemplateData.MAIN_MENU, model.mainMenus().getOrDefault(view, List.of()))
                .data(TemplateData.BREADCRUMBS, MenuWay.breadcrumbs(model.mainMenus().getOrDefault(view, List.of()), currentPath))
                .data(TemplateData.SECTION, MenuWay.section(model.mainMenus().getOrDefault(view, List.of()), currentPath))
                .data(TemplateData.FOOTER_COLUMNS, footerColumns(model))
                .data(TemplateData.FOOTER_COLUMN_COUNT, model.footerColumns())
                .data(TemplateData.FOOTER_TONE, footerTone(model))
                .data(TemplateData.FOOTER_SEGMENTS, this.footerSegments(model, view, currentPath, mode))
                .data(TemplateData.FOOTER_EDIT, footerEdit(mode))
                .data(TemplateData.COUNTRY, model.country())
                .data(TemplateData.CONTACT_BAR, this.contactBar(model, view))
                .data(TemplateData.SIGN_HREF, this.signLanguageHref(model, view));
        withoutPage(instance);
        instance.setLocale(Locale.forLanguageTag(language));
        return instance;
    }

    /** What a page sets, all still empty; the callers only override what they have (a later data() wins). */
    private static void withoutPage(final TemplateInstance instance) {
        instance
                .data(TemplateData.NOTICE, null)
                .data(TemplateData.POST_DATE, null)
                .data(TemplateData.HERO_FIRST, false)
                .data(TemplateData.TITLE, null)
                .data(TemplateData.LEAD, null)
                .data(TemplateData.IS_POST, false)
                .data(TemplateData.DESCRIPTION, null)
                .data(TemplateData.CANONICAL, null)
                .data(TemplateData.SHARE_IMAGE, null)
                .data(TemplateData.SHARE_LOCALE, null)
                .data(TemplateData.STRUCTURED_DATA, null)
                .data(TemplateData.ALTERNATES, List.of())
                .data(TemplateData.LANGUAGE_LINKS, List.of())
                .data(TemplateData.EASY_HREF, null)
                .data(TemplateData.NORMAL_HREF, null)
                .data(TemplateData.BLOCKS, List.of());
    }

    /** The page in German Sign Language, once it is online (in any view — it is the same video for every language). */
    private String signLanguageHref(final SiteModel model, final String view) {
        if (model.signLanguagePageId() == null) {
            return null;
        }
        final PageView page = SiteViews.pageIn(model, model.signLanguagePageId(), view);
        return page == null ? null : page.path();
    }
    /**
     * The footer with columns shows contact and opening hours of the website — nothing typed twice: its main address and the first opening hours on
     * its pages (the home page first). Null / empty when there is none.
     */
    private Map<String, String> footerContact(final SiteModel model) {
        return SiteViews.addressValues(model.addresses().main());
    }
    /** The modifier of the footer's class — empty for light, also for a model made without a footer (tests). */
    private static String footerTone(final SiteModel model) {
        return Objects.requireNonNullElse(model.footerTone(), FooterTone.LIGHT).modifier();
    }

    /**
     * The footer is laid out in columns as soon as it has more than links and social media links in a row of their own — a footer of only those keeps
     * the simple form it had before (ticket #45).
     */
    private static boolean footerColumns(final SiteModel model) {
        return model.footer().stream().anyMatch(part -> !FooterJson.TYPE_LINKS.equals(part.type())
                && !(FooterJson.TYPE_SOCIAL.equals(part.type()) && isRow(part)));
    }

    /** The block stands in a full-width row of its own, not in a column of the grid. */
    private static boolean isRow(final FooterPart part) {
        return FooterJson.SPAN_ROW.equals(part.options().path(FooterJson.SPAN).asString(FooterJson.SPAN_COLUMN));
    }

    /**
     * The footer in the order of its blocks: a grid of columns, a full-width row, again a grid of the columns after it … — always one grid first (as
     * before, also empty), the social media links of a footer made before as the row below it. Each: {@code row} and its {@code parts}.
     */
    private List<Map<String, Object>> footerSegments(final SiteModel model, final String view, final String currentPath, final Mode mode) {
        final List<Map<String, Object>> segments = new ArrayList<>();
        List<RawString> grid = new ArrayList<>();
        segments.add(segment(false, grid));
        for (final Map.Entry<FooterPart, RawString> rendered : this.footerParts(model, view, currentPath, mode)) {
            if (isRow(rendered.getKey())) {
                segments.add(segment(true, List.of(rendered.getValue())));
                grid = null;
                continue;
            }
            if (grid == null) {
                grid = new ArrayList<>();
                segments.add(segment(false, grid));
            }
            grid.add(rendered.getValue());
        }
        return segments;
    }

    private static Map<String, Object> segment(final boolean row, final List<RawString> parts) {
        return Map.of(TemplateData.ROW, row, TemplateData.PARTS, parts);
    }

    /**
     * The blocks of the footer in the view and their order, each by its template {@code footer/<type>.html}. A block with nothing to show (no address,
     * no opening hours, no link in this view) is left out. A row other than the social media links (whose template has the row of before) gets a
     * full-width container of its own.
     */
    private List<Map.Entry<FooterPart, RawString>> footerParts(final SiteModel model, final String view, final String currentPath, final Mode mode) {
        final String theme = this.themes.themeOf(model);
        final EditMarks edit = footerEdit(mode);
        final String language = Languages.base(view);
        final String locale = model.country().locale(language).toLanguageTag();
        final List<Map.Entry<FooterPart, RawString>> parts = new ArrayList<>();
        int linkLists = 0;
        for (final FooterPart part : model.footer()) {
            // the first list of links keeps its name alone, as before; a further one is told apart by its number
            Integer linksNumber = null;
            if (FooterJson.TYPE_LINKS.equals(part.type())) {
                linkLists++;
                if (linkLists > 1) {
                    linksNumber = linkLists;
                }
            }
            final Template template = this.themes.template(theme, FOOTER_TEMPLATES + part.type() + TEMPLATE_SUFFIX);
            if (template == null) {
                Log.warnf("footer block type '%s' not supported by theme '%s', skipped", part.type(), theme);
                continue;
            }
            final TemplateInstance instance = template.instance()
                    .data(TemplateData.SITE_NAME, model.siteName())
                    .data(TemplateData.LINKS_NUMBER, linksNumber)
                    .data(TemplateData.EDIT, edit)
                    .data(TemplateData.COUNTRY, model.country())
                    .data(TemplateData.LOCALE, locale)
                    .data(TemplateData.CURRENT_PATH, currentPath)
                    .data(TemplateData.SHOW_NAME, part.options().path(FooterJson.SHOW_NAME).asBoolean(false))
                    .data(TemplateData.FOOTER_TEXT, part.texts().get(view))
                    .data(TemplateData.FOOTER_MENU, part.links().getOrDefault(view, List.of()))
                    .data(TemplateData.FOOTER_CONTACT, this.footerContact(model, part))
                    .data(TemplateData.FOOTER_HOURS, FooterJson.TYPE_HOURS.equals(part.type()) ? this.footerHours(model, view) : List.of())
                    .data(TemplateData.FOOTER_SOCIAL, footerSocial(model, part))
                    .data(TemplateData.ROW, isRow(part))
                    .data(TemplateData.IMAGE, this.footerImage(model, part, view, mode));
            instance.setLocale(Locale.forLanguageTag(language));
            final String rendered = instance.render();
            // the layout puts each on a line of its own
            final String trimmed = rendered.endsWith("\n") ? rendered.substring(0, rendered.length() - 1) : rendered;
            String html = trimmed;
            if (isRow(part) && !FooterJson.TYPE_SOCIAL.equals(part.type()) && !trimmed.isBlank()) {
                html = "  <div class=\"cayu-container cayu-footer__row\">\n" + trimmed + "\n  </div>";
            }
            if (edit.isActive() && !part.id().isEmpty()) {
                // in the editor also a block with nothing to show yet: it can still be chosen, moved or removed
                parts.add(Map.entry(part, SiteRenderer.editWrapper(part.id(), part.type(), html, false, true)));
            } else if (!html.isBlank()) {
                parts.add(Map.entry(part, new RawString(html)));
            }
        }
        return parts;
    }

    /**
     * The marks of the editor in the footer: only in the editor preview — the footer is no part of the page, so the accessibility check (which marks
     * the page's blocks) and every other rendering leave it unmarked.
     */
    private static EditMarks footerEdit(final Mode mode) {
        if (mode == SiteRenderer.PREVIEW) {
            return EditMarks.ON;
        }
        return EditMarks.OFF;
    }

    /** The media the footer shows (its images) — the website needs their files. */
    List<String> footerMedia(final SiteModel model) {
        return model.footer().stream().filter(part -> FooterJson.TYPE_IMAGE.equals(part.type()))
                .map(part -> part.data().path(FooterJson.IMAGE).asString("")).filter(model.media()::containsKey).toList();
    }

    /** The image of a footer-image block: where, its description in the view and its size — null without one. */
    private Map<String, String> footerImage(final SiteModel model, final FooterPart part, final String view, final Mode mode) {
        if (!FooterJson.TYPE_IMAGE.equals(part.type())) {
            return null;
        }
        final MediaFile file = model.media().get(part.data().path(FooterJson.IMAGE).asString(""));
        if (file == null || !file.isImage()) {
            return null;
        }
        final String alt = SiteViews.textIn(part.data().path(FooterJson.ALT), view);
        return Map.of(TemplateData.SRC, this.media.mediaUrl(mode, file, this.logoWidth(file)), TemplateData.ALT, alt == null ? "" : alt,
                TemplateData.WIDTH, String.valueOf(file.width()), TemplateData.HEIGHT, String.valueOf(file.height()));
    }

    /**
     * The social media links of the website (one list, setting "social") for its block: where, the platform's name for screen readers, its icon (an
     * SVG hidden from them).
     */
    private static List<Map<String, String>> footerSocial(final SiteModel model, final FooterPart part) {
        final List<Map<String, String>> links = new ArrayList<>();
        if (!FooterJson.TYPE_SOCIAL.equals(part.type())) {
            return links;
        }
        for (final SocialLinkDto link : model.social()) {
            links.add(Map.of(TemplateData.HREF, link.url(), TemplateData.LABEL, SocialPlatforms.name(link.platform(), link.url()),
                    TemplateData.ICON, SiteIcons.socialSvg(link.platform())));
        }
        return links;
    }

    /** The address a footer-contact block shows: the one chosen, else the website's main address. */
    private Map<String, String> footerContact(final SiteModel model, final FooterPart part) {
        if (!FooterJson.TYPE_CONTACT.equals(part.type())) {
            return null;
        }
        final String id = part.data().path(FooterJson.ADDRESS).asString("");
        final JsonNode chosen = id.isEmpty() ? null : model.addresses().find(id);
        return SiteViews.addressValues(chosen != null ? chosen : model.addresses().main());
    }

    /** Whether the footer shows opening hours (a block footer-hours) — then {@link #footerHours} are the website's hours, also for a contact card. */
    static boolean showsHours(final SiteModel model) {
        return model.footer().stream().anyMatch(part -> FooterJson.TYPE_HOURS.equals(part.type()));
    }

    /** The opening hours the footer shows in this view: the days of the first block opening-hours, home page first — days without times left out. */
    List<Map<String, String>> footerHours(final SiteModel model, final String view) {
        return daysOf(this.firstBlock(model, view, Components.OPENING_HOURS));
    }

    /** The days of a block opening-hours with their times — those without a day or times left out; none for no block. */
    static List<Map<String, String>> daysOf(final JsonNode data) {
        final List<Map<String, String>> days = new ArrayList<>();
        if (data == null) {
            return days;
        }
        for (final JsonNode entry : data.path(Components.FIELD_DAYS)) {
            final Map<String, String> day = new LinkedHashMap<>();
            for (final String field : List.of(DAY, FROM, TO, FROM2, TO2)) {
                day.put(field, entry.path(field).asString(""));
            }
            if (!day.get(DAY).isEmpty() && !day.get(FROM).isEmpty() && !day.get(TO).isEmpty()) {
                days.add(day);
            }
        }
        return days;
    }
    /** The data of the first block of a type on the pages of this view — the home page first, then by address. */
    private JsonNode firstBlock(final SiteModel model, final String view, final String type) {
        return this.pagesFirstHome(model, view)
                .flatMap(page -> blocksOf(page, type))
                .map(block -> block.path(BlockJson.DATA))
                .findFirst().orElse(null);
    }

    /** The first page of the view with a block of this type — the home page first, then by address; null without one. */
    private PageView firstPageWith(final SiteModel model, final String view, final String type) {
        return this.pagesFirstHome(model, view).filter(page -> blocksOf(page, type).findAny().isPresent()).findFirst().orElse(null);
    }

    private Stream<PageView> pagesFirstHome(final SiteModel model, final String view) {
        final String home = model.homeHrefs().get(view);
        return model.pages().stream()
                .filter(page -> page.view().equals(view))
                .sorted(Comparator.comparing((PageView page) -> !page.path().equals(home)).thenComparing(PageView::path));
    }

    private static Stream<JsonNode> blocksOf(final PageView page, final String type) {
        return StreamSupport.stream(page.blocks().spliterator(), false).filter(block -> type.equals(block.path(BlockJson.TYPE).asString()));
    }

    /**
     * The bar above the header (ticket #24): phone and mail of the main address and the page with the opening hours — nothing typed twice. Null
     * while the design has none or there is nothing to show.
     */
    private Map<String, String> contactBar(final SiteModel model, final String view) {
        if (!model.design().contactBar()) {
            return null;
        }
        // every key is there (the template reads each), "" where there is nothing
        final Map<String, String> bar = new LinkedHashMap<>();
        final Map<String, String> contact = Objects.requireNonNullElse(this.footerContact(model), Map.of());
        for (final ContactField field : List.of(ContactField.PHONE, ContactField.EMAIL)) {
            bar.put(field.key(), contact.getOrDefault(field.key(), ""));
        }
        final PageView hours = this.firstPageWith(model, view, Components.OPENING_HOURS);
        bar.put(TemplateData.HOURS_HREF, hours != null ? hours.path() : "");
        if (bar.values().stream().allMatch(String::isEmpty)) {
            return null;
        }
        return bar;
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
        return new String(this.themes.readAsset(SiteAssets.COLORS + palette + ".css"), StandardCharsets.UTF_8);
    }
    /**
     * Classes of {@code <html>} from the design: corners and font. On {@code <html>}, not {@code <body>}: the typescale tokens on {@code :root} are
     * made from the typeface tokens and would not follow a change further down (tokens.css).
     */
    private static String htmlClasses(final DesignDto design) {
        return design.corners().htmlClass() + " " + design.font().htmlClass();
    }
    /**
     * Classes of {@code <body>} from the design: menu, background, shape of portraits, width and colour of the header (each only when chosen), sticky header —
     * the themes and palettes style them (design-choices.json).
     */
    private static String bodyClasses(final DesignDto design) {
        final List<String> classes = classesOfEveryPage(design);
        final HeaderTone headerTone = Objects.requireNonNullElse(design.headerTone(), HeaderTone.THEME);
        if (headerTone != HeaderTone.THEME) {
            classes.add(headerTone.bodyClass());
        }
        if (headerTone == HeaderTone.PRIMARY && design.scheme() == Scheme.BRAND) {
            classes.add(CoreClasses.BRAND_HEADER);
        }
        if (design.stickyHeader()) {
            classes.add(CoreClasses.STICKY_HEADER);
        }
        return String.join(" ", classes);
    }

    /**
     * The same for a page whose header lies on its first photo: no colour of its own there, and it scrolls away with the photo — its light text would
     * end up on the light page.
     */
    static String bodyClassesOnPhoto(final DesignDto design) {
        final List<String> classes = classesOfEveryPage(design);
        classes.add(CoreClasses.HEADER_ON_PHOTO);
        return String.join(" ", classes);
    }

    private static List<String> classesOfEveryPage(final DesignDto design) {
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
        return classes;
    }
    /**
     * Short hash of the stylesheets, appended as {@code ?v=} — browsers keep /assets/ for a week (Caddy), so a new
     * design or a new version of the theme must come under a new address to be seen at once.
     */
    String assetVersion(final SiteModel model) {
        final String theme = this.themes.themeOf(model);
        final String themeHash = this.themeAssetHashes.computeIfAbsent(theme, key -> this.sha256(
                this.themes.readAsset(SiteThemes.TOKENS_CSS), this.themes.themeCss(key),
                this.themes.readAsset(SiteAssets.SEARCH_SCRIPT), this.themes.readAsset(SiteAssets.FORMS_SCRIPT),
                this.themes.readAsset(SiteAssets.COPY_SCRIPT)));
        final String custom = model.customCss() != null ? model.customCss() : "";
        return this.sha256(utf8(themeHash), utf8(this.designCss(model.design())), utf8(custom)).substring(0, 12);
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
    /** The version of the logo the header shows: a drawing itself (sharp at any size), a picture at LOGO_WIDTH if it has that version. */
    private Integer logoWidth(final MediaFile logo) {
        if (logo.isSvg() || !logo.variantWidths().contains(LOGO_WIDTH)) {
            return null;
        }
        return LOGO_WIDTH;
    }

    /** Logo from the design settings, if it is an uploaded image or drawing. */
    MediaFile logo(final SiteModel model) {
        final UUID logoId = model.design().logoId();
        final MediaFile file = logoId == null ? null : model.media().get(logoId.toString());
        if (file != null && MediaKind.fitsAsLogo(file.mimeType())) {
            return file;
        }
        return null;
    }

    private static byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** The links of programs next to CaYu for the header, named in the language of the page — else the website's, else any the program gives. */
    static List<Map<String, Object>> extensionLinks(final SiteModel model, final String language) {
        final List<Map<String, Object>> links = new ArrayList<>();
        for (final SiteModel.ExtensionLink link : model.extensionLinks()) {
            String label = link.name().get(language);
            if (label == null) {
                label = link.name().getOrDefault(model.defaultLanguage(), link.name().values().iterator().next());
            }
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put(TemplateData.HREF, link.href());
            entry.put(TemplateData.LABEL, label);
            entry.put(TemplateData.ICON, link.icon());
            links.add(entry);
        }
        return links;
    }
}
