package de.cayu.cms.core.setting;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.setting.boundary.Background;
import de.cayu.cms.core.setting.boundary.Corners;
import de.cayu.cms.core.setting.boundary.DesignChoice;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.Font;
import de.cayu.cms.core.setting.boundary.Footer;
import de.cayu.cms.core.setting.boundary.HeaderTone;
import de.cayu.cms.core.setting.boundary.Nav;
import de.cayu.cms.core.setting.boundary.Portraits;
import de.cayu.cms.core.setting.boundary.Width;
import de.cayu.cms.core.setting.boundary.Scheme;
import de.cayu.cms.core.setting.control.SiteJson;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The choices of the design are written in several places: design-system/design-choices.json (read by the admin and the palette script), the enums of core,
 * the CSS of the themes and the palettes. A name changed in one place only would break the website silently (a menu without its layout, a background
 * without its colours) — here it fails before it is shipped.
 */
class DesignChoicesTest {

    private static final Path DESIGN_SYSTEM = Path.of("../design-system");
    private static final Path THEMES = Path.of("../themes");
    private static final String VALUES = "values";
    private static final String CLASS = "class";
    /** Each field of design-choices.json and the enum core reads it into. */
    private static final Map<String, Class<? extends DesignChoice>> ENUMS = Map.of(
            SiteJson.SCHEME, Scheme.class,
            SiteJson.CORNERS, Corners.class,
            SiteJson.FONT, Font.class,
            SiteJson.NAV, Nav.class,
            SiteJson.BACKGROUND, Background.class,
            SiteJson.PORTRAITS, Portraits.class,
            SiteJson.FOOTER, Footer.class,
            SiteJson.WIDTH, Width.class,
            SiteJson.HEADER_TONE, HeaderTone.class);

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void everyEnumHasTheValuesOfTheSharedFile() throws IOException {
        final JsonNode choices = this.choices();
        final List<String> fields = new ArrayList<>();
        choices.propertyNames().iterator().forEachRemaining(fields::add);
        fields.remove("$comment");
        assertThat(fields).as("choices in design-choices.json").containsExactlyInAnyOrderElementsOf(ENUMS.keySet());
        ENUMS.forEach((field, type) -> {
            final List<String> keys = Arrays.stream(type.getEnumConstants()).map(DesignChoice::key).toList();
            assertThat(keys).as("%s: %s against design-choices.json (same order: the admin shows it)", field, type.getSimpleName())
                    .containsExactlyElementsOf(this.values(choices, field));
        });
    }

    @Test
    void theDefaultIsTheFirstValue() throws IOException {
        final JsonNode choices = this.choices();
        final DesignDto design = DesignDto.DEFAULT;
        final Map<String, DesignChoice> defaults = Map.of(SiteJson.SCHEME, design.scheme(), SiteJson.CORNERS, design.corners(), SiteJson.FONT, design.font(),
                SiteJson.NAV, design.nav(), SiteJson.BACKGROUND, design.background(), SiteJson.PORTRAITS, design.portraits(), SiteJson.FOOTER, design.footer(),
                SiteJson.WIDTH, design.width(), SiteJson.HEADER_TONE, design.headerTone());
        defaults.forEach((field, choice) -> assertThat(choice.key()).as("default of %s", field).isEqualTo(this.values(choices, field).getFirst()));
    }

