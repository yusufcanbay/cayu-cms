package de.cayu.cms.core.wordpress.control;

import java.net.InetAddress;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDownloaderTest {

    private final ImageDownloader downloader = new ImageDownloader();

    @Test
    void onlyFromTheOldSiteAndNeverIntoTheOwnNetwork() {
        // another host than the old site
        assertThat(this.downloader.download("https://anderswo.de/bild.png", "alte-praxis.de")).isNull();
        // not http(s)
        assertThat(this.downloader.download("file:///etc/passwd", "alte-praxis.de")).isNull();
        // the old site's name, but pointing at this machine (allowPrivateHosts is off outside Quarkus tests)
        assertThat(this.downloader.download("http://localhost/wp-content/bild.png", "localhost")).isNull();
        // another port than the web's: refused before any name is looked up
        assertThat(this.downloader.download("http://alte-praxis.de:6379/bild.png", "alte-praxis.de")).isNull();
        // an export without the address of its website: no image is its own (before: a NullPointerException ended the whole import)
        assertThat(this.downloader.download("https://alte-praxis.de/bild.png", null)).isNull();
    }

    /** One address of several inside the own network is enough: which one a connection would take is not known. */
    @Test
    void aNameWithAnAddressInsideIsNotAsked() {
        this.downloader.lookup = host -> new InetAddress[] {InetAddress.getByName("93.184.215.14"), InetAddress.getByName("10.0.0.5")};
        assertThat(this.downloader.download("https://alte-praxis.de/bild.png", "alte-praxis.de")).isNull();
    }
}
