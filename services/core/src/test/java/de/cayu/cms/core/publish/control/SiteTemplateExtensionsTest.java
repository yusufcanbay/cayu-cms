package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SiteTemplateExtensionsTest {

    private static final SiteModel.SiteCountry GERMANY = new SiteModel.SiteCountry("+49", "0", false);
    private static final SiteModel.SiteCountry USA = new SiteModel.SiteCountry("+1", "", true);

    @Test
    void phoneLinksDialTheRightNumberFromAnywhere() {
        assertThat(SiteTemplateExtensions.telHref("+49 (0)30 / 123-45", GERMANY)).isEqualTo("tel:+493012345");
        assertThat(SiteTemplateExtensions.telHref(" +44 (0)20 7946 0018 ", GERMANY)).isEqualTo("tel:+442079460018");
        assertThat(SiteTemplateExtensions.telHref("030 123 456", GERMANY)).isEqualTo("tel:+4930123456");
        assertThat(SiteTemplateExtensions.telHref("0043 1 234 56", GERMANY)).isEqualTo("tel:+43123456");
        assertThat(SiteTemplateExtensions.telHref("112", GERMANY)).as("short numbers as they are").isEqualTo("tel:112");
        assertThat(SiteTemplateExtensions.telHref("", GERMANY)).isEqualTo("tel:");
        assertThat(SiteTemplateExtensions.telHref("555.123.4567", USA)).isEqualTo("tel:+15551234567");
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
