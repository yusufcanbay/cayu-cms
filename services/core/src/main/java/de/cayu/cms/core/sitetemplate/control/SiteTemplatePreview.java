package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteModel;
import de.cayu.cms.core.publish.control.SiteModel.FormData;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import de.cayu.cms.core.publish.control.SiteModel.PostLink;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteRenderer;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.publish.control.TextSummary;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.template.control.PageTemplateService;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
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

/**
 * A website template shown before it is applied — the way the website would look, built in memory from the template
 * (nothing is saved): its pages with the example basics in their {@code [[…]]}, its menus, photos and design.
 */
@ApplicationScoped
public class SiteTemplatePreview {

    @Inject
    SiteTemplates siteTemplates;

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
        return this.siteTemplates.find(key).map(template -> this.templateContent.design(template.path("design")));
    }

    /** After a template was brought up to date or deleted: its photos may be others now. */
    public void forget(final String key) {
        this.sizes.keySet().removeIf(file -> file.startsWith(key + "/"));
    }

    /** A photo of the template by its key in the template ({@code hero}), with its file name. */
    public Optional<Photo> photo(final String key, final String mediaKey) {
        return this.siteTemplates.find(key).flatMap(template -> {
            for (final JsonNode photo : template.path("media")) {
                if (photo.path("key").asText().equals(mediaKey)) {
                    final String file = photo.path("file").asText();
                    return Optional.of(new Photo(this.siteTemplates.bytes(key, file), this.mimeType(file)));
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
        final SitePaths paths = new SitePaths(language, view -> SiteTexts.messages(view).easyLanguagePath());
        // photos and forms keep their key in the template as their id
        final Map<String, String> ids = new HashMap<>();
        template.path("media").forEach(photo -> ids.put("$media:" + photo.path("key").asText(), photo.path("key").asText()));
        template.path("forms").forEach(form -> ids.put("$form:" + form.path("key").asText(), form.path("key").asText()));
        final String home = template.path("home").asText();
        final List<JsonNode> pageList = new ArrayList<>();
        template.path("pages").forEach(pageList::add);
        final Uni<List<PageView>> views = Multi.createFrom().iterable(pageList)
                .onItem().transformToUniAndConcatenate(page -> this.blocks(page, ids, language, example)
                        .map(blocks -> this.view(page, blocks, page.path("key").asText().equals(home), language, paths)))
                .collect().asList();
        return views.map(pages -> {
            final Map<String, String> pagePaths = new LinkedHashMap<>();
            pages.forEach(page -> pagePaths.put(page.pageId(), page.path()));
            final DesignDto design = this.templateContent.design(template.path("design"));
            final String name = example.getOrDefault(TemplateContent.BASICS.getFirst(), template.path("name").asText(key));
            return new SiteModel(0, design.theme(), name, language, pages, Map.of(language, paths.home(language)),
                    Map.of(language, this.menu(template, Menu.MAIN, pagePaths)), Map.of(language, this.menu(template, Menu.FOOTER, pagePaths)),
                    this.media(key, template, language), design, this.forms(template, language), this.posts(pages, language), Map.of(), null);
        });
    }

    /** The page's own blocks, or those of the page template it names (legal notice, privacy …) with the example basics. */
    private Uni<JsonNode> blocks(final JsonNode page, final Map<String, String> ids, final String language,
                                 final Map<String, String> example) {
        final Uni<JsonNode> blocks = page.hasNonNull("template")
                ? this.pageTemplateService.contentFor(page.path("template").asText(), List.of(language))
                        .map(content -> this.templateContent.filledIn(content, example).path("blocks"))
                : Uni.createFrom().item(page.path("blocks"));
        return blocks.map(found -> {
            // shown in the template's own language: its texts need no moving
            final JsonNode resolved = this.templateContent.resolved(found.deepCopy(), ids);
            resolved.forEach(this.templateContent::withoutTypedPlaceholders);
            return resolved;
        });
    }

    private PageView view(final JsonNode page, final JsonNode blocks, final boolean isHome, final String language,
                          final SitePaths paths) {
        final PageType type = PageType.valueOf(page.path("type").asText("PAGE"));
        final String path = isHome ? paths.home(language) : paths.of(type, page.path("slug").asText(), language);
        final String lead = type == PageType.POST ? page.path("description").asText(null) : null;
        final String description = lead != null ? lead : TextSummary.of(blocks, language);
        return new PageView(page.path("key").asText(), type, language, language, path, page.path("title").asText(), lead,
                description, blocks, null, null, List.of(), List.of(), null, null);
    }

    /** Entries of a menu; sub entries go under the main entry before them. */
    private List<MenuLink> menu(final JsonNode template, final Menu menu, final Map<String, String> pagePaths) {
        final List<MenuLink> links = new ArrayList<>();
        // place in the template's menu (the preview is not edited — kept like on the website)
        int position = -1;
        for (final JsonNode entry : template.path("menus").path(menu.name())) {
            position++;
            final String pageKey = entry.path("page").asText(null);
            final String href = pageKey != null ? pagePaths.get(pageKey) : entry.path("url").asText(null);
            // never a javascript: or data: address, as on the website
            if (href == null || pageKey == null && !Urls.isSafe(href)) {
                continue;
            }
            final String svg = SiteIcons.svg(entry.path("icon").asText(null));
            final MenuLink link = new MenuLink(entry.path("label").asText(), href, pageKey, svg.isEmpty() ? null : svg, new ArrayList<>(),
                    entry.path("button").asBoolean(false), position);
            if (entry.path("sub").asBoolean(false) && !links.isEmpty()) {
                links.getLast().children().add(link);
            } else {
                links.add(link);
            }
        }
        return links;
    }

    private Map<String, MediaFile> media(final String key, final JsonNode template, final String language) {
        final Map<String, MediaFile> media = new LinkedHashMap<>();
        for (final JsonNode photo : template.path("media")) {
            final String mediaKey = photo.path("key").asText();
            final String file = photo.path("file").asText();
            final int[] size = this.sizes.computeIfAbsent(key + "/" + file, ignored -> this.size(key, file));
            final ObjectNode alt = JsonNodeFactory.instance.objectNode().put(language, photo.path("alt").asText(""));
            media.put(mediaKey, new MediaFile(mediaKey, file, this.mimeType(file), size[0] > 0 ? size[0] : null,
                    size[1] > 0 ? size[1] : null, List.of(), false, alt));
        }
        return media;
    }

    private Map<String, FormData> forms(final JsonNode template, final String language) {
        final Map<String, FormData> forms = new LinkedHashMap<>();
        for (final JsonNode form : template.path("forms")) {
            final ObjectNode definition = (ObjectNode) this.templateContent.inLanguage(form.path("definition").deepCopy(),
                    this.templateContent.language(template), language);
            if (form.hasNonNull("consentPage")) {
                definition.put("consentPageId", form.path("consentPage").asText());
            }
            // in the preview the pages go by their keys
            for (final JsonNode link : form.path("links")) {
                final ObjectNode field = TemplateContent.formField(definition, link.path("field").asText());
                if (field != null) {
                    field.put("linkPageId", link.path("page").asText());
                    field.putObject("linkLabel").put(language, link.path("label").asText(""));
                }
            }
            forms.put(form.path("key").asText(), new FormData(form.path("key").asText(), definition));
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

    private String mimeType(final String file) {
        if (file.endsWith(".png")) {
            return "image/png";
        }
        if (file.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }
}
