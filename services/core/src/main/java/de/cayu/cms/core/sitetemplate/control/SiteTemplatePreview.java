package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.country.control.CountrySuggestions;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuLevels;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.publish.control.FooterParts;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.FormData;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteModel.PostLink;
import de.cayu.cms.core.publish.control.SiteModel;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteRenderer;
import de.cayu.cms.core.publish.control.TextSummary;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.template.control.PageTemplateService;

/**
 * A website template shown before it is applied — the way the website would look, built in memory from the template
 * (nothing is saved): its pages with the example basics in their {@code [[…]]}, its menus, photos and design.
 */
@ApplicationScoped
public class SiteTemplatePreview {

    @Inject
    TemplateCalendar templateCalendar;

    @Inject
    TemplatePinboard templatePinboard;

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    CountrySuggestions countrySuggestions;

    @Inject
    TemplateContent templateContent;

    @Inject
    PageTemplateService pageTemplateService;

    @Inject
    SiteRenderer siteRenderer;

    /** Width and height of a template's photo ({@code <key>/<file>}) — read once, the files do not change. */
    private final Map<String, int[]> sizes = new ConcurrentHashMap<>();

    /** A page of the preview: its address and title, in the order of the template. */
    public record Page(String path, String title) {
    }

    public Uni<List<Page>> pages(final String key) {
        final Uni<SiteModel> model = this.model(key);
        return model.map(loaded -> loaded.pages().stream().map(page -> new Page(page.path(), page.title())).toList());
    }

    /** The page at that address as HTML; empty if the template has none there. */
    public Uni<Optional<String>> render(final String key, final String path, final String base) {
        final Uni<SiteModel> model = this.model(key);
        return model.map(loaded -> loaded.pages().stream()
                .filter(page -> page.path().equals(path))
                .findFirst()
                .map(page -> this.siteRenderer.renderTemplatePreview(loaded, page, base)));
    }

    public Optional<DesignDto> design(final String key) {
        return this.siteTemplates.find(key).map(template -> this.templateContent.design(template.path(TemplateJson.DESIGN)));
    }

    /** After a template was brought up to date or deleted: its photos may be others now. */
    public void forget(final String key) {
        this.sizes.keySet().removeIf(file -> file.startsWith(key + "/"));
    }

