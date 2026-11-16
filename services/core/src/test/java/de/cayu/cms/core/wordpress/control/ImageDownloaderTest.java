package de.cayu.cms.core.wordpress.control;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDownloaderTest {

    private final ImageDownloader downloader = new ImageDownloader();

    @Test
    void onlyPublicAddressesCount() throws UnknownHostException {
        for (final String internal : new String[] {"127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.10", "169.254.169.254",
                "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1"}) {
            assertThat(ImageDownloader.isPublic(InetAddress.getByName(internal))).as(internal).isFalse();
        }
        assertThat(ImageDownloader.isPublic(InetAddress.getByName("93.184.215.14"))).isTrue();
        assertThat(ImageDownloader.isPublic(InetAddress.getByName("2a00:1450:4001::1"))).isTrue();
    }

    @Test
    void onlyFromTheOldSiteAndNeverIntoTheOwnNetwork() {
        // another host than the old site
        assertThat(this.downloader.download("https://anderswo.de/bild.png", "alte-praxis.de")).isNull();
        // not http(s)
        assertThat(this.downloader.download("file:///etc/passwd", "alte-praxis.de")).isNull();
        // the old site's name, but pointing at this machine (allowPrivateHosts is off outside Quarkus tests)
        assertThat(this.downloader.download("http://localhost/wp-content/bild.png", "localhost")).isNull();
        // an export without the address of its website: no image is its own (before: a NullPointerException ended the whole import)
        assertThat(this.downloader.download("https://alte-praxis.de/bild.png", null)).isNull();
    }
}
