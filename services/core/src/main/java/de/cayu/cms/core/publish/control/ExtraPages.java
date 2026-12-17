package de.cayu.cms.core.publish.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import io.quarkus.qute.Location;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.publish.control.SiteModel.PageView;

/**
 * The files of a website beside its pages: blog index and search per view, the frame for other pages, 404, the pages a form leads to,
 * sitemap and robots.txt.
 */
@ApplicationScoped
public class ExtraPages {

    private static final String INDEX_JSON = "index.json";
    /** Blog index: every post (the block itself offers 3, 6 or 9). */
    private static final int ALL_POSTS = 10_000;
    /** Text per page in the search index — enough to be found, small enough to load quickly. */
    private static final int SEARCH_TEXT_LENGTH = 3000;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteThemes themes;

    @Inject
    SiteLayout layout;

    @Inject
    BlockTemplates blockTemplates;

    @Inject
    RegistrationPages registrationPages;

    @Inject
    ArchivePages archivePages;

    @Inject
    MonthPages monthPages;

    @Inject
    IcalFiles icalFiles;

    @Inject
    SiteClock siteClock;

    @Location("site/sitemap.xml")
    Template sitemap;

    /** Everything beside the pages, into files — after the pages: the search index is made from their HTML. */
    void render(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        this.renderBlogIndexes(model, theme, layout, files);
        this.renderSearch(model, theme, layout, files);
        files.put("404.html", utf8(this.renderNotFound(model, layout)));
        if (model.frames()) {
            this.renderFrames(model, layout, files);
            this.renderLegal(model, files);
        }
        this.renderFormResults(model, layout, files);
        this.registrationPages.render(model, theme, layout, files);
        this.archivePages.render(model, theme, layout, files);
        this.monthPages.render(model, theme, layout, files);
        this.icalFiles.render(model, files);
        files.put("sitemap.xml", utf8(this.renderSitemap(model)));
        files.put("robots.txt", utf8(this.robotsTxt(model)));
    }

