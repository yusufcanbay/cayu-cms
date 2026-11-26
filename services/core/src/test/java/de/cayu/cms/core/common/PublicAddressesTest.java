package de.cayu.cms.core.common;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Webhooks, the AI check and image downloads go to the internet only — never to this machine, the Docker network or the provider's. */
class PublicAddressesTest {

    @Test
    void ownNetworksAndReservedRangesAreNotPublic() throws UnknownHostException {
        final String[] internal = {
                "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.10", "169.254.169.254", "100.64.0.1", "0.0.0.0", "0.1.2.3",
                "192.0.0.8", "198.18.0.1", "198.19.255.1", "240.0.0.1", "255.255.255.255", "224.0.0.1",
                "::1", "::", "fd00::1", "fe80::1", "ff02::1", "64:ff9b::a00:1", "2002:a00:1::1", "::ffff:127.0.0.1"};
        for (final String address : internal) {
            assertThat(PublicAddresses.isPublic(InetAddress.getByName(address))).as(address).isFalse();
        }
    }

    @Test
    void addressesOnTheInternetArePublic() throws UnknownHostException {
        // just outside the ranges above: 198.17, 198.20, 192.0.1, 100.128, 239.x is multicast so 223.x
        for (final String address : new String[] {"93.184.215.14", "198.17.0.1", "198.20.0.1", "192.0.1.1", "100.128.0.1", "223.255.255.1",
                "2a00:1450:4001::1"}) {
            assertThat(PublicAddresses.isPublic(InetAddress.getByName(address))).as(address).isTrue();
        }
    }
}
