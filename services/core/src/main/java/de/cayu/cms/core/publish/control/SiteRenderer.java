package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.extension.control.ExtensionContent;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.media.control.ImageCrops.Crop;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.Nav;

/**
 * Renders a {@link SiteModel} with the selected theme into the files of the public website (relative path →
 * bytes). All output is escaped by Qute; only rendered blocks and sanitized formatted text are inserted raw.
 *
 * <p>A theme lives in {@code services/themes/<theme>/}: {@code layout.html}, {@code blocks/<type>.html},
 * {@code theme.css}.</p>
 *
 * <p>The parts: SiteThemes (theme, templates, assets), SiteLayout (around every page), BlockTemplates and BlockFields (one block and its
 * fields), SiteMedia (images and their files), ExtraPages (blog, search, frame, 404, sitemap), MenuWay and SiteViews (small helpers).</p>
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

    /** Files and folders of the website and of the theme. */
    static final String INDEX_HTML = "index.html";
    static final String ASSETS = "assets/";
    /** Templates of a theme: the page around everything, one per block type ("blocks/text"). */
    private static final String LAYOUT = "layout";
    static final String BLOCK_TEMPLATES = "blocks/";
    /** The template of every block of a program next to CaYu, and what it gets: the cleaned HTML and the key of the block (for a class). */
    private static final String EXTENSION_TEMPLATE = "extension";
    private static final String EXTENSION_HTML = "html";
    private static final String EXTENSION_KEY = "key";
    /** Type of a block, used as the name of its template file: small letters, digits, "-". "text-image" ✓, "../x" ✗. */
    private static final Pattern BLOCK_TYPE = Pattern.compile("^[a-z0-9-]{1,50}$");
    /** Length of a UUID — what comes after it in the used media is a section ({@code -crop-…}). */
    private static final int MEDIA_ID_LENGTH = 36;
    /** What the hero (components/hero.json) is asked for the header on its photo: its photo, as background of the text, and not as a tile. */
    private static final String HERO_IMAGE = "image";
    private static final String HERO_IMAGE_STYLE = "imageStyle";
    private static final String HERO_COVER = "cover";
    private static final String HERO_COVER_SIZE = "coverSize";
    private static final String HERO_TILE = "tile";

    @Inject
    SiteThemes themes;

    @Inject
    MonthPages monthPages;

    @Inject
    IcalFiles icalFiles;

    @Inject
    SiteMedia media;

    @Inject
    BlockFields blockFields;

    @Inject
    BlockTemplates blockTemplates;

    @Inject
    SiteLayout layout;

    @Inject
    ExtraPages extraPages;

    @Inject
    ContactCards contactCards;

    @Inject
    PinboardNotes pinboardNotes;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteConfig siteConfig;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    @Inject
    SharePreview sharePreview;

    @Inject
    StructuredData structuredData;

    public SiteFiles render(final SiteModel model) {
        final String theme = this.themes.themeOf(model);
        final Template layout = this.themes.template(theme, LAYOUT);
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
        // after all pages: the search index is made from their HTML
        this.extraPages.render(model, theme, layout, files);
        files.putAll(this.contactCards.files(model));
        for (final String asset : this.themes.designSystemAssets()) {
            files.put(ASSETS + asset, this.themes.readAsset(asset));
        }
        files.put(ASSETS + SiteAssets.THEME_CSS, this.themes.themeCss(theme));
        files.put(ASSETS + SiteAssets.SEARCH_SCRIPT, this.themes.readAsset(SiteAssets.SEARCH_SCRIPT));
        files.put(ASSETS + SiteAssets.FORMS_SCRIPT, this.themes.readAsset(SiteAssets.FORMS_SCRIPT));
        files.put(ASSETS + SiteAssets.COPY_SCRIPT, this.themes.readAsset(SiteAssets.COPY_SCRIPT));
        final String designCss = this.layout.designCss(model.design());
        files.put(ASSETS + SiteAssets.DESIGN_CSS, this.utf8(designCss));
        if (model.customCss() != null) {
            files.put(ASSETS + SiteAssets.CUSTOM_CSS, this.utf8(model.customCss()));
        }
        final MediaFile logo = this.layout.logo(model);
        files.putAll(this.media.icons(logo, model.siteName(), designCss));
        if (logo != null) {
            usedMedia.add(logo.id());
        }
        usedMedia.addAll(this.layout.footerMedia(model));
        final Map<String, Path> media = new LinkedHashMap<>();
        for (final String used : usedMedia) {
            // "<id>" or "<id>-crop-…": a section of the medium (see resolveCrop)
            final MediaFile file = model.media().get(used.substring(0, Math.min(used.length(), MEDIA_ID_LENGTH)));
            final Crop crop = used.length() > MEDIA_ID_LENGTH ? Crop.ofName(used) : null;
            if (crop != null) {
                this.media.addCrop(file, crop, media);
            } else {
                this.media.addMedia(file, media);
            }
        }
        return new SiteFiles(files, media);
    }

    /** One page as the editor shows it: same theme and templates, with edit markers, also for empty fields. */
    public String renderPreview(final SiteModel model, final PageView page) {
        final String theme = this.themes.themeOf(model);
        return this.renderPage(model, theme, this.themes.template(theme, LAYOUT), page,
                new LinkedHashSet<>(), PREVIEW);
    }

    /** One page draft as the website will show it — for the design preview, which has no editor around it. */
    public String renderAsOnWebsite(final SiteModel model, final PageView page) {
        final String theme = this.themes.themeOf(model);
        return this.renderPage(model, theme, this.themes.template(theme, LAYOUT), page, new LinkedHashSet<>(), AS_ON_WEBSITE);
    }

    /** One page with the blocks marked as in the editor and its links as on the website — for the accessibility check. */
    public String renderForCheck(final SiteModel model, final PageView page) {
        final String theme = this.themes.themeOf(model);
        return this.renderPage(model, theme, this.themes.template(theme, LAYOUT), page, new LinkedHashSet<>(), CHECK);
    }

    /**
     * One page of a website template before it is applied: as on the website (no edit markers), stylesheets and photos
     * from {@code base} ({@code <base>assets/…}, {@code <base>media/<key>/<file>}).
     */
    public String renderTemplatePreview(final SiteModel model, final PageView page, final String base) {
        final String theme = this.themes.themeOf(model);
        final Mode mode = new Mode(EditMarks.OFF, base + "assets/", base + "media/", false, true);
        return this.renderPage(model, theme, this.themes.template(theme, LAYOUT), page, new LinkedHashSet<>(), mode);
    }

    private String renderPage(final SiteModel model, final String theme, final Template layout, final PageView page,
                              final Set<String> usedMedia, final Mode mode) {
        final List<Map<String, String>> alternates = page.alternates().stream()
                .map(alternate -> Map.of(TemplateData.HREFLANG, alternate.hreflang(), TemplateData.HREF, SiteViews.baseUrl(this.siteConfig) + alternate.path()))
                .toList();
        // the media of this page on their own: its first picture is the image of a shared link
        final Set<String> pageMedia = new LinkedHashSet<>();
        final List<RawString> blocks = this.renderBlocks(model, theme, page, pageMedia, mode);
        usedMedia.addAll(pageMedia);
        final String base = SiteViews.baseUrl(this.siteConfig);
        final Map<String, String> shareImage = this.sharePreview.image(model, pageMedia, page.view(), base);
        final String jsonLd = this.structuredData.of(model, page, base, shareImage);
        // only a post shows its date
        Map<String, String> postDate = null;
        if (page.type() == PageType.POST && page.postDate() != null) {
            postDate = this.blockTemplates.dateData(page.postDate(), model.country().locale(page.htmlLang()));
        }
        final TemplateInstance instance = this.layout.layoutInstance(layout, model, page.view(), page.path(), mode);
        if (this.headerLiesOnPhoto(model, page)) {
            instance.data(TemplateData.BODY_CLASSES, SiteLayout.bodyClassesOnPhoto(model.design()));
        }
        return instance
                .data(TemplateData.POST_DATE, postDate)
                .data(TemplateData.HERO_FIRST, this.startsWithHero(page))
                .data(TemplateData.TITLE, page.title())
                .data(TemplateData.LEAD, page.lead())
                .data(TemplateData.IS_POST, page.type() == PageType.POST)
                .data(TemplateData.DESCRIPTION, page.description())
                .data(TemplateData.CANONICAL, base + page.path())
                .data(TemplateData.SHARE_IMAGE, shareImage)
                .data(TemplateData.SHARE_LOCALE, SharePreview.locale(model, page.htmlLang()))
                .data(TemplateData.STRUCTURED_DATA, jsonLd == null ? null : new RawString(jsonLd))
                .data(TemplateData.ALTERNATES, alternates)
                .data(TemplateData.LANGUAGE_LINKS, page.languageLinks())
                .data(TemplateData.EASY_HREF, page.easyHref())
                .data(TemplateData.NORMAL_HREF, page.normalHref())
                .data(TemplateData.SCRIPTS, this.scriptsOf(model, page, mode))
                .data(TemplateData.BLOCKS, blocks)
                .render();
    }

    /** In easy language: links to pages in everyday language say so ({@link EasyLinks}). */
    private String withEasyNotes(final String html, final SiteModel model, final PageView page) {
        if (!Languages.isEasy(page.view())) {
            return html;
        }
        final String easyHome = SiteViews.paths(model).home(page.view());
        final String note = SiteTexts.messages(Languages.base(page.view())).everydayLanguageNote();
        return EasyLinks.marked(html, easyHome, note);
    }

    /** The scripts the blocks of the page need — most pages none. */
    private List<String> scriptsOf(final SiteModel model, final PageView page, final Mode mode) {
        final List<String> scripts = new ArrayList<>();
        if (mode.edit().isActive()) {
            // the editor preview shows every step and field, and nothing is copied there
            return scripts;
        }
        if (this.needsFormScript(model, page)) {
            scripts.add(SiteAssets.FORMS_SCRIPT);
        }
        for (final JsonNode block : page.blocks()) {
            if (Components.DONATION.equals(block.path(BlockJson.TYPE).asString())) {
                scripts.add(SiteAssets.COPY_SCRIPT);
                break;
            }
        }
        return scripts;
    }

    /** A form on the page has several steps or conditions. */
    private boolean needsFormScript(final SiteModel model, final PageView page) {
        for (final JsonNode block : page.blocks()) {
            final SiteModel.FormData form = Components.FORM.equals(block.path(BlockJson.TYPE).asString())
                    ? model.forms().get(block.path(BlockJson.DATA).path(Components.FIELD_FORM).asString()) : null;
            if (form != null && (FormDefinition.stepsOf(form.definition()).size() > 1
                    || FormDefinition.fields(form.definition()).stream().anyMatch(field -> field.has(FormJson.CONDITION)))) {
                return true;
            }
        }
        return false;
    }

    /** A hero at the top carries the page's h1 — the layout then leaves out its own title (only one h1). */
    private boolean startsWithHero(final PageView page) {
        return !page.blocks().isEmpty() && Components.HERO.equals(page.blocks().get(0).path(BlockJson.TYPE).asString());
    }

    /**
     * The design puts the header on the photo (headerOnPhoto) and this page has one right below it, over the whole width: not with the menu at the
     * side (no header above the page) and not where the tabs of a section stand between the two.
     */
    private boolean headerLiesOnPhoto(final SiteModel model, final PageView page) {
        final DesignDto design = model.design();
        if (!design.headerOnPhoto() || design.nav() == Nav.SIDE || !this.startsWithHero(page)) {
            return false;
        }
        if (MenuWay.section(model.mainMenus().getOrDefault(page.view(), List.of()), page.path()) != null) {
            return false;
        }
        final JsonNode hero = page.blocks().get(0);
        final JsonNode options = hero.path(BlockJson.OPTIONS);
        final boolean photoBehindText = HERO_COVER.equals(options.path(HERO_IMAGE_STYLE).asString(""));
        final boolean wholeWidth = !HERO_TILE.equals(options.path(HERO_COVER_SIZE).asString(""));
        // a photo that is gone leaves a hero without one
        final String photo = hero.path(BlockJson.DATA).path(HERO_IMAGE).asString("");
        return photoBehindText && wholeWidth && model.media().containsKey(photo);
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
            final String type = block.path(BlockJson.TYPE).asString();
            if (type.startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                final RawString html = this.extensionBlock(model, theme, page, block, mode, first, number);
                if (html != null) {
                    rendered.add(html);
                    first = false;
                    number++;
                }
                continue;
            }
            final Optional<ComponentSchema> schema = this.componentRegistry.find(type);
            Template template = null;
            if (schema.isPresent() && BLOCK_TYPE.matcher(type).matches()) {
                template = this.themes.template(theme, BLOCK_TEMPLATES + type);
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
                final BlockFields.Shown shown = new BlockFields.Shown(page.view(), model, usedMedia, mode);
                this.blockFields.resolve(schema.get().fields(), data, shown);
                if (Components.PINBOARD.equals(type)) {
                    this.pinboardNotes.addTo(data, shown, model.country().locale(page.htmlLang()));
                }
                this.contactCards.addTo(data, block, model, page, mode);
                final Map<String, Object> values = this.blockTemplates.blockValues(type, data, model, page.view(), model.country().locale(page.htmlLang()), mode);
                this.linkOwnPages(values, model, page, block);
                final String html = this.blockTemplates.blockInstance(template, model, page.view(), page.htmlLang(), mode, values,
                        this.objectMapper.convertValue(this.componentValidator.prepareOptions(schema.get(), block.get(BlockJson.OPTIONS)), BlockTemplates.MAP),
                        first, false, number).render();
                rendered.add(mode.edit().isActive() ? this.editWrapper(block, html, false) : new RawString(this.withEasyNotes(html, model, page)));
                first = false;
                number++;
            } catch (final RuntimeException exception) {
                Log.warnf("block '%s' of type '%s' could not be rendered, skipped (page %s): %s",
                        block.path(BlockJson.ID).asString(), type, page.path(), exception.getMessage());
            }
        }
        return rendered;
    }

    /** The links from an events block to its page of past dates, its months and its calendar file, each where the block has one. */
    private void linkOwnPages(final Map<String, Object> values, final SiteModel model, final PageView page, final JsonNode block) {
        final int archive = NumberedBlocks.numberOf(page.blocks(), block, ArchivePages::wanted);
        if (archive != NumberedBlocks.NONE) {
            values.put(BlockTemplates.ARCHIVE_HREF, SiteViews.paths(model).archive(page.pageId(), archive, page.view()));
        }
        final int months = NumberedBlocks.numberOf(page.blocks(), block, MonthPages::wanted);
        if (months != NumberedBlocks.NONE) {
            this.monthPages.link(values, model, page, months);
        }
        final int calendar = NumberedBlocks.numberOf(page.blocks(), block, IcalFiles::wanted);
        if (calendar != NumberedBlocks.NONE) {
            this.icalFiles.link(values, model, page.pageId(), calendar, page.view());
        }
    }

    /**
     * A block of a program next to CaYu: its HTML as asked before (ExtensionContent), in the theme's {@code blocks/extension.html}. Without HTML (the
     * frame is off, the program did not answer) it is left out — in the editor an empty placeholder stays, so it can still be moved or deleted.
     */
    private RawString extensionBlock(final SiteModel model, final String theme, final PageView page, final JsonNode block, final Mode mode,
                                     final boolean first, final int number) {
        final String html = model.extensions().get(ExtensionContent.key(block.path(BlockJson.ID).asString(), page.view()));
        final Template template = this.themes.template(theme, BLOCK_TEMPLATES + EXTENSION_TEMPLATE);
        if (html == null || template == null) {
            Log.debugf("block %s of type %s has no HTML, left out (page %s)", block.path(BlockJson.ID).asString(), block.path(BlockJson.TYPE).asString(),
                    page.path());
            if (mode.edit().isActive()) {
                return this.editWrapper(block, "", false);
            }
            return null;
        }
        final Map<String, Object> values = Map.of(EXTENSION_HTML, new RawString(html), EXTENSION_KEY, ExtensionBlocks.keyOf(block.path(BlockJson.TYPE).asString()));
        final String rendered = this.blockTemplates.blockInstance(template, model, page.view(), page.htmlLang(), mode, values, Map.of(), first, false, number)
                .render();
        if (mode.edit().isActive()) {
            return this.editWrapper(block, rendered, false);
        }
        return new RawString(rendered);
    }

    /** Editor only: wraps a block so the admin finds it (id and type are validated, safe in attributes). */
    private RawString editWrapper(final JsonNode block, final String html, final boolean unknown) {
        return editWrapper(block.path(BlockJson.ID).asString(), block.path(BlockJson.TYPE).asString(), html, unknown, false);
    }

    /** Editor only: a block wrapped so the admin finds it — {@code footer}: one of the footer (ticket #45), changed for every page. */
    static RawString editWrapper(final String id, final String type, final String html, final boolean unknown, final boolean footer) {
        final String unknownMark = unknown ? " data-cayu-unknown" : "";
        final String footerMark = footer ? " data-cayu-footer" : "";
        return new RawString("<div class=\"" + CoreClasses.EDIT_BLOCK + "\" " + EditMarks.BLOCK + "=\"" + SiteViews.attr(id)
                + "\" data-cayu-type=\"" + SiteViews.attr(type) + "\"" + unknownMark + footerMark + ">" + html + "</div>");
    }

    private byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
