package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.publish.control.SiteModel.PageView;
import io.quarkus.logging.Log;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Location;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Renders a {@link SiteModel} into the files of the public website (relative path → bytes). Pure function of
 * the model; all output is escaped by Qute, only rendered blocks are inserted raw.
 */
@ApplicationScoped
public class SiteRenderer {

    private static final Pattern BLOCK_TYPE = Pattern.compile("^[a-z0-9-]{1,50}$");
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };
    private static final List<String> ASSETS = List.of(
            "site.css",
            "design-system/css/tokens.css",
            "design-system/fonts/roboto-latin-wght-normal.woff2",
            "design-system/fonts/roboto-latin-ext-wght-normal.woff2",
            "design-system/fonts/roboto-cyrillic-wght-normal.woff2",
            "design-system/fonts/OFL.txt");

    @Inject
    Engine engine;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteConfig siteConfig;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    @Location("site/layout.html")
    Template layout;

    @Location("site/sitemap.xml")
    Template sitemap;

    public Map<String, byte[]> render(final SiteModel model) {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        for (final PageView page : model.pages()) {
            final String file = page.path().substring(1) + "index.html";
            if (files.containsKey(file)) {
                Log.warnf("page path %s used twice, second page skipped", page.path());
                continue;
            }
            files.put(file, this.utf8(this.renderPage(model, page)));
        }
        files.put("404.html", this.utf8(this.renderNotFound(model)));
        files.put("sitemap.xml", this.utf8(this.renderSitemap(model)));
        files.put("robots.txt", this.utf8("User-agent: *\nAllow: /\nSitemap: " + this.baseUrl() + "/sitemap.xml\n"));
        for (final String asset : ASSETS) {
            files.put("assets/" + asset, this.readAsset(asset));
        }
        return files;
    }

    private String renderPage(final SiteModel model, final PageView page) {
        final List<Map<String, String>> alternates = page.alternates().stream()
                .map(alternate -> Map.of("hreflang", alternate.hreflang(), "href", this.baseUrl() + alternate.path()))
                .toList();
        return this.layoutInstance(model, page.view(), page.path())
                .data("notFound", false)
                .data("title", page.title())
                .data("description", page.description())
                .data("canonical", this.baseUrl() + page.path())
                .data("alternates", alternates)
                .data("languageLinks", page.languageLinks())
                .data("easyHref", page.easyHref())
                .data("normalHref", page.normalHref())
                .data("blocks", this.renderBlocks(page))
                .render();
    }

    private String renderNotFound(final SiteModel model) {
        return this.layoutInstance(model, model.defaultLanguage(), null)
                .data("notFound", true)
                .data("title", null)
                .data("description", null)
                .data("canonical", null)
                .data("alternates", List.of())
                .data("languageLinks", List.of())
                .data("easyHref", null)
                .data("normalHref", null)
                .data("blocks", List.of())
                .render();
    }

    private TemplateInstance layoutInstance(final SiteModel model, final String view, final String currentPath) {
        final String language = Languages.base(view);
        final TemplateInstance instance = this.layout.instance()
                .data("lang", language)
                .data("siteName", model.siteName())
                .data("homeHref", model.homeHrefs().getOrDefault(view, "/"))
                .data("currentPath", currentPath)
                .data("mainMenu", model.mainMenus().getOrDefault(view, List.of()))
                .data("footerMenu", model.footerMenus().getOrDefault(view, List.of()));
        instance.setLocale(Locale.forLanguageTag(language));
        return instance;
    }

    /**
     * Each block type needs a component schema and a template {@code site/blocks/<type>.html}. Unknown types and
     * blocks that fail to render are skipped — one broken block must never take the whole website down.
     * Data gets field defaults and is sanitized again; options get their defaults.
     */
    private List<RawString> renderBlocks(final PageView page) {
        final List<RawString> rendered = new ArrayList<>();
        for (final JsonNode block : page.blocks()) {
            final String type = block.path("type").asText();
            final Optional<ComponentSchema> schema = this.componentRegistry.find(type);
            final Template template = schema.isPresent() && BLOCK_TYPE.matcher(type).matches()
                    ? this.engine.getTemplate("site/blocks/" + type) : null;
            if (template == null) {
                Log.warnf("block type '%s' unknown or without template, skipped (page %s)", type, page.path());
                continue;
            }
            try {
                final Map<String, Object> data = this.objectMapper.convertValue(
                        this.componentValidator.prepareData(schema.get(), block.get("data")), MAP);
                final Map<String, Object> options = this.objectMapper.convertValue(
                        this.componentValidator.prepareOptions(schema.get(), block.get("options")), MAP);
                final TemplateInstance instance = template.data("data", data)
                        .data("options", options)
                        .data("view", page.view());
                instance.setLocale(Locale.forLanguageTag(page.htmlLang()));
                rendered.add(new RawString(instance.render()));
            } catch (final RuntimeException e) {
                Log.warnf("block '%s' of type '%s' could not be rendered, skipped (page %s): %s",
                        block.path("id").asText(), type, page.path(), e.getMessage());
            }
        }
        return rendered;
    }

    private String renderSitemap(final SiteModel model) {
        final List<Map<String, String>> entries = model.pages().stream()
                .map(page -> {
                    final Map<String, String> entry = new LinkedHashMap<>();
                    entry.put("loc", this.baseUrl() + page.path());
                    entry.put("lastModified", page.publishedAt() == null ? null
                            : DateTimeFormatter.ISO_LOCAL_DATE.format(page.publishedAt().atZone(ZoneOffset.UTC)));
                    return entry;
                })
                .toList();
        return this.sitemap.data("entries", entries).render();
    }

    private String baseUrl() {
        final String url = this.siteConfig.baseUrl().strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private byte[] readAsset(final String asset) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("site-assets/" + asset)) {
            if (in == null) {
                throw new IllegalStateException("site asset missing: " + asset);
            }
            return in.readAllBytes();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
