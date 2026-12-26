package de.cayu.cms.core.common;

import java.net.InetAddress;
import java.net.URI;

import io.vertx.core.http.RequestOptions;
import io.vertx.core.net.SocketAddress;

/**
 * Connects to the address that was checked and nowhere else: looked up again when connecting, a name could answer differently the second time
 * (DNS rebinding) and lead into the server's own network.
 */
public final class PinnedConnection {

    /** Standard ports of https and http (RFC 9110). */
    private static final int HTTPS_PORT = 443;
    private static final int HTTP_PORT = 80;

    private PinnedConnection() {
    }

    /** The request goes to {@code address}; the name of {@code uri} stays in the Host header and for TLS. */
    public static void to(final RequestOptions request, final URI uri, final InetAddress address) {
        request.setServer(SocketAddress.inetSocketAddress(portOf(uri), address.getHostAddress()));
    }

    /** The port of an address, or the one of its scheme (https 443, http 80). */
    private static int portOf(final URI uri) {
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? HTTPS_PORT : HTTP_PORT;
    }
}
