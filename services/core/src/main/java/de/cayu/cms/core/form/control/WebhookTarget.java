package de.cayu.cms.core.form.control;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;

import de.cayu.cms.core.common.PublicAddresses;

/**
 * Where a form may send its answers. Only https to addresses on the internet — a form must not become a way into the
 * server's own network (SSRF). The installation may allow its network (CAYU_WEBHOOK_ALLOW_PRIVATE), then also http.
 * Resolves the name, so call it off the event loop.
 */
public final class WebhookTarget {

    /** The address is not a usable web address. */
    private static final String INVALID = "form.webhookInvalid";
    private static final String HTTP = "http";

    /**
     * The result of the check: the problem (a code), or the address the name led to — the connection goes there and nowhere else, so a name
     * that answers differently the second time (DNS rebinding) cannot lead into the own network. No address: any (private ones allowed).
     */
    public record Checked(String problem, InetAddress address) {

        static Checked refused(final String problem) {
            return new Checked(problem, null);
        }
    }

    private WebhookTarget() {
    }

    /** null if the address may be used, else the code of the problem ({@code form.webhookInvalid}, …). */
    public static String problem(final String url, final boolean allowPrivate) {
        return check(url, allowPrivate).problem();
    }

    /** The problem of the address, or where to connect. */
    public static Checked check(final String url, final boolean allowPrivate) {
        final URI uri;
        try {
            uri = new URI(url.strip());
        } catch (final URISyntaxException _) {
            // not an address at all: that is the problem the admin is told
            return Checked.refused(INVALID);
        }
        final String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        final boolean secure = scheme.equals("https");
        if ((!secure && !(allowPrivate && scheme.equals(HTTP))) || uri.getHost() == null || uri.getUserInfo() != null) {
            // plain http to a server on the internet: say that it needs https
            if (!secure && !allowPrivate && scheme.equals(HTTP)) {
                return Checked.refused("form.webhookHttps");
            }
            return Checked.refused(INVALID);
        }
        if (allowPrivate) {
            return new Checked(null, null);
        }
        final InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (final UnknownHostException _) {
            // the name does not exist: that is the problem the admin is told
            return Checked.refused("form.webhookUnknownHost");
        }
        for (final InetAddress address : addresses) {
            if (!PublicAddresses.isPublic(address)) {
                return Checked.refused("form.webhookPrivate");
            }
        }
        return new Checked(null, addresses[0]);
    }
}
