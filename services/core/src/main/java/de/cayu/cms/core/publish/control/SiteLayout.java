package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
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

import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;
import de.cayu.cms.core.setting.boundary.Background;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.Footer;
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
    private static final String DAY = "day";
    private static final String FROM = "from";
    private static final String TO = "to";
    /** Width of the logo version the header shows (pixels) — sharp on high-density screens at its shown size. */
    static final int LOGO_WIDTH = 480;

    @Inject
    SiteThemes themes;

    @Inject
    SiteMedia media;

    /** Hash of tokens.css + theme.css per theme — files of the application, unchanged while it runs. */
    private final Map<String, String> themeAssetHashes = new ConcurrentHashMap<>();

    TemplateInstance layoutInstance(final Template layout, final SiteModel model, final String view,
                                            final String currentPath, final Mode mode) {
        final String language = Languages.base(view);
        final MediaFile logo = this.logo(model);
        final TemplateInstance instance = layout.instance()
                .data(TemplateData.ASSET_BASE, mode.assetBase())
                .data(TemplateData.ASSET_VERSION, this.assetVersion(model))
                // scripts only where needed: search page, forms with steps or conditions
                .data(TemplateData.SCRIPTS, List.of())
                .data(TemplateData.SEARCH_HREF, this.themes.hasSearch(this.themes.themeOf(model)) ? SiteViews.paths(model).search(view) : null)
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
                .data(TemplateData.FOOTER_MENU, model.footerMenus().getOrDefault(view, List.of()))
                .data(TemplateData.FOOTER_COLUMNS, model.design().footer() == Footer.COLUMNS)
                .data(TemplateData.FOOTER_TEXT, model.footerTexts().get(view))
                .data(TemplateData.FOOTER_CONTACT, this.footerContact(model))
                .data(TemplateData.COUNTRY, model.country())
                .data(TemplateData.FOOTER_HOURS, this.footerHours(model, view))
                .data(TemplateData.FOOTER_SOCIAL, footerSocial(model))
                .data(TemplateData.CONTACT_BAR, this.contactBar(model, view))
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
    /** The social media links of the footer: where, the platform's name for screen readers, its icon (an SVG hidden from them). */
    private static List<Map<String, String>> footerSocial(final SiteModel model) {
        final List<Map<String, String>> links = new ArrayList<>();
        for (final SocialLinkDto link : model.social()) {
            links.add(Map.of(TemplateData.HREF, link.url(), TemplateData.LABEL, SocialPlatforms.name(link.platform(), link.url()),
                    TemplateData.ICON, SiteIcons.socialSvg(link.platform())));
        }
        return links;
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
        return StreamSupport.stream(page.blocks().spliterator(), false).filter(block -> type.equals(block.path(BlockJson.TYPE).asText()));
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
        final String theme = this.themes.themeOf(model);
        final String themeHash = this.themeAssetHashes.computeIfAbsent(theme, key -> this.sha256(
                this.themes.readAsset(SiteThemes.TOKENS_CSS), this.themes.themeCss(key),
                this.themes.readAsset(SiteAssets.SEARCH_SCRIPT), this.themes.readAsset(SiteAssets.FORMS_SCRIPT)));
        return this.sha256(utf8(themeHash), utf8(this.designCss(model.design()))).substring(0, 12);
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
