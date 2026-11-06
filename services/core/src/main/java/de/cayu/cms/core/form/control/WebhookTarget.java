package de.cayu.cms.core.form.control;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;

/**
 * Where a form may send its answers. Only https to addresses on the internet — a form must not become a way into the
 * server's own network (SSRF). The installation may allow its network (CAYU_WEBHOOK_ALLOW_PRIVATE), then also http.
 * Resolves the name, so call it off the event loop.
 */
public final class WebhookTarget {

    /** The address is not a usable web address. */
    private static final String INVALID = "form.webhookInvalid";
    private static final String HTTP = "http";

    private WebhookTarget() {
    }

    /** null if the address may be used, else the code of the problem ({@code form.webhookInvalid}, …). */
    public static String problem(final String url, final boolean allowPrivate) {
        final URI uri;
        try {
            uri = new URI(url.strip());
        } catch (final URISyntaxException _) {
            // not an address at all: that is the problem the admin is told
            return INVALID;
        }
        final String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        final boolean secure = scheme.equals("https");
        if ((!secure && !(allowPrivate && scheme.equals(HTTP))) || uri.getHost() == null || uri.getUserInfo() != null) {
            // plain http to a server on the internet: say that it needs https
            if (!secure && !allowPrivate && scheme.equals(HTTP)) {
                return "form.webhookHttps";
            }
            return INVALID;
        }
        if (allowPrivate) {
            return null;
        }
        try {
            for (final InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                if (isPrivate(address)) {
                    return "form.webhookPrivate";
                }
            }
        } catch (final UnknownHostException _) {
            // the name does not exist: that is the problem the admin is told
            return "form.webhookUnknownHost";
        }
        return null;
    }

    private static boolean isPrivate(final InetAddress address) {
        if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || address.isAnyLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        final byte[] bytes = address.getAddress();
        // IPv6 unique local (fc00::/7) and IPv4 carrier-grade NAT (100.64.0.0/10)
        if (address instanceof Inet6Address) {
            return (bytes[0] & 0xfe) == 0xfc;
        }
        return (bytes[0] & 0xff) == 100 && (bytes[1] & 0xc0) == 64;
    }
}
