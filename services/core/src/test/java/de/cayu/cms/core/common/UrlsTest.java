package de.cayu.cms.core.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Which links stay on the website and which lead elsewhere — as a browser reads them, not as they look. */
class UrlsTest {

    @Test
    void pathsOfTheSameWebsite() {
        assertThat(Urls.isSameSitePath("/shop/a.webp")).isTrue();
        // a space is kept by browsers (sent as %20): still a path here
        assertThat(Urls.isSameSitePath("/datei mit leerzeichen.pdf")).isTrue();
        assertThat(Urls.isSameSitePath("//other.example/a")).isFalse();
        assertThat(Urls.isSameSitePath("shop/a")).isFalse();
        assertThat(Urls.isSameSitePath(null)).isFalse();
    }

    @Test
    void whatBrowsersTurnIntoAnotherServerIsRefused() {
        // browsers read "\" as "/" and drop tab, line feed and carriage return: each of these becomes //other.example/
        assertThat(Urls.isSameSitePath("/\\other.example/")).isFalse();
        assertThat(Urls.isSameSitePath("/\t/other.example/")).isFalse();
        assertThat(Urls.isSameSitePath("/\n/other.example/")).isFalse();
        assertThat(Urls.isSameSitePath("/\r/other.example/")).isFalse();
        // the control characters at both ends of the range: U+001F (last below the space) and U+007F; the space U+0020 is the first one allowed
        assertThat(Urls.isSameSitePath("/a\u001fb")).isFalse();
        assertThat(Urls.isSameSitePath("/a\u007fb")).isFalse();
        assertThat(Urls.isSameSitePath("/a b")).isTrue();
        assertThat(Urls.isSameSitePath("/a~b")).isTrue();
    }

    @Test
    void linksTakeTheSameRuleForPaths() {
        assertThat(Urls.isSafe("/kontakt")).isTrue();
        assertThat(Urls.isSafe("/\t/other.example/")).isFalse();
        assertThat(Urls.isSafe("/\\other.example/")).isFalse();
        assertThat(Urls.isSafe("https://other.example/")).isTrue();
        assertThat(Urls.isSafe("javascript:alert(1)")).isFalse();
    }
}
