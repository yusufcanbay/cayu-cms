package de.cayu.cms.core.publish.control;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterTone;

import static org.assertj.core.api.Assertions.assertThat;

/** Which theme a website gets, and what "basis" — the theme the others build on — brings itself. */
@QuarkusTest
class SiteThemesTest {

    /** Carries every template and the shared stylesheet, builds on nothing. */
    private static final String BASIS = "basis";

    @Inject
    SiteThemes siteThemes;

    @Test
    void aThemeThatIsNotThereBecomesTheDefault() {
        final SiteModel model = new SiteModel(1, "gibt-es-nicht", null, true, null, null, null, null, null, null, null, null, null, null, null, null, null, false, Map.of(),
                List.of(), null, Map.of(), List.of(), List.of(), List.of(), FooterColumns.NONE, FooterTone.LIGHT);

        assertThat(this.siteThemes.themeOf(model)).isEqualTo(ThemeRegistry.DEFAULT_THEME);
    }

    @Test
    void basisHasItsOwnTemplatesAndOnlyItsOwnStylesheet() {
        assertThat(this.siteThemes.hasSearch(BASIS)).isTrue();

        final byte[] own = this.siteThemes.readAsset("themes/" + BASIS + "/" + SiteAssets.THEME_CSS);
        final String css = new String(this.siteThemes.themeCss(BASIS), StandardCharsets.UTF_8);
        assertThat(css).isEqualTo(new String(own, StandardCharsets.UTF_8));
    }
}
