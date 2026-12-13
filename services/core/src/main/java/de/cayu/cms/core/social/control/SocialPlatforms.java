package de.cayu.cms.core.social.control;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.cayu.cms.core.common.Resources;

/**
 * The social media platforms a website can link its profiles to (ticket #28): contracts/social.json, shared with the admin — their keys in order,
 * their names (brands, the same in every language) and the hosts of their addresses, from which a profile address tells its platform.
 */
public final class SocialPlatforms {

    /** Any other address: the general link icon, named by its host. */
    public static final String OTHER = "other";
    /** Mastodon runs on many servers: an address on an unknown host whose path starts with {@link #MASTODON_PATH} is taken for it. */
    static final String MASTODON = "mastodon";
    private static final String MASTODON_PATH = "/@";
    /** The front of a host that is still the same site ("www.instagram.com" is instagram.com). */
    private static final String WWW = "www.";

    /** One platform as social.json has it: its name ("" for {@link #OTHER}) and the hosts of its addresses. */
    record Platform(String name, List<String> hosts) {
    }

    /** social.json — its explanation and the platforms in order. */
    record Contract(@JsonProperty("$comment") String comment, Map<String, Platform> platforms) {
    }

    private static final Map<String, Platform> PLATFORMS = Resources.readGenerated("contracts/social.json", Contract.class).platforms();

    private SocialPlatforms() {
    }

    public static List<String> keys() {
        return List.copyOf(PLATFORMS.keySet());
    }

    public static boolean exists(final String key) {
        return key != null && PLATFORMS.containsKey(key);
    }

    /**
     * What a screen reader hears for a link: the platform's name — for {@link #OTHER} the host of the address ("example.org"), the address itself
     * if it has none.
     */
    public static String name(final String key, final String url) {
        final Platform platform = PLATFORMS.get(key);
        if (platform != null && !platform.name().isEmpty()) {
            return platform.name();
        }
        final String host = host(url);
        return host != null ? host : url;
    }

    /** The platform of a profile address: by its host, an unknown host with a path {@code /@…} Mastodon, else {@link #OTHER}. */
    public static String of(final String url) {
        final URI uri = uri(url);
        final String host = host(url);
        if (uri == null || host == null) {
            return OTHER;
        }
        for (final Map.Entry<String, Platform> platform : PLATFORMS.entrySet()) {
            for (final String known : platform.getValue().hosts()) {
                if (host.equals(known) || host.endsWith("." + known)) {
                    return platform.getKey();
                }
            }
        }
        final String path = uri.getRawPath();
        if (path != null && path.startsWith(MASTODON_PATH)) {
            return MASTODON;
        }
        return OTHER;
    }

    /** The host of an address in small letters, without "www." — null if it has none. */
    static String host(final String url) {
        final URI uri = uri(url);
        if (uri == null || uri.getHost() == null) {
            return null;
        }
        final String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith(WWW)) {
            return host.substring(WWW.length());
        }
        return host;
    }

    private static URI uri(final String url) {
        if (url == null) {
            return null;
        }
        try {
            return new URI(url.strip());
        } catch (final URISyntaxException exception) {
            // not an address: it has no platform and no host
            return null;
        }
    }
}
