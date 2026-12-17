package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;

/**
 * The footer of an own website template (ticket #45, {@link TemplateJson#FOOTER}): written from the footer online with its pages as
 * {@code $page:<key>} and its photos as {@code $media:m1}, made into the footer of the new website when the template is applied, and shown in the
 * preview. The social media links travel on their own ({@link TemplateJson#SOCIAL}), as before.
 */
@ApplicationScoped
public class TemplateFooter {

    /** Where a link of the preview stands that is no entry of the footer (a legal page added) — as on the website. */
    private static final int NO_ENTRY = -1;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    TemplateFields templateFields;

    /**
     * The footer as the template writes it: a link to a page that does not come along is left out (a button with it as a whole), texts in the main
     * language only, photos collected in {@code refs} like those of the pages.
     */
    ObjectNode written(final JsonNode online, final Map<UUID, String> pageKeys, final TemplateFields.Refs refs) {
        final ObjectNode footer = JsonNodeFactory.instance.objectNode();
        final ArrayNode blocks = footer.putArray(BlockJson.BLOCKS);
        for (final JsonNode block : online.path(BlockJson.BLOCKS)) {
            final ObjectNode copy = (ObjectNode) block.deepCopy();
            final Optional<ComponentSchema> schema = this.componentRegistry.findInFooter(copy.path(BlockJson.TYPE).asString());
            if (schema.isEmpty()) {
                continue;
            }
            if (copy.get(BlockJson.DATA) instanceof final ObjectNode data) {
                withPageRefs(data, pageKeys);
                this.templateFields.fields(schema.get().fields(), data, refs);
                if (!withoutDeadLinks(copy.path(BlockJson.TYPE).asString(), data)) {
                    continue;
                }
            }
            blocks.add(copy);
        }
        final ObjectNode legal = footer.putObject(FooterJson.LEGAL);
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final UUID page = TextRules.uuidOrNull(online.path(FooterJson.LEGAL).path(kind).asString(""));
            if (page != null && pageKeys.containsKey(page)) {
                legal.put(kind, TemplateJson.PAGE_REF + pageKeys.get(page));
            }
        }
        if (online.has(FooterJson.COLUMNS)) {
            footer.set(FooterJson.COLUMNS, online.get(FooterJson.COLUMNS));
        }
        if (online.has(FooterJson.TONE)) {
            footer.set(FooterJson.TONE, online.get(FooterJson.TONE));
        }
        return footer;
    }

    /** Every value that is a link to a page coming along ({@code page:<id>}) as its key in the template ({@code $page:team}). */
    private static void withPageRefs(final JsonNode node, final Map<UUID, String> pageKeys) {
        if (node instanceof final ObjectNode object) {
            for (final String name : List.copyOf(object.propertyNames())) {
                final String key = pageKey(object.get(name), pageKeys);
                if (key != null) {
                    object.put(name, TemplateJson.PAGE_REF + key);
                } else {
                    withPageRefs(object.get(name), pageKeys);
                }
            }
        } else if (node instanceof final ArrayNode array) {
            array.forEach(item -> withPageRefs(item, pageKeys));
        }
    }

    private static String pageKey(final JsonNode value, final Map<UUID, String> pageKeys) {
        if (!value.isString() || !Urls.isPageLink(value.asString())) {
            return null;
        }
        return pageKeys.get(UUID.fromString(Urls.pageIdOf(value.asString())));
    }

    /** Links whose page did not come along lost their address: such entries go; false if the block itself goes (a button without its link). */
    private static boolean withoutDeadLinks(final String type, final ObjectNode data) {
        if (FooterJson.TYPE_BUTTON.equals(type)) {
            return data.hasNonNull(FooterJson.LINK);
        }
        if (FooterJson.TYPE_LINKS.equals(type) && data.get(FooterJson.LINKS) instanceof final ArrayNode links) {
            for (int index = links.size() - 1; index >= 0; index--) {
                if (!links.get(index).hasNonNull(FooterJson.LINK)) {
                    links.remove(index);
                }
            }
        }
        return true;
    }

    /**
     * The footer of the template for the new website, its {@code $page:…} and {@code $media:…} already resolved to {@code page:<id>} and ids
     * ({@code resolved}): the legal pages as the ids the footer keeps — one that names no page made is left out.
     */
    static ObjectNode applied(final JsonNode resolved, final Set<UUID> pages) {
        final ObjectNode footer = (ObjectNode) resolved.deepCopy();
        final ObjectNode legal = JsonNodeFactory.instance.objectNode();
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final String link = resolved.path(FooterJson.LEGAL).path(kind).asString("");
            final UUID page = Urls.isPageLink(link) ? UUID.fromString(Urls.pageIdOf(link)) : null;
            if (page != null && pages.contains(page)) {
                legal.put(kind, page.toString());
            }
        }
        footer.set(FooterJson.LEGAL, legal);
        return footer;
    }

    /**
     * The footer of the template in its preview, where pages go by their key: links to them lead to their address there ({@code paths}), the legal
     * pages not linked are added to the last links, titled as the pages ({@code titles}).
     */
    static List<FooterPart> preview(final JsonNode footer, final String language, final Map<String, String> paths, final Map<String, String> titles) {
        final List<FooterPart> parts = new ArrayList<>();
        final List<String> linked = new ArrayList<>();
        for (final JsonNode block : footer.path(BlockJson.BLOCKS)) {
            final String type = block.path(BlockJson.TYPE).asString();
            final JsonNode data = block.path(BlockJson.DATA);
            final List<MenuLink> links = new ArrayList<>();
            if (FooterJson.TYPE_LINKS.equals(type)) {
                data.path(FooterJson.LINKS).forEach(entry -> addLink(links, entry, language, paths, linked));
            } else if (FooterJson.TYPE_BUTTON.equals(type)) {
                addLink(links, data, language, paths, linked);
            }
            final Map<String, String> texts = new LinkedHashMap<>();
            final String text = TemplateContent.text(data.path(FooterJson.TEXT), language);
            if (!text.isEmpty()) {
                texts.put(language, text);
            }
            parts.add(new FooterPart(block.path(BlockJson.ID).asString(), type, data, block.path(BlockJson.OPTIONS), texts, Map.of(language, links)));
        }
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final String key = pageKeyOf(footer.path(FooterJson.LEGAL).path(kind).asString(""));
            if (key == null || !paths.containsKey(key) || linked.contains(key)) {
                continue;
            }
            lastLinks(parts, language).add(new MenuLink(titles.get(key), paths.get(key), key, null, new ArrayList<>(), false, NO_ENTRY));
        }
        return parts;
    }

    /** A link of the preview: to a page of the template by its address there, else the address as written — never a javascript: one. */
    private static void addLink(final List<MenuLink> links, final JsonNode entry, final String language, final Map<String, String> paths,
                                final List<String> linked) {
        final String link = entry.path(FooterJson.LINK).asString("");
        final String key = pageKeyOf(link);
        final String href;
        if (key != null) {
            href = paths.get(key);
            linked.add(key);
        } else if (Urls.isSafe(link)) {
            href = link;
        } else {
            href = null;
        }
        final String label = TemplateContent.text(entry.path(FooterJson.LABEL), language);
        if (href == null || label.isEmpty()) {
            return;
        }
        final String svg = SiteIcons.svg(entry.path(FooterJson.ICON).asString(null));
        links.add(new MenuLink(label, href, key, svg.isEmpty() ? null : svg, new ArrayList<>(), false, links.size()));
    }

    /** The key of the page in {@code $page:team}; null for anything else. */
    private static String pageKeyOf(final String value) {
        if (!value.startsWith(TemplateJson.PAGE_REF)) {
            return null;
        }
        return value.substring(TemplateJson.PAGE_REF.length());
    }

    /** The links of the last column of links — a new one at the end without any. */
    private static List<MenuLink> lastLinks(final List<FooterPart> parts, final String language) {
        for (int index = parts.size() - 1; index >= 0; index--) {
            if (FooterJson.TYPE_LINKS.equals(parts.get(index).type())) {
                return parts.get(index).links().get(language);
            }
        }
        final List<MenuLink> links = new ArrayList<>();
        parts.add(new FooterPart("", FooterJson.TYPE_LINKS, JsonNodeFactory.instance.objectNode(), JsonNodeFactory.instance.objectNode(), Map.of(),
                Map.of(language, links)));
        return links;
    }
}