    /** Search engines welcome (with the sitemap) — or, switched off in the settings, kept out of every page. */
    private String robotsTxt(final SiteModel model) {
        if (model.searchEngines()) {
            return "User-agent: *\nAllow: /\nSitemap: " + SiteViews.baseUrl(this.siteConfig) + "/sitemap.xml\n";
        }
        return "User-agent: *\nDisallow: /\n";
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
        final SitePaths paths = SiteViews.paths(model);
        for (final SiteModel.FormData form : model.forms().values()) {
            for (final String view : model.homeHrefs().keySet()) {
                final SiteMessages texts = SiteTexts.messages(Languages.base(view));
                final UUID id = UUID.fromString(form.id());
                final String own = SiteViews.textIn(form.definition().get(FormJson.SUCCESS_MESSAGE), view);
                files.put(paths.formResult(id, view, true).substring(1) + SiteRenderer.INDEX_HTML, utf8(this.renderNotice(model, layout, view,
                        texts.formSentTitle(), own.isEmpty() ? texts.formSentText() : own)));
                files.put(paths.formResult(id, view, false).substring(1) + SiteRenderer.INDEX_HTML, utf8(this.renderNotice(model, layout, view,
                        texts.formFailedTitle(), texts.formFailedText())));
            }
        }
    }
    /** A page with only a title and a short text (not found, form sent/failed) — not for search engines. */
    private String renderNotice(final SiteModel model, final Template layout, final String view, final String title,
                                final String text) {
        return this.layout.layoutInstance(layout, model, view, null, SiteRenderer.PUBLIC)
                .data(TemplateData.NOTICE, Map.of(TemplateData.TITLE, title, TemplateData.TEXT, text))
                .render();
    }
    /**
     * {@code …/blog/} per view that has posts: all posts, newest first, rendered with the theme's latest-posts
     * template. Themes without it get no blog index (the posts themselves stay online). Like pages, the indexes
     * link each other: language switcher and hreflang between languages, link to/from the easy-language list.
     */
    private void renderBlogIndexes(final SiteModel model, final String theme, final Template layout,
                                   final Map<String, byte[]> files) {
        final Template list = this.themes.template(theme, SiteRenderer.BLOCK_TEMPLATES + Components.LATEST_POSTS);
        if (list == null) {
            return;
        }
        // views in the order of the settings (as the switcher on pages); only those with posts have a blog index
        final List<String> views = model.homeHrefs().keySet().stream().filter(model.posts()::containsKey).toList();
        final List<String> languages = views.stream().filter(view -> !Languages.isEasy(view)).toList();
        for (final String view : views) {
            final String language = Languages.base(view);
            final String path = SiteViews.paths(model).blog(view);
            final List<Map<String, String>> alternates = new ArrayList<>();
            final List<SiteModel.LanguageLink> languageLinks = new ArrayList<>();
            if (languages.size() > 1) {
                for (final String other : languages) {
                    final String otherPath = SiteViews.paths(model).blog(other);
                    alternates.add(Map.of(TemplateData.HREFLANG, other, TemplateData.HREF, SiteViews.baseUrl(this.siteConfig) + otherPath));
                    languageLinks.add(new SiteModel.LanguageLink(other, SiteTexts.languageName(other), otherPath,
                            other.equals(language)));
                }
                if (languages.contains(model.defaultLanguage())) {
                    alternates.add(Map.of(TemplateData.HREFLANG, "x-default",
                            TemplateData.HREF, SiteViews.baseUrl(this.siteConfig) + SiteViews.paths(model).blog(model.defaultLanguage())));
                }
            }
            final boolean easy = Languages.isEasy(view);
            final Map<String, Object> options = new HashMap<>();
            options.put("count", ALL_POSTS);
            options.put("background", "surface");
            final Map<String, Object> data = new HashMap<>();
            data.put(Components.FIELD_HEADING, null);
            final String block = this.blockTemplates.blockInstance(list, model, view, language, SiteRenderer.PUBLIC, data, options, true, true, 0).render();
            // the link to the other variant of this list, if the website has it
            String easyHref = null;
            String normalHref = null;
            if (!easy && views.contains(Languages.easy(language))) {
                easyHref = SiteViews.paths(model).blog(Languages.easy(language));
            } else if (easy && views.contains(language)) {
                normalHref = SiteViews.paths(model).blog(language);
            }
            final String html = this.layout.layoutInstance(layout, model, view, path, SiteRenderer.PUBLIC)
                    .data(TemplateData.TITLE, SiteTexts.messages(language).posts())
                    .data(TemplateData.CANONICAL, SiteViews.baseUrl(this.siteConfig) + path)
                    // hreflang only between real language versions; the easy variant shares its language
                    .data(TemplateData.ALTERNATES, easy ? List.of() : alternates)
                    .data(TemplateData.LANGUAGE_LINKS, languageLinks)
                    .data(TemplateData.EASY_HREF, easyHref)
                    .data(TemplateData.NORMAL_HREF, normalHref)
                    .data(TemplateData.BLOCKS, List.of(new RawString(block)))
                    .render();
            files.put(path.substring(1) + SiteRenderer.INDEX_HTML, utf8(html));
            this.renderFeed(model, view, files);
        }
    }

