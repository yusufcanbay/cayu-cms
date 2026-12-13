package de.cayu.cms.core.social.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/**
 * The social media links of a website as they are stored (setting "social": {@code {"list": [{"platform", "url"}]}} — a setting is a JSON object),
 * in the order the footer shows them. Only links: no feeds, no buttons, nothing of the platforms is loaded.
 */
public final class SocialLinks {

    /** At most this many links — a row in the footer, not a directory. */
    public static final int MAX_LINKS = 20;
    /** As long as an address may be (the same as a link in a menu). */
    public static final int MAX_URL = 500;
    /** As long as a key of contracts/social.json may be. */
    public static final int MAX_PLATFORM = 30;

    static final String LIST = "list";
    static final String PLATFORM = "platform";
    static final String URL = "url";
    /** A profile is a web address: no mailto:, tel:, no path of the website. */
    private static final Set<String> SCHEMES = Set.of("http", "https");

    private SocialLinks() {
    }

    /** The setting as it is stored, of these links (already checked). */
    public static ObjectNode stored(final List<SocialLinkDto> links) {
        final ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.set(LIST, written(links));
        return stored;
    }

    /** The links as a JSON list {@code [{"platform", "url"}]} — in the setting and in a website template. */
    public static ArrayNode written(final List<SocialLinkDto> links) {
        final ArrayNode list = JsonNodeFactory.instance.arrayNode();
        for (final SocialLinkDto link : links) {
            list.addObject().put(PLATFORM, link.platform()).put(URL, link.url());
        }
        return list;
    }

    /** The links of a stored setting — what is not a valid link (a broken or hand-made value) left out; none without it. */
    public static List<SocialLinkDto> listOf(final JsonNode stored) {
        if (stored == null) {
            return new ArrayList<>();
        }
        return read(stored.path(LIST));
    }

    /** The links of a JSON list as {@link #written} makes it — what is not a valid link left out, at most {@link #MAX_LINKS}. */
    public static List<SocialLinkDto> read(final JsonNode list) {
        final List<SocialLinkDto> links = new ArrayList<>();
        for (final JsonNode link : list) {
            final SocialLinkDto found = new SocialLinkDto(link.path(PLATFORM).asText(""), link.path(URL).asText("").strip());
            if (isValid(found) && links.size() < MAX_LINKS) {
                links.add(found);
            }
        }
        return links;
    }

    /** The links as they are saved — the addresses stripped; refused if one is not a known platform with a web address, or there are too many. */
    public static List<SocialLinkDto> checked(final List<SocialLinkDto> links) {
        if (links.size() > MAX_LINKS) {
            throw ApiErrors.badRequest("social.tooMany");
        }
        final List<SocialLinkDto> checked = new ArrayList<>();
        for (final SocialLinkDto link : links) {
            final SocialLinkDto stripped = new SocialLinkDto(link.platform(), link.url().strip());
            if (!SocialPlatforms.exists(stripped.platform())) {
                throw ApiErrors.badRequest("social.unknownPlatform");
            }
            if (!isWebAddress(stripped.url())) {
                throw ApiErrors.badRequest("social.badUrl");
            }
            checked.add(stripped);
        }
        return checked;
    }

    private static boolean isValid(final SocialLinkDto link) {
        return SocialPlatforms.exists(link.platform()) && isWebAddress(link.url());
    }

    /** An address with http(s) and a host, not longer than {@link #MAX_URL}. "https://instagram.com/praxis" ✓, "javascript:alert(1)" ✗, "/kontakt" ✗. */
    public static boolean isWebAddress(final String url) {
        if (url.isEmpty() || url.length() > MAX_URL) {
            return false;
        }
        try {
            final URI uri = new URI(url);
            return uri.getScheme() != null && SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT)) && uri.getHost() != null;
        } catch (final URISyntaxException exception) {
            // not an address at all: refused like any other that is not a web address
            return false;
        }
    }
}
