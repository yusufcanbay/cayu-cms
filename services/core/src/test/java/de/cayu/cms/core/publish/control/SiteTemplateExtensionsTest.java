package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SiteTemplateExtensionsTest {

    @Test
    void phoneLinksDialTheRightNumberFromAnywhere() {
        assertThat(SiteTemplateExtensions.telHref("+49 (0)30 / 123-45")).isEqualTo("tel:+493012345");
        assertThat(SiteTemplateExtensions.telHref(" +44 (0)20 7946 0018 ")).isEqualTo("tel:+442079460018");
        assertThat(SiteTemplateExtensions.telHref("030 123 456")).isEqualTo("tel:030123456");
        assertThat(SiteTemplateExtensions.telHref("555.123.4567")).isEqualTo("tel:5551234567");
    }

    @Test
    void timesAreWrittenAsInTheLanguageOfTheView() {
        assertThat(SiteTemplateExtensions.clock("08:30", "de")).isEqualTo("08:30");
        assertThat(SiteTemplateExtensions.clock("17:00", "en")).matches("5:00\\hPM");
        assertThat(SiteTemplateExtensions.clock("17:00", "en-GB")).isEqualTo("17:00");
        assertThat(SiteTemplateExtensions.clock("17:00", "tr")).isEqualTo("17:00");
    }

    @Test
    void whatIsNoTimeIsShownAsItIs() {
        assertThat(SiteTemplateExtensions.clock("", "de")).isEmpty();
        assertThat(SiteTemplateExtensions.clock(null, "de")).isEmpty();
        assertThat(SiteTemplateExtensions.clock("bald", "de")).isEqualTo("bald");
    }
}
