package de.cayu.cms.core.auth.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QrCodesTest {

    @Test
    void svgWithoutAnythingFromOutside() {
        final String svg = QrCodes.svg("otpauth://totp/CaYu?secret=ABC");
        assertThat(svg).startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\"").endsWith("</svg>").contains("<path d=\"M").doesNotContain("href");
    }
}
