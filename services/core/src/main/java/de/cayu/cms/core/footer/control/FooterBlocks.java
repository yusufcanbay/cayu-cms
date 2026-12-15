package de.cayu.cms.core.footer.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.setting.boundary.Footer;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/**
 * The footer as blocks (ticket #45) made from what a website had before: the form chosen in the design, the entries of the footer menu,
 * the short text and the social media links. Made so the website looks exactly as before: the columns form gets the name with its text,
 * contact and opening hours (they show nothing where there is nothing, as before), both forms the links and the social media links.
 */
public final class FooterBlocks {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private FooterBlocks() {
    }

    /**
     * {@code menu}: the entries of the footer menu in their order; {@code footerText}: the short text per language (null: none);
     * {@code slugs}: the addresses of each page in any language — a menu entry to one of {@link LegalSlugs} becomes the legal notice or privacy policy.
     */
    public static ObjectNode fromBefore(final Footer form, final List<MenuItem> menu, final JsonNode footerText, final List<SocialLinkDto> social,
                                        final Map<UUID, Collection<String>> slugs) {
        final ArrayNode blocks = JSON.arrayNode();
        switch (form) {
            case COLUMNS -> {
                final ObjectNode text = block(FooterJson.TYPE_TEXT);
                final ObjectNode texts = JSON.objectNode();
                if (footerText != null && footerText.isObject()) {
                    texts.setAll((ObjectNode) footerText.deepCopy());
                }
                text.withObject(BlockJson.DATA).set(FooterJson.TEXT, texts);
                text.withObject(BlockJson.OPTIONS).put(FooterJson.SHOW_NAME, true);
                blocks.add(text);
                blocks.add(block(FooterJson.TYPE_CONTACT));
                blocks.add(block(FooterJson.TYPE_HOURS));
            }
            case SIMPLE -> {
                // only the links, as before
            }
        }
        final ObjectNode links = block(FooterJson.TYPE_LINKS);
        final ArrayNode entries = links.withObject(BlockJson.DATA).putArray(FooterJson.LINKS);
        final ObjectNode legal = JSON.objectNode();
        for (final MenuItem item : menu) {
            // the footer only ever showed the top level
            if (item.getParentId() != null) {
                continue;
            }
            entries.add(entry(item));
            if (item.getPage() != null) {
                legalPage(legal, item.getPage().getId(), slugs.getOrDefault(item.getPage().getId(), List.of()));
            }
        }
        blocks.add(links);
        if (!social.isEmpty()) {
            // a full-width row below the columns, as before
            final ObjectNode profiles = block(FooterJson.TYPE_SOCIAL);
            profiles.withObject(BlockJson.OPTIONS).put(FooterJson.SPAN, FooterJson.SPAN_ROW);
            blocks.add(profiles);
        }
        final ObjectNode footer = JSON.objectNode();
        footer.set(BlockJson.BLOCKS, blocks);
        footer.set(FooterJson.LEGAL, legal);
        return footer;
    }

    /** The first entry to a legal notice and to a privacy policy is taken. */
    private static void legalPage(final ObjectNode legal, final UUID pageId, final Collection<String> slugs) {
        if (!legal.has(FooterJson.IMPRINT) && slugs.stream().anyMatch(LegalSlugs.IMPRINT::contains)) {
            legal.put(FooterJson.IMPRINT, pageId.toString());
        } else if (!legal.has(FooterJson.PRIVACY) && slugs.stream().anyMatch(LegalSlugs.PRIVACY::contains)) {
            legal.put(FooterJson.PRIVACY, pageId.toString());
        }
    }

    private static ObjectNode entry(final MenuItem item) {
        final ObjectNode entry = JSON.objectNode();
        entry.set(FooterJson.LABEL, item.getLabels() != null ? item.getLabels().deepCopy() : JSON.objectNode());
        if (item.getPage() != null) {
            entry.put(FooterJson.LINK, Urls.PAGE_PREFIX + item.getPage().getId());
        } else if (item.getUrl() != null) {
            entry.put(FooterJson.LINK, item.getUrl());
        }
        if (item.getIcon() != null) {
            entry.put(FooterJson.ICON, item.getIcon());
        }
        return entry;
    }

    /** One block per type, so its type is its id. */
    private static ObjectNode block(final String type) {
        final ObjectNode block = JSON.objectNode();
        block.put(BlockJson.ID, type);
        block.put(BlockJson.TYPE, type);
        block.putObject(BlockJson.DATA);
        block.putObject(BlockJson.OPTIONS);
        return block;
    }
}