    /** A photo of the template by its key in the template ({@code hero}), with its file name. */
    public Optional<Photo> photo(final String key, final String mediaKey) {
        return this.siteTemplates.find(key).flatMap(template -> {
            for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
                if (photo.path(TemplateJson.KEY).asString().equals(mediaKey)) {
                    final String file = photo.path(TemplateJson.FILE).asString();
                    return Optional.of(new Photo(this.siteTemplates.bytes(key, file), TemplatePhotos.typeOf(file)));
                }
            }
            return Optional.empty();
        });
    }

    public record Photo(byte[] bytes, String mimeType) {
    }

    /** The website the template would make, in the template's language. */
    private Uni<SiteModel> model(final String key) {
        final JsonNode found = this.siteTemplates.find(key).orElseThrow(NotFoundException::new);
        final Map<String, String> example = this.templateContent.example(found);
        final JsonNode template = this.templateContent.filledIn(found, example);
        final String language = this.templateContent.language(template);
        final SitePaths paths = SitePaths.of(language);
        // photos and forms keep their key in the template as their id
        final Map<String, String> ids = new HashMap<>();
        template.path(TemplateJson.MEDIA).forEach(photo -> ids.put(TemplateJson.MEDIA_REF + photo.path(TemplateJson.KEY).asString(), photo.path(TemplateJson.KEY).asString()));
        template.path(TemplateJson.FORMS).forEach(form -> ids.put(TemplateJson.FORM_REF + form.path(TemplateJson.KEY).asString(), form.path(TemplateJson.KEY).asString()));
        this.templateCalendar.previewIds(template, ids);
        // addresses too: numbered in the order they come, the main one (from the example) first
        final AtomicInteger number = new AtomicInteger();
        final ArrayNode addresses = this.templateContent.addresses(template, example, () -> "address-" + number.incrementAndGet(), ids);
        final String home = template.path(TemplateJson.HOME).asString();
        final List<JsonNode> pageList = new ArrayList<>();
        template.path(TemplateJson.PAGES).forEach(pageList::add);
        final Uni<List<PageView>> views = Multi.createFrom().iterable(pageList)
                .onItem().transformToUniAndConcatenate(page -> this.blocks(page, ids, language, example)
                        .map(blocks -> this.view(page, blocks, page.path(TemplateJson.KEY).asString().equals(home), language, paths)))
                .collect().asList();
        return views.map(pages -> this.siteOf(key, template, example, paths, pages, addresses, ids));
    }

    /** The website of the template around its pages: name, design, menus, photos, forms and posts as the template brings them. */
    private SiteModel siteOf(final String key, final JsonNode template, final Map<String, String> example, final SitePaths paths,
                             final List<PageView> pages, final ArrayNode addresses, final Map<String, String> ids) {
        final String language = this.templateContent.language(template);
        final Map<String, String> pagePaths = new LinkedHashMap<>();
        pages.forEach(page -> pagePaths.put(page.pageId(), page.path()));
        final DesignDto design = this.templateContent.design(template.path(TemplateJson.DESIGN));
        final String templateName = template.path(TemplateJson.NAME).asString(key);
        final String name = example.getOrDefault(ContactField.NAME.placeholder(), templateName);
        final Map<String, String> home = Map.of(language, paths.home(language));
        final List<MenuLink> mainMenu = this.menu(template, Menu.MAIN, pagePaths, language);
        final List<MenuLink> footerMenu = this.menu(template, Menu.FOOTER, pagePaths, language);
        final Map<String, MediaFile> media = this.media(key, template, language);
        final Map<String, SiteModel.FormData> forms = this.forms(template, language);
        final Map<String, List<PostLink>> posts = this.posts(pages, language);
        // the preview shows the template as it comes, with the country it is made for
        final SiteModel.SiteCountry country = SiteModel.SiteCountry.of(this.countrySuggestions.fallback());
        final List<CalendarEvents.CalendarEvent> events = this.templateCalendar.preview(template, language);
        final AddressBook book = new AddressBook(addresses, () -> {
            throw new IllegalStateException("the preview adds no address");
        });
        // what is not set stays as for a new website: no frame for other programs, no social media links, no own CSS
        return new SiteModel()
                .setTheme(design.theme())
                .setSiteName(name)
                .setSearchEngines(true)
                .setDefaultLanguage(language)
                .setPages(pages)
                .setHomeHrefs(home)
                .setMainMenus(Map.of(language, mainMenu))
                .setFooterMenus(Map.of(language, footerMenu))
                .setMedia(media)
                .setDesign(design)
                .setForms(forms)
                .setPosts(posts)
                .setFooterTexts(Map.of())
                .setCountry(country)
                .setAddresses(book)
                .setEvents(events)
                .setPinboard(this.templatePinboard.preview(template, language, ids))
                .setRegistration(RegistrationSettings.DEFAULTS)
                .setFooter(this.footer(template, design, footerMenu, pages, ids))
                .setFooterColumns(this.footerColumns(template))
                .setFooterTone(this.footerTone(template));
    }

    /** The footer the template brings (ticket #45) — one without gets the footer made from its footer menu, as the website would. */
    private List<FooterPart> footer(final JsonNode template, final DesignDto design, final List<MenuLink> footerMenu, final List<PageView> pages,
                                    final Map<String, String> ids) {
        final String language = this.templateContent.language(template);
        if (!template.hasNonNull(TemplateJson.FOOTER)) {
            return FooterParts.before(design.footer(), Map.of(language, footerMenu), Map.of(), List.of());
        }
        final Map<String, String> paths = new LinkedHashMap<>();
        final Map<String, String> titles = new LinkedHashMap<>();
        pages.forEach(page -> {
            paths.put(page.pageId(), page.path());
            titles.put(page.pageId(), page.title());
        });
        final JsonNode footer = this.templateContent.resolved(template.get(TemplateJson.FOOTER).deepCopy(), ids);
        return TemplateFooter.preview(footer, language, paths, titles);
    }

    /** The colour of the footer the template brings — light without one. */
    private FooterTone footerTone(final JsonNode template) {
        if (!template.hasNonNull(TemplateJson.FOOTER)) {
            return FooterTone.LIGHT;
        }
        return FooterTone.of(template.get(TemplateJson.FOOTER));
    }

    private int footerColumns(final JsonNode template) {
        if (!template.hasNonNull(TemplateJson.FOOTER)) {
            return FooterColumns.NONE;
        }
        return FooterColumns.of(template.get(TemplateJson.FOOTER));
    }

    /** The page's own blocks, or those of the page template it names (legal notice, privacy …) with the example basics. */
    private Uni<JsonNode> blocks(final JsonNode page, final Map<String, String> ids, final String language,
                                 final Map<String, String> example) {
        final Uni<JsonNode> blocks = page.hasNonNull(TemplateJson.TEMPLATE)
                ? this.pageTemplateService.contentFor(page.path(TemplateJson.TEMPLATE).asString(), List.of(language))
                        .map(content -> this.templateContent.filledIn(content, example).path(BlockJson.BLOCKS))
                : Uni.createFrom().item(page.path(BlockJson.BLOCKS));
        return blocks.map(found -> {
            // shown in the template's own language: its texts need no moving
            final JsonNode resolved = this.templateContent.resolved(found.deepCopy(), ids);
            resolved.forEach(this.templateContent::withoutTypedPlaceholders);
            return resolved;
        });
    }

    private PageView view(final JsonNode page, final JsonNode blocks, final boolean isHome, final String language,
                          final SitePaths paths) {
        final PageType type = TemplateContent.pageType(page);
        final String path = isHome ? paths.home(language) : paths.of(type, page.path(TemplateJson.SLUG).asString(), language);
        // only a post has a lead (its teaser in the list of posts)
        final String lead = switch (type) {
            case POST -> page.path(TemplateJson.DESCRIPTION).asString(null);
            case PAGE -> null;
        };
        final String description = lead != null ? lead : TextSummary.of(blocks, language);
        return new PageView(page.path(TemplateJson.KEY).asString(), type, language, language, path, page.path(TemplateJson.TITLE).asString(), lead,
                description, blocks, null, null, List.of(), List.of(), null, null);
    }

    /** Entries of a menu; an entry of level n goes under the entry of level n − 1 before it, as on the website. */
    private List<MenuLink> menu(final JsonNode template, final Menu menu, final Map<String, String> pagePaths, final String language) {
        final List<MenuLink> links = new ArrayList<>();
        final MenuLevels<MenuLink> levels = new MenuLevels<>();
        // place in the template's menu (the preview is not edited — kept like on the website)
        int position = -1;
        for (final JsonNode entry : template.path(TemplateJson.MENUS).path(menu.name())) {
            position++;
            final String pageKey = entry.path(TemplateJson.PAGE).asString(null);
            final String href = pageKey != null ? pagePaths.get(pageKey) : entry.path(TemplateJson.URL).asString(null);
            // never a javascript: or data: address, as on the website
            if (href == null || pageKey == null && !Urls.isSafe(href)) {
                continue;
            }
            final String svg = SiteIcons.svg(entry.path(TemplateJson.ICON).asString(null));
            final MenuLink link = new MenuLink(TemplateContent.text(entry.path(TemplateJson.LABEL), language), href, pageKey, svg.isEmpty() ? null : svg, new ArrayList<>(),
                    entry.path(TemplateJson.BUTTON).asBoolean(false), position);
            final int level = Math.clamp(entry.path(TemplateJson.LEVEL).asInt(0), 0, MenuItemDto.DEEPEST);
            final MenuLink parent = levels.add(link, level);
            if (parent != null) {
                parent.children().add(link);
            } else {
                links.add(link);
            }
        }
        return links;
    }

    private Map<String, MediaFile> media(final String key, final JsonNode template, final String language) {
        final Map<String, MediaFile> media = new LinkedHashMap<>();
        for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
            final String mediaKey = photo.path(TemplateJson.KEY).asString();
            final String file = photo.path(TemplateJson.FILE).asString();
            // a video or subtitles has no picture size
            final int[] size = TemplatePhotos.isVideoOrCaptions(file) ? new int[2] : this.sizes.computeIfAbsent(key + "/" + file, ignored -> this.size(key, file));
            final ObjectNode alt = JsonNodeFactory.instance.objectNode().put(language, TemplateContent.text(photo.path(TemplateJson.ALT), language));
            media.put(mediaKey, new MediaFile(mediaKey, file, TemplatePhotos.typeOf(file), size[0] > 0 ? size[0] : null,
                    size[1] > 0 ? size[1] : null, List.of(), false, alt));
        }
        return media;
    }

    private Map<String, FormData> forms(final JsonNode template, final String language) {
        final Map<String, FormData> forms = new LinkedHashMap<>();
        for (final JsonNode form : template.path(TemplateJson.FORMS)) {
            final ObjectNode definition = (ObjectNode) this.templateContent.inLanguage(form.path(TemplateJson.DEFINITION).deepCopy(),
                    this.templateContent.language(template), language);
            if (form.hasNonNull(TemplateJson.CONSENT_PAGE)) {
                definition.put(FormJson.CONSENT_PAGE_ID, form.path(TemplateJson.CONSENT_PAGE).asString());
            }
            // in the preview the pages go by their keys
            for (final JsonNode link : form.path(TemplateJson.LINKS)) {
                final ObjectNode field = FormDefinition.field(definition, link.path(TemplateJson.FIELD).asString());
                if (field != null) {
                    field.put(FormJson.LINK_PAGE_ID, link.path(TemplateJson.PAGE).asString());
                    field.putObject(FormJson.LINK_LABEL).put(language, link.path(TemplateJson.LABEL).asString(""));
                }
            }
            forms.put(form.path(TemplateJson.KEY).asString(), new FormData(form.path(TemplateJson.KEY).asString(), definition));
        }
        return forms;
    }

    /** The posts in the order of the template (they have no date yet). */
    private Map<String, List<PostLink>> posts(final List<PageView> pages, final String language) {
        final List<PostLink> posts = pages.stream()
                .filter(page -> page.type() == PageType.POST)
                .map(page -> new PostLink(page.pageId(), page.title(), page.description(), page.path(), null))
                .toList();
        return Map.of(language, posts);
    }

    /** Width and height from the file's header, without decoding the picture; 0 if unknown. */
    private int[] size(final String key, final String file) {
        final byte[] bytes = this.siteTemplates.bytes(key, file);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return new int[]{0, 0};
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (final IOException exception) {
            Log.warnf("size of %s in site template %s unknown: %s", file, key, exception.getMessage());
            return new int[]{0, 0};
        }
    }
}