    @Test
    void theClassesOfBodyAreTheSame() throws IOException {
        final JsonNode choices = this.choices();
        assertThat(choices.path(SiteJson.NAV).path(CLASS).asString()).isEqualTo(Nav.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.BACKGROUND).path(CLASS).asString()).isEqualTo(Background.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.PORTRAITS).path(CLASS).asString()).isEqualTo(Portraits.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.WIDTH).path(CLASS).asString()).isEqualTo(Width.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.HEADER_TONE).path(CLASS).asString()).isEqualTo(HeaderTone.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.CORNERS).path(CLASS).asString()).isEqualTo(Corners.CLASS_PREFIX);
        assertThat(choices.path(SiteJson.FONT).path(CLASS).asString()).isEqualTo(Font.CLASS_PREFIX);
        // a class in the file that core does not set would be styled for nothing
        for (final String field : List.of(SiteJson.SCHEME, SiteJson.FOOTER)) {
            assertThat(choices.path(field).has(CLASS)).as("%s has no class on the website", field).isFalse();
        }
    }

    /** Every palette file exists for every scheme and has the surfaces of every background but the default (that is the palette itself). */
    @Test
    void everyPaletteHasEverySchemeAndBackground() throws IOException {
        final List<String> backgrounds = this.values(this.choices(), SiteJson.BACKGROUND);
        final List<String> others = backgrounds.subList(1, backgrounds.size());
        final Path colors = DESIGN_SYSTEM.resolve("css/colors");
        final JsonNode check = this.objectMapper.readTree(colors.resolve("check.json").toFile());
        assertThat(this.texts(check.path("backgrounds"))).as("backgrounds in check.json (own colours)").containsExactlyElementsOf(others);
        for (final JsonNode color : this.objectMapper.readTree(colors.resolve("index.json").toFile())) {
            for (final Scheme scheme : Scheme.values()) {
                // the same file name SiteRenderer.designCss reads
                final String file = color.asString() + (scheme == Scheme.CALM ? "" : "-" + scheme.key()) + ".css";
                assertThat(colors.resolve(file)).as(file).exists();
                final String css = Files.readString(colors.resolve(file));
                for (final String background : others) {
                    assertThat(this.hasRule(css, Background.CLASS_PREFIX + background)).as("%s styles %s", file, background).isTrue();
                }
            }
        }
    }

    /** Every theme (with the one it builds on) styles every menu, every shape of portraits, every width and every colour of the header but the default. */
    @Test
    void everyThemeStylesEveryChoice() throws IOException {
        final JsonNode choices = this.choices();
        for (final JsonNode theme : this.objectMapper.readTree(THEMES.resolve("index.json").toFile())) {
            final String css = this.themeCss(theme.asString());
            final Map<String, String> styled = Map.of(SiteJson.NAV, Nav.CLASS_PREFIX, SiteJson.PORTRAITS, Portraits.CLASS_PREFIX, SiteJson.WIDTH, Width.CLASS_PREFIX,
                    SiteJson.HEADER_TONE, HeaderTone.CLASS_PREFIX);
            for (final Map.Entry<String, String> choice : styled.entrySet()) {
                final List<String> values = this.values(choices, choice.getKey());
                for (final String value : values.subList(1, values.size())) {
                    assertThat(this.hasRule(css, choice.getValue() + value)).as("theme %s styles %s%s", theme.asString(), choice.getValue(), value).isTrue();
                }
            }
        }
    }

    /** tokens.css has every corner and every font but the default (that is :root itself) — as classes of <html>. */
    @Test
    void theTokensStyleEveryCornerAndFont() throws IOException {
        final JsonNode choices = this.choices();
        final String tokens = Files.readString(DESIGN_SYSTEM.resolve("css/tokens.css"));
        for (final Map.Entry<String, String> choice : Map.of(SiteJson.CORNERS, Corners.CLASS_PREFIX, SiteJson.FONT, Font.CLASS_PREFIX).entrySet()) {
            final List<String> values = this.values(choices, choice.getKey());
            for (final String value : values.subList(1, values.size())) {
                assertThat(this.hasRule(tokens, choice.getValue() + value)).as("tokens.css styles %s%s", choice.getValue(), value).isTrue();
            }
        }
    }

    /** The theme's CSS and that of the theme it builds on (theme.json "base"). */
    private String themeCss(final String theme) throws IOException {
        final String own = Files.readString(THEMES.resolve(theme).resolve("theme.css"));
        final JsonNode base = this.objectMapper.readTree(THEMES.resolve(theme).resolve("theme.json").toFile()).path("base");
        return base.isString() ? this.themeCss(base.asString()) + own : own;
    }

    /** A selector with exactly this class: ".cayu-nav-side" ✓ in ".cayu-nav-side .cayu-header", ✗ in ".cayu-nav-sidebar". */
    private boolean hasRule(final String css, final String cssClass) {
        return Pattern.compile(Pattern.quote("." + cssClass) + "(?![a-zA-Z0-9_-])").matcher(css).find();
    }

    private JsonNode choices() throws IOException {
        return this.objectMapper.readTree(DESIGN_SYSTEM.resolve("design-choices.json").toFile());
    }

    private List<String> values(final JsonNode choices, final String field) {
        return this.texts(choices.path(field).path(VALUES));
    }

    private List<String> texts(final JsonNode array) {
        final List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asString()));
        return texts;
    }
}
