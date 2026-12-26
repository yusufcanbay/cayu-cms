package de.cayu.cms.core.form.control;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

import de.cayu.cms.core.common.AddressProblem;
import de.cayu.cms.core.common.PublicAddresses;

/**
 * Where a form may send its answers. Only https to addresses on the internet — a form must not become a way into the
 * server's own network (SSRF). The installation may allow its network (CAYU_WEBHOOK_ALLOW_PRIVATE), then also http.
 * Resolves the name, so call it off the event loop.
 */
public final class WebhookTarget {

    private static final String HTTP = "http";

    /**
     * The result of the check: the problem, or the address the name led to — the connection goes there and nowhere else, so a name
     * that answers differently the second time (DNS rebinding) cannot lead into the own network. No address: any (private ones allowed).
     */
    public record Checked(AddressProblem problem, InetAddress address) {

        static Checked refused(final AddressProblem problem) {
            return new Checked(problem, null);
        }
    }

    private WebhookTarget() {
    }

    /** The code of a problem as the admin is told it of a webhook. */
    public static String code(final AddressProblem problem) {
        return switch (problem) {
            case INVALID -> "form.webhookInvalid";
            case HTTPS_NEEDED -> "form.webhookHttps";
            case UNKNOWN_HOST -> "form.webhookUnknownHost";
            case PRIVATE_NETWORK -> "form.webhookPrivate";
        };
    }

    /** null if the address may be used, else the problem. */
    public static AddressProblem problem(final String url, final boolean allowPrivate) {
        return check(url, allowPrivate).problem();
    }

    /** The problem of the address, or where to connect. */
    public static Checked check(final String url, final boolean allowPrivate) {
        final URI uri;
        try {
            uri = new URI(url.strip());
        } catch (final URISyntaxException _) {
            // not an address at all: that is the problem the admin is told
            return Checked.refused(AddressProblem.INVALID);
        }
        final String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        final boolean secure = scheme.equals("https");
        if ((!secure && !(allowPrivate && scheme.equals(HTTP))) || uri.getHost() == null || uri.getUserInfo() != null) {
            // plain http to a server on the internet: say that it needs https
            if (!secure && !allowPrivate && scheme.equals(HTTP)) {
                return Checked.refused(AddressProblem.HTTPS_NEEDED);
            }
            return Checked.refused(AddressProblem.INVALID);
        }
        if (allowPrivate) {
            return new Checked(null, null);
        }
        final InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (final UnknownHostException _) {
            // the name does not exist: that is the problem the admin is told
            return Checked.refused(AddressProblem.UNKNOWN_HOST);
        }
        for (final InetAddress address : addresses) {
            if (!PublicAddresses.isPublic(address)) {
                return Checked.refused(AddressProblem.PRIVATE_NETWORK);
            }
        }
        return new Checked(null, addresses[0]);
    }
}
