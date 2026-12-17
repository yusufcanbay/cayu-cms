package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;

import static org.assertj.core.api.Assertions.assertThat;

/** The footer of an own website template (ticket #45) in the preview and when it is applied. */
class TemplateFooterTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Map<String, String> PATHS = Map.of("team", "/team/", "impressum", "/impressum/", "datenschutz", "/datenschutz/");
    private static final Map<String, String> TITLES = Map.of("team", "Team", "impressum", "Impressum", "datenschutz", "Datenschutz");

    @Test
    void thePreviewLeadsLinksToThePagesOfTheTemplateAndAddsTheLegalPagesNotLinked() {
        final JsonNode footer = MAPPER.readTree("""
                {"blocks":[{"id":"l","type":"footer-links","data":{"links":[{"label":{"de":"Team"},"link":"$page:team"},
                  {"label":{"de":"Böse"},"link":"javascript:alert(1)"},{"label":{"de":"Fehlt"},"link":"$page:weg"},{"label":{"de":""},"link":"https://a.example/"},
                  {"label":{"de":"Impressum"},"link":"$page:impressum"}]}},
                 {"id":"b","type":"footer-button","data":{"label":{"de":"Termin"},"link":"https://termin.example/"}},
                 {"id":"t","type":"footer-text","data":{"text":{"de":"Für alle da"}}}],
                 "legal":{"imprint":"$page:impressum","privacy":"$page:datenschutz","statement":"$page:weg"}}""");

        final List<FooterPart> parts = TemplateFooter.preview(footer, "de", PATHS, TITLES);

        // unsafe, gone, without text: left out; the legal notice linked already, the privacy policy added to the last links
        assertThat(parts.getFirst().links().get("de")).extracting(MenuLink::href).containsExactly("/team/", "/impressum/", "/datenschutz/");
        assertThat(parts.getFirst().links().get("de").getLast().label()).isEqualTo("Datenschutz");
        assertThat(parts.get(1).links().get("de")).extracting(MenuLink::href).containsExactly("https://termin.example/");
        assertThat(parts.get(2).texts()).containsEntry("de", "Für alle da");
        assertThat(parts).hasSize(3);
    }

    @Test
    void withoutLinksThePreviewPutsTheLegalPagesInAColumnOfTheirOwn() {
        final JsonNode footer = MAPPER.readTree("""
                {"blocks":[{"id":"t","type":"footer-text","data":{}}],"legal":{"imprint":"$page:impressum","privacy":"kein-verweis"}}""");

        final List<FooterPart> parts = TemplateFooter.preview(footer, "de", PATHS, TITLES);

        assertThat(parts).extracting(FooterPart::type).containsExactly(FooterJson.TYPE_TEXT, FooterJson.TYPE_LINKS);
        assertThat(parts.get(1).links().get("de")).extracting(MenuLink::label).containsExactly("Impressum");
        assertThat(parts.getFirst().texts()).isEmpty();
    }

    @Test
    void appliedTheLegalPagesAreTheIdsOfThePagesMade() {
        final UUID imprint = UUID.randomUUID();
        final UUID other = UUID.randomUUID();
        final JsonNode resolved = MAPPER.readTree("""
                {"blocks":[],"legal":{"imprint":"page:%s","privacy":"page:%s","statement":"$page:weg"},"columns":2,"tone":"dark"}""".formatted(imprint, other));

        final JsonNode footer = TemplateFooter.applied(resolved, Set.of(imprint));

        // a page the template did not make, or a key left unresolved: no legal page
        assertThat(footer.path(FooterJson.LEGAL).properties()).hasSize(1);
        assertThat(footer.path(FooterJson.LEGAL).path(FooterJson.IMPRINT).asString()).isEqualTo(imprint.toString());
        assertThat(footer.path(FooterJson.COLUMNS).asInt()).isEqualTo(resolved.path(FooterJson.COLUMNS).asInt());
        assertThat(footer.path(FooterJson.TONE).asString()).isEqualTo("dark");
    }
}
