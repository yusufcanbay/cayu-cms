package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.publish.control.SiteModel.PageView;

/** Small helpers every part of the website generator needs: a text in the view, a page in the view, an address, escaping. */
final class SiteViews {

    private SiteViews() {
    }

    /** A published page in this view, else in another one (its language may not exist there); null if not online. */
    static PageView pageIn(final SiteModel model, final String pageId, final String view) {
        return model.pages().stream()
                .filter(page -> page.pageId().equals(pageId))
                .min(Comparator.comparing(page -> !page.view().equals(view)))
                .orElse(null);
    }
    static SitePaths paths(final SiteModel model) {
        return SitePaths.of(model.defaultLanguage());
    }
    /** Every field of an address (empty when not given — the templates ask for each), or null for none. */
    static Map<String, String> addressValues(final JsonNode address) {
        if (address == null) {
            return null;
        }
        final Map<String, String> values = new LinkedHashMap<>();
        for (final ContactField field : ContactField.values()) {
            values.put(field.key(), address.path(field.key()).asText(""));
        }
        return values;
    }
    /** Escaped for an HTML attribute in double quotes. */
    static String attr(final String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }
    /** Text in the view; the easy variant falls back to its language, anything else to the first text there is. */
    static String textIn(final JsonNode texts, final String view) {
        if (texts == null || !texts.isObject()) {
            return "";
        }
        final JsonNode own = texts.get(view);
        if (own != null && own.isTextual() && !own.asText().isBlank()) {
            return own.asText();
        }
        final JsonNode base = texts.get(Languages.base(view));
        if (base != null && base.isTextual()) {
            return base.asText();
        }
        return "";
    }

    /** The public address of the website without a trailing slash — for canonical links, hreflang and the sitemap. */
    static String baseUrl(final SiteConfig siteConfig) {
        final String url = siteConfig.baseUrl().strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