    /** The feed of the posts of a view, beside the page with all of them. */
    private void renderFeed(final SiteModel model, final String view, final Map<String, byte[]> files) {
        final String base = SiteViews.baseUrl(this.siteConfig);
        final String language = Languages.base(view);
        final String feedPath = SiteViews.paths(model).feed(view);
        final String title = model.siteName() + ": " + SiteTexts.messages(language).posts();
        final AtomFeed.Feed feed = new AtomFeed.Feed(title, language, base + feedPath, base + SiteViews.paths(model).blog(view), base,
                this.siteClock.zone());
        final String xml = AtomFeed.of(model.posts().getOrDefault(view, List.of()), feed, model.siteName());
        if (xml != null) {
            files.put(feedPath.substring(1), utf8(xml));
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
            final String html = this.layout.layoutInstance(layout, model, view, null, SiteRenderer.PUBLIC)
                    .data(TemplateData.LANGUAGE_LINKS, languageLinks)
                    .render();
            final Map<String, Object> frame = SiteFrame.of(html, view, model.siteName());
            try {
                files.put(SiteRenderer.ASSETS + SiteFrame.FILE_PREFIX + view + SiteFrame.FILE_SUFFIX, this.objectMapper.writeValueAsBytes(frame));
            } catch (final JacksonException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
    /** The legal texts per language for another program under the same domain (SiteLegal) — from the pages just rendered. */
    private void renderLegal(final SiteModel model, final Map<String, byte[]> files) {
        final List<String> languages = model.homeHrefs().keySet().stream().filter(view -> !Languages.isEasy(view)).toList();
        for (final String view : languages) {
            final Map<String, Object> legal = SiteLegal.of(model, view, files);
            try {
                files.put(SiteRenderer.ASSETS + SiteLegal.FILE_PREFIX + view + SiteFrame.FILE_SUFFIX, this.objectMapper.writeValueAsBytes(legal));
            } catch (final JacksonException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    /**
     * {@code …/search/} per view: the theme's search page with the list of all pages (works without JavaScript) and
     * {@code index.json} for {@code search.js} — title, address, description and the text of each page, taken from
     * its generated HTML, so every component is searchable as it is shown.
     */
    private void renderSearch(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        if (!this.themes.hasSearch(theme)) {
            return;
        }
        final Template search = this.themes.template(theme, SiteThemes.SEARCH_TEMPLATE);
        for (final String view : model.homeHrefs().keySet()) {
            final String language = Languages.base(view);
            final String path = SiteViews.paths(model).search(view);
            final List<Map<String, String>> entries = new ArrayList<>();
            for (final PageView page : model.pages()) {
                final byte[] html = page.view().equals(view) ? files.get(page.path().substring(1) + SiteRenderer.INDEX_HTML) : null;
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
            } catch (final JacksonException exception) {
                throw new IllegalStateException(exception);
            }
            final TemplateInstance body = search.instance()
                    .data(TemplateData.SEARCH_HREF, path)
                    .data(TemplateData.INDEX_URL, path + INDEX_JSON)
                    .data(TemplateData.PAGES, entries);
            body.setLocale(Locale.forLanguageTag(language));
            final String html = this.layout.layoutInstance(layout, model, view, path, SiteRenderer.PUBLIC)
                    .data(TemplateData.TITLE, SiteTexts.messages(language).search())
                    .data(TemplateData.CANONICAL, SiteViews.baseUrl(this.siteConfig) + path)
                    .data(TemplateData.SCRIPTS, List.of(SiteAssets.SEARCH_SCRIPT))
                    .data(TemplateData.BLOCKS, List.of(new RawString(body.render())))
                    .render();
            files.put(path.substring(1) + SiteRenderer.INDEX_HTML, utf8(html));
        }
    }
    private String renderSitemap(final SiteModel model) {
        final List<Map<String, String>> entries = new ArrayList<>(model.pages().stream()
                .map(page -> {
                    final Map<String, String> entry = new LinkedHashMap<>();
                    entry.put(TemplateData.LOC, SiteViews.baseUrl(this.siteConfig) + page.path());
                    entry.put(TemplateData.LAST_MODIFIED, page.publishedAt() == null ? null
                            : DateTimeFormatter.ISO_LOCAL_DATE.format(page.publishedAt().atZone(ZoneOffset.UTC)));
                    return entry;
                })
                .toList());
        for (final String view : model.posts().keySet()) {
            final Map<String, String> entry = new LinkedHashMap<>();
            entry.put(TemplateData.LOC, SiteViews.baseUrl(this.siteConfig) + SiteViews.paths(model).blog(view));
            entry.put(TemplateData.LAST_MODIFIED, null);
            entries.add(entry);
        }
        return this.sitemap.data(TemplateData.ENTRIES, entries).render();
    }

    private static byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
