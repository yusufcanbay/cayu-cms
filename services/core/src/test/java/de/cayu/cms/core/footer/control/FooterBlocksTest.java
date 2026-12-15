package de.cayu.cms.core.footer.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.setting.boundary.Footer;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

import static org.assertj.core.api.Assertions.assertThat;

/** The footer made from what a website had before the footer became blocks (ticket #45). */
class FooterBlocksTest {

    private static final UUID IMPRINT = UUID.randomUUID();
    private static final UUID PRIVACY = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final Map<UUID, Collection<String>> SLUGS = Map.of(IMPRINT, List.of("impressum", "imprint"), PRIVACY, List.of("datenschutz"),
            TEAM, List.of("team"));

    @Test
    void theSimpleFormIsOnlyItsLinksAndTheSocialMediaLinksWhereThereAreAny() {
        assertThat(types(FooterBlocks.fromBefore(Footer.SIMPLE, List.of(), null, List.of(), SLUGS))).containsExactly(FooterJson.TYPE_LINKS);
        assertThat(types(FooterBlocks.fromBefore(Footer.SIMPLE, List.of(), null, List.of(new SocialLinkDto("instagram", "https://instagram.com/x")), SLUGS)))
                .containsExactly(FooterJson.TYPE_LINKS, FooterJson.TYPE_SOCIAL);
    }

    @Test
    void theColumnsFormHasNameWithTextContactAndHoursBeforeTheLinks() {
        final JsonNode text = JsonNodeFactory.instance.objectNode().put("de", "Für alle da");
        final JsonNode footer = FooterBlocks.fromBefore(Footer.COLUMNS, List.of(), text, List.of(), SLUGS);

        assertThat(types(footer)).containsExactly(FooterJson.TYPE_TEXT, FooterJson.TYPE_CONTACT, FooterJson.TYPE_HOURS, FooterJson.TYPE_LINKS);
        assertThat(footer.path("blocks").get(0).path("data").path("text").path("de").asString()).isEqualTo("Für alle da");
        assertThat(footer.path("blocks").get(0).path("options").path(FooterJson.SHOW_NAME).asBoolean()).isTrue();
    }

    @Test
    void theEntriesOfTheMenuBecomeLinksAndTheLegalPagesAreFoundByTheirAddress() {
        final MenuItem child = entry(TEAM, null);
        child.setParentId(UUID.randomUUID());
        final List<MenuItem> menu = List.of(entry(TEAM, "phone"), entry(IMPRINT, null), entry(PRIVACY, null), link("https://verband.example/"), child);

        final JsonNode footer = FooterBlocks.fromBefore(Footer.SIMPLE, menu, null, List.of(), SLUGS);

        // the footer only ever showed the top level
        final JsonNode links = footer.path("blocks").get(0).path("data").path(FooterJson.LINKS);
        assertThat(links).hasSize(4);
        assertThat(links.get(0).path(FooterJson.LINK).asString()).isEqualTo("page:" + TEAM);
        assertThat(links.get(0).path(FooterJson.ICON).asString()).isEqualTo("phone");
        assertThat(links.get(3).path(FooterJson.LINK).asString()).isEqualTo("https://verband.example/");
        assertThat(footer.path(FooterJson.LEGAL).path(FooterJson.IMPRINT).asString()).isEqualTo(IMPRINT.toString());
        assertThat(footer.path(FooterJson.LEGAL).path(FooterJson.PRIVACY).asString()).isEqualTo(PRIVACY.toString());
    }

    @Test
    void onlyTheFirstPageOfEachLegalKindCounts() {
        final UUID second = UUID.randomUUID();
        final Map<UUID, Collection<String>> slugs = Map.of(IMPRINT, List.of("impressum"), second, List.of("legal-notice"));

        final JsonNode footer = FooterBlocks.fromBefore(Footer.SIMPLE, List.of(entry(IMPRINT, null), entry(second, null)), null, List.of(), slugs);

        assertThat(footer.path(FooterJson.LEGAL).path(FooterJson.IMPRINT).asString()).isEqualTo(IMPRINT.toString());
        assertThat(footer.path(FooterJson.LEGAL).has(FooterJson.PRIVACY)).isFalse();
    }

    private static List<String> types(final JsonNode footer) {
        return footer.path("blocks").valueStream().map(block -> block.path("type").asString()).toList();
    }

    private static MenuItem entry(final UUID pageId, final String icon) {
        final Page page = new Page();
        page.setId(pageId);
        final MenuItem item = new MenuItem();
        item.setLabels(JsonNodeFactory.instance.objectNode().put("de", "Eintrag"));
        item.setPage(page);
        item.setIcon(icon);
        return item;
    }

    private static MenuItem link(final String url) {
        final MenuItem item = new MenuItem();
        item.setLabels(JsonNodeFactory.instance.objectNode().put("de", "Link"));
        item.setUrl(url);
        return item;
    }
}
