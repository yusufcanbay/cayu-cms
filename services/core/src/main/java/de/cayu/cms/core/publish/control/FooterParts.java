package de.cayu.cms.core.publish.control;

import tools.jackson.databind.node.JsonNodeFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.SiteModel.FooterPart;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.setting.boundary.Footer;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/** The blocks of a footer made from links already found per view — for the preview of a website template, which has no footer of its own yet. */
public final class FooterParts {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private FooterParts() {
    }

    /** The footer of the form chosen in the design with these links and texts per view (as FooterBlocks makes it from a website's data). */
    public static List<FooterPart> before(final Footer form, final Map<String, List<MenuLink>> links, final Map<String, String> texts,
                                          final List<SocialLinkDto> social) {
        final List<FooterPart> parts = new ArrayList<>();
        switch (form) {
            case COLUMNS -> {
                parts.add(new FooterPart(FooterJson.TYPE_TEXT, FooterJson.TYPE_TEXT, JSON.objectNode(), JSON.objectNode().put(FooterJson.SHOW_NAME, true), texts, Map.of()));
                parts.add(new FooterPart(FooterJson.TYPE_CONTACT, FooterJson.TYPE_CONTACT, JSON.objectNode(), JSON.objectNode(), Map.of(), Map.of()));
                parts.add(new FooterPart(FooterJson.TYPE_HOURS, FooterJson.TYPE_HOURS, JSON.objectNode(), JSON.objectNode(), Map.of(), Map.of()));
            }
            case SIMPLE -> {
                // only the links
            }
        }
        parts.add(new FooterPart(FooterJson.TYPE_LINKS, FooterJson.TYPE_LINKS, JSON.objectNode(), JSON.objectNode(), Map.of(), links));
        if (!social.isEmpty()) {
            // a full-width row below the columns, as before
            parts.add(new FooterPart(FooterJson.TYPE_SOCIAL, FooterJson.TYPE_SOCIAL, JSON.objectNode(), JSON.objectNode().put(FooterJson.SPAN, FooterJson.SPAN_ROW),
                    Map.of(), Map.of()));
        }
        return parts;
    }
}
