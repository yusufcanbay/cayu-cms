package de.cayu.cms.core.common;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Whether an address is out on the internet — where a webhook, the AI check or an image download may go, so a form or an import never
 * reaches this machine, its Docker network or the provider's internal services. IPv4-mapped IPv6 addresses arrive as IPv4 (Java).
 */
public final class PublicAddresses {

    /** First byte of 0.0.0.0/8 ("this network", RFC 1122). */
    private static final int THIS_NETWORK = 0;
    /** 100.64.0.0/10, carrier-grade NAT (RFC 6598): first byte, the bits of the second that count, their value. */
    private static final int SHARED = 100;
    private static final int SHARED_MASK = 0xc0;
    private static final int SHARED_SECOND = 64;
    /** 192.0.0.0/24, IETF protocol assignments (RFC 6890). */
    private static final int[] PROTOCOL_ASSIGNMENTS = {192, 0, 0};
    /** 198.18.0.0/15, benchmarking (RFC 2544): first byte, the second without its last bit. */
    private static final int BENCHMARK = 198;
    private static final int BENCHMARK_SECOND = 18;
    /** 240.0.0.0/4, reserved, and 255.255.255.255 (RFC 1112, 919): first byte from here on. */
    private static final int RESERVED_FROM = 240;
    /** fc00::/7, unique local (RFC 4193): first byte without its last bit. */
    private static final int UNIQUE_LOCAL = 0xfc;
    /** 64:ff9b::/96, NAT64 (RFC 6052) — leads to any IPv4 address, also private ones: the first 12 bytes. */
    private static final int[] NAT64 = {0x00, 0x64, 0xff, 0x9b, 0, 0, 0, 0, 0, 0, 0, 0};
    /** 2002::/16, 6to4 (RFC 3056) — likewise wraps an IPv4 address: the first two bytes. */
    private static final int[] SIX_TO_FOUR = {0x20, 0x02};
    private static final int BYTE = 0xff;
    private static final int WITHOUT_LAST_BIT = 0xfe;

    private PublicAddresses() {
    }

    public static boolean isPublic(final InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        final byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            return isPublicIpv4(bytes);
        }
        if (address instanceof Inet6Address) {
            return (bytes[0] & WITHOUT_LAST_BIT) != UNIQUE_LOCAL && !startsWith(bytes, NAT64) && !startsWith(bytes, SIX_TO_FOUR);
        }
        return false;
    }

    private static boolean isPublicIpv4(final byte[] bytes) {
        final int first = bytes[0] & BYTE;
        final int second = bytes[1] & BYTE;
        if (first == THIS_NETWORK || first >= RESERVED_FROM) {
            return false;
        }
        if (first == SHARED && (second & SHARED_MASK) == SHARED_SECOND) {
            return false;
        }
        if (first == BENCHMARK && (second & WITHOUT_LAST_BIT) == BENCHMARK_SECOND) {
            return false;
        }
        return !startsWith(bytes, PROTOCOL_ASSIGNMENTS);
    }

    private static boolean startsWith(final byte[] bytes, final int[] prefix) {
        for (int index = 0; index < prefix.length; index++) {
            if ((bytes[index] & BYTE) != prefix[index]) {
                return false;
            }
        }
        return true;
    }
}
