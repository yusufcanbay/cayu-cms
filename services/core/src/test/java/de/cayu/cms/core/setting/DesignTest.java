package de.cayu.cms.core.setting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.address.TestAddresses;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class DesignTest {

    private static final String DESIGN = "/api/admin/settings/design";

    @Inject
    SiteConfig siteConfig;

    @Inject
    MediaConfig mediaConfig;

    /** Bytes of a PNG kept: the signature (8) and half of the header chunk — too little to read its size. */
    private static final int PNG_CUT_IN_HEADER = 16;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @AfterEach
    void resetDesign() {
        TestSettings.put("design", "{}");
    }

    @Test
    void ownColourIsCheckedAndReachesTheWebsite() throws IOException {
        // a palette like the admin computes it (here: the checked preset "teal" in both variants)
        final Map<String, Map<String, String>> palettes = Map.of("calm", this.palette("teal.css"), "vivid", this.palette("teal-vivid.css"));
        final Map<String, Object> design = new HashMap<>(Map.of("color", "custom", "scheme", "vivid", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "customColor", "#009688", "customPalettes", palettes));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200)
                .body("color", is("custom")).body("customColor", is("#009688"));
        assertThat(this.read("assets/design.css")).contains("Own colour").contains(palettes.get("vivid").get("primary"));

        // too little contrast (white text on a light primary) or a broken colour: refused
        final Map<String, String> unreadable = new HashMap<>(palettes.get("calm"));
        unreadable.put("primary", "#eeeeee");
        design.put("customPalettes", Map.of("calm", unreadable, "vivid", palettes.get("vivid")));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.lowContrast"));
        final Map<String, String> broken = new HashMap<>(palettes.get("calm"));
        broken.put("surface", "red; } body { display: none");
        design.put("customPalettes", Map.of("calm", broken, "vivid", palettes.get("vivid")));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.invalidColor"));
    }

    @Test
    void ownColourBringsItsHighContrastPaletteForVisitorsWhoAskForIt() throws IOException {
        final Map<String, String> calm = this.palette("teal.css");
        final Map<String, String> calmHigh = this.palette("teal.css", true);
        final Map<String, Object> design = new HashMap<>(Map.of("color", "custom", "scheme", "calm", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "customColor", "#009688",
                "customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"), "calmHigh", calmHigh,
                        "vividHigh", this.palette("teal-vivid.css", true))));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200);
        final String css = this.read("assets/design.css");
        final int media = css.indexOf("@media (prefers-contrast: more)");
        assertThat(media).isPositive();
        assertThat(css.substring(0, media)).contains("--md-sys-color-primary: " + calm.get("primary") + ";");
        assertThat(css.substring(media)).contains("--md-sys-color-primary: " + calmHigh.get("primary") + ";");

        // high contrast needs 7:1 for every pair — the standard palette (4.5:1) is not enough there
        design.put("customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"), "calmHigh", calm));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.lowContrast"));

        // saved before high contrast existed: still fine, only without the high contrast block
        design.put("customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css")));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200);
        assertThat(this.read("assets/design.css")).doesNotContain("prefers-contrast");
    }

    @Test
    void brandMoodShowsTheColourItselfOnTiles() throws IOException {
        this.save(Map.of("color", "green", "scheme", "brand", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200).body("scheme", is("brand"));
        // M3 Fidelity: the primary container is the chosen colour (#4caf50) itself
        assertThat(this.read("assets/design.css")).contains("palette \"green\", brand (M3 Fidelity)")
                .contains("--md-sys-color-primary-container: #4caf50;");
    }

    @Test
    void ownColourSavedBeforeTheBrandMoodShowsCalmThere() throws IOException {
        final Map<String, String> calm = this.palette("teal.css");
        final Map<String, Object> design = new HashMap<>(Map.of("color", "custom", "scheme", "brand", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "customColor", "#009688",
                "customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"))));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200);
        assertThat(this.read("assets/design.css")).contains("--md-sys-color-primary: " + calm.get("primary") + ";");

        // with its brand palette it shows that one
        final Map<String, String> brand = this.palette("teal-brand.css");
        design.put("customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"), "brand", brand));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200);
        assertThat(this.read("assets/design.css")).contains("--md-sys-color-primary-container: " + brand.get("primaryContainer") + ";");
    }

    @Test
    void fontPairsGiveHeadingsTheirOwnFontAndTheFilesComeAlong() throws IOException {
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "source", "nav", "top", "showName", true))
                .then().statusCode(200).body("font", is("source"));
        // a class of <html>: the typescale tokens on :root are made from the typeface tokens
        assertThat(this.read("404.html")).contains("<html lang=\"de\" class=\"cayu-corners-rounded cayu-font-source\">");
        assertThat(this.read("assets/design-system/css/tokens.css")).contains("--md-ref-typeface-brand: 'Source Serif 4'");
        // every font file and licence is on the website — the browser loads only the one in use
        assertThat(this.read("assets/design-system/css/tokens.css")).contains("font-family: 'Source Serif 4';");
        for (final String file : List.of("source-serif-4-latin-wght-normal.woff2", "source-sans-3-latin-ext-wght-normal.woff2",
                "barlow-latin-700-normal.woff2", "OFL-inter.txt")) {
            assertThat(Files.exists(this.siteConfig.dir().resolve("current/assets/design-system/fonts/" + file))).as(file).isTrue();
        }
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "comic", "nav", "top", "showName", true))
                .then().statusCode(400);
    }

    @Test
    void portraitShapeIsAClassOfThePagesOnlyWhenChosen() throws IOException {
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "portraits", "square"))
                .then().statusCode(200).body("portraits", is("square"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-tinted cayu-portraits-square\">");
        assertThat(this.read("assets/theme.css")).contains(".cayu-portraits-square .cayu-team__image { border-radius: 0; }");
        // without a choice: the shape of the theme, no class
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200).body("portraits", is("theme"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-tinted\">");
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "portraits", "oval"))
                .then().statusCode(400);
    }

    @Test
    void widthIsAClassOfThePagesOnlyWhenWider() throws IOException {
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "width", "wider"))
                .then().statusCode(200).body("width", is("wider"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-tinted cayu-width-wider\">");
        assertThat(this.read("assets/theme.css")).contains(".cayu-width-wider {", "--cayu-page-width: 120rem;");
        // without a choice: as before, no class
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200).body("width", is("normal"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-tinted\">");
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "width", "huge"))
                .then().statusCode(400);
    }

    @Test
    void colourOfTheHeaderIsAClassOfThePagesOnlyWhenChosen() throws IOException {
        final Map<String, Object> design = new HashMap<>(Map.of("color", "amber", "scheme", "vivid", "corners", "rounded", "font", "roboto", "nav", "top",
                "showName", true, "background", "white", "headerTone", "primary"));
        this.save(design).then().statusCode(200).body("headerTone", is("primary"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-white cayu-header-tone-primary\">");
        // "brand" shows the chosen colour itself: the header too — only the one in the main colour
        design.put("scheme", "brand");
        this.save(design).then().statusCode(200);
        assertThat(this.read("404.html")).contains("cayu-header-tone-primary cayu-header-tone-brand\">");
        design.put("headerTone", "dark");
        this.save(design).then().statusCode(200);
        assertThat(this.read("404.html")).contains("cayu-header-tone-dark\">");
        // without a choice: as the theme draws it, no class
        design.remove("headerTone");
        this.save(design).then().statusCode(200).body("headerTone", is("theme"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-white\">");
        design.put("headerTone", "pink");
        this.save(design).then().statusCode(400);
    }

    @Test
    void headerStaysAtTheTopAndFooterShowsColumnsWithWhatThePagesSay() throws IOException {
        // the main address and a page with opening hours: the footer shows them — nothing typed twice
        final TestAddresses address = TestAddresses.main(Map.of("name", "Praxis Muster", "street", "Fußzeilenweg 1", "postalCode", "12345",
                "city", "Fußzeilenstadt", "phone", "030 123456"));
        final Map<String, Object> contact = Map.of("type", "contact-box", "id", "c1", "data", Map.of());
        final Map<String, Object> hours = Map.of("type", "opening-hours", "id", "h1", "data", Map.of("days",
                List.of(Map.of("day", "mon", "from", "08:00", "to", "12:00"))));
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "aa-fusszeile", "title", "Fußzeile")),
                        "content", Map.of("blocks", List.of(contact, hours))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        try {
            given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);
            final Map<String, Object> site = given().when().get("/api/admin/settings/site").then().extract().as(Map.class);
            final Map<String, Object> withText = new HashMap<>(site);
            withText.put("footerText", Map.of("de", "Ihre Praxis\nmitten in der Stadt"));
            given().contentType(ContentType.JSON).body(withText).when().put("/api/admin/settings/site").then().statusCode(200)
                    .body("footerText.de", is("Ihre Praxis\nmitten in der Stadt"));
            // the settings page saves without it: the text stays
            final Map<String, Object> withoutText = new HashMap<>(site);
            withoutText.remove("footerText");
            given().contentType(ContentType.JSON).body(withoutText).when().put("/api/admin/settings/site").then().statusCode(200)
                    .body("footerText.de", is("Ihre Praxis\nmitten in der Stadt"));

            this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true,
                    "stickyHeader", true, "contactBar", true, "footer", "columns")).then().statusCode(200).body("stickyHeader", is(true))
                    .body("contactBar", is(true)).body("footer", is("columns"));
            final String page = this.read("404.html");
            assertThat(page).contains("cayu-header-sticky\">").contains("<footer class=\"cayu-footer cayu-footer--columns\">")
                    .contains("Ihre Praxis\nmitten in der Stadt").contains(">Kontakt</h2>").contains("Fußzeilenweg 1")
                    .contains("12345 Fußzeilenstadt").contains("href=\"tel:+4930123456\"").contains(">Öffnungszeiten</h2>")
                    .contains("<time datetime=\"08:00\">08:00</time>–<time datetime=\"12:00\">12:00</time>");
            assertThat(this.read("assets/theme.css")).contains(".cayu-header-sticky:not(.cayu-nav-side) .cayu-header {");
            // the contact bar (ticket #24): the phone of the main address, no mail (it has none), the page with the opening hours
            final String bar = page.substring(page.indexOf("<div class=\"cayu-contact-bar\">"), page.indexOf("cayu-header__inner"));
            assertThat(bar).contains("href=\"tel:+4930123456\">030 123456</a>").contains("href=\"/aa-fusszeile/\">Öffnungszeiten</a>").doesNotContain("mailto:");

            // simple again: only the links
            this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                    .then().statusCode(200).body("stickyHeader", is(false)).body("contactBar", is(false)).body("footer", is("simple"));
            assertThat(this.read("404.html")).doesNotContain("cayu-header-sticky").doesNotContain("Fußzeilenweg 1").doesNotContain("cayu-contact-bar\"");
            this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "footer", "big"))
                    .then().statusCode(400);
        } finally {
            given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
            address.restore();
        }
    }

    @Test
    void backgroundIsAClassOfThePagesWithItsSurfacesInThePalette() throws IOException {
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "background", "white"))
                .then().statusCode(200).body("background", is("white"));
        assertThat(this.read("404.html")).contains("<body class=\"cayu-body cayu-nav-top cayu-surface-white\">");
        assertThat(this.read("assets/design.css")).contains(".cayu-surface-white {\n    --md-sys-color-surface: #ffffff;")
                .contains(".cayu-surface-colored {");
        this.save(Map.of("color", "green", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true, "background", "dark"))
                .then().statusCode(400);
    }

    @Test
    void accentColourComesWithThePalettesTheAdminComputed() throws IOException {
        // like the admin computes them for green with an orange accent (here: the checked teal palettes stand in)
        final Map<String, String> calm = this.palette("teal.css");
        final Map<String, Object> design = new HashMap<>(Map.of("color", "green", "scheme", "calm", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "accentColor", "#FF9800",
                "customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"))));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200)
                .body("accentColor", is("#ff9800")).body("color", is("green"));
        assertThat(this.read("assets/design.css")).contains("Own colour").contains("--md-sys-color-tertiary-container: "
                + calm.get("tertiaryContainer") + ";");

        // an accent colour without its palettes: refused
        design.remove("customPalettes");
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.invalidColor"));

        // the surfaces of a background are checked together with their palette
        final Map<String, String> dark = new HashMap<>();
        for (final String role : List.of("surface", "surfaceDim", "surfaceBright", "surfaceContainerLowest", "surfaceContainerLow",
                "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest")) {
            dark.put(role, "#333333");
        }
        design.put("customPalettes", Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"), "calm-white", dark));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.lowContrast"));
    }

    @Test
    void ownColourOnAWhiteOrColouredBackgroundBringsItsSurfaces() throws IOException {
        final Map<String, String> calm = this.palette("teal.css");
        final Map<String, String> white = this.surfaces("teal.css", "white");
        final Map<String, String> colored = this.surfaces("teal.css", "colored");
        final Map<String, Object> palettes = new HashMap<>(Map.of("calm", calm, "vivid", this.palette("teal-vivid.css"),
                "calm-white", white, "calm-colored", colored));
        final Map<String, Object> design = new HashMap<>(Map.of("color", "custom", "scheme", "calm", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "background", "white", "customColor", "#009688",
                "customPalettes", palettes));
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200).body("background", is("white"));
        assertThat(this.read("assets/design.css")).contains("Own colour")
                .contains(".cayu-surface-white {").contains("--md-sys-color-surface-container: " + white.get("surfaceContainer") + ";")
                .contains("--md-sys-color-surface-container: " + colored.get("surfaceContainer") + ";");

        // a surface that is no colour: refused
        final Map<String, String> broken = new HashMap<>(white);
        broken.put("surface", "white; } body { display: none");
        palettes.put("calm-white", broken);
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(400).body("code", is("design.invalidColor"));
    }

    /** The surfaces of one background ({@code .cayu-surface-white}) in a generated palette file. */
    private Map<String, String> surfaces(final String file, final String background) throws IOException {
        final String whole = new String(Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("site-assets/design-system/css/colors/" + file).readAllBytes(), StandardCharsets.UTF_8);
        final int start = whole.indexOf(".cayu-surface-" + background + " {");
        final String css = whole.substring(start, whole.indexOf('}', start));
        final Map<String, String> roles = new HashMap<>();
        final Matcher matcher = Pattern.compile("--md-sys-color-([a-z-]+): (#[0-9a-f]{6});").matcher(css);
        while (matcher.find()) {
            roles.put(Pattern.compile("-([a-z])").matcher(matcher.group(1)).replaceAll(match -> match.group(1).toUpperCase()), matcher.group(2));
        }
        return roles;
    }

    @Test
    void designWithoutOwnColourIsSavedAsTheAdminSendsIt() {
        // a fresh installation: the admin sends every field, also "customPalettes": null — not a broken palette
        final Map<String, Object> design = new HashMap<>(Map.of("color", "blue", "scheme", "calm", "corners", "rounded",
                "font", "roboto", "nav", "top", "showName", true, "background", "tinted"));
        design.put("customColor", null);
        design.put("customPalettes", null);
        design.put("accentColor", null);
        design.put("logoId", null);
        given().contentType(ContentType.JSON).body(design).when().put(DESIGN).then().statusCode(200).body("color", is("blue"));
    }

    @Test
    void presetPalettesComeWithHighContrast() throws IOException {
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200);
        assertThat(this.read("assets/design.css")).contains("@media (prefers-contrast: more)")
                .contains("--md-sys-color-primary: " + this.palette("teal.css", true).get("primary") + ";");
    }

    /** Roles of a generated palette file, e.g. {"primary": "#…"} — the standard part, not the high contrast one. */
    private Map<String, String> palette(final String file) throws IOException {
        return this.palette(file, false);
    }

    /** Roles of a generated palette file (its :root block); high = the one for prefers-contrast: more. */
    private Map<String, String> palette(final String file, final boolean high) throws IOException {
        final String whole = new String(Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("site-assets/design-system/css/colors/" + file).readAllBytes(), StandardCharsets.UTF_8);
        // only the :root block — the file also has the surfaces of the other backgrounds
        final int split = whole.indexOf("@media (prefers-contrast: more)");
        final String part = high ? whole.substring(split) : whole.substring(0, split);
        final int root = part.indexOf(":root {");
        final String css = part.substring(root, part.indexOf('}', root));
        final Map<String, String> roles = new HashMap<>();
        final Matcher matcher = Pattern.compile("--md-sys-color-([a-z-]+): (#[0-9a-f]{6});").matcher(css);
        while (matcher.find()) {
            roles.put(Pattern.compile("-([a-z])").matcher(matcher.group(1)).replaceAll(match -> match.group(1).toUpperCase()), matcher.group(2));
        }
        return roles;
    }

    @Test
    void missingOrBrokenValuesFallBackOneByOne() throws IOException {
        TestSettings.put("design", "{}");
        given().when().get(DESIGN).then().statusCode(200)
                .body("color", is("blue")).body("nav", is("top")).body("showName", is(true));

        TestSettings.put("design", "{\"color\": \"green\", \"nav\": \"<script>\", \"logoId\": \"kaputt\"}");
        given().when().get(DESIGN).then().statusCode(200)
                .body("color", is("green")).body("nav", is("top")).body("corners", is("rounded"));
        given().when().post("/api/admin/site/generate").then().statusCode(204);
        assertThat(this.read("assets/design.css")).contains("palette \"green\"");
    }

    @Test
    void paletteCornersFontAndNavigationReachTheWebsite() throws IOException {
        this.save(Map.of("color", "teal", "corners", "square", "font", "system", "nav", "side", "showName", true))
                .then().statusCode(200).body("color", is("teal"));

        final String css = this.read("assets/design.css");
        assertThat(css).contains("palette \"teal\"").contains("--md-sys-color-primary:")
                // corners and font are classes of <html> with their CSS in tokens.css, not written into the design
                .doesNotContain("--md-sys-shape-corner").doesNotContain("--md-ref-typeface");
        final String html = this.read("404.html");
        assertThat(html).contains("<html lang=\"de\" class=\"cayu-corners-square cayu-font-system\">");
        assertThat(html).contains("<body class=\"cayu-body cayu-nav-side cayu-surface-tinted\">");
        assertThat(html).contains("href=\"/assets/design.css?v=");
    }

    @Test
    void stylesheetsComeUnderANewAddressWhenTheDesignChanges() throws IOException {
        this.save(Map.of("color", "blue", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200);
        final String blue = this.stylesheetVersion();
        this.save(Map.of("color", "red", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(200);

        // browsers keep /assets/ for a week — a new design must not wait for that
        assertThat(this.stylesheetVersion()).isNotEqualTo(blue).matches("[0-9a-f]{12}");
        assertThat(this.read("404.html")).contains("theme.css?v=" + this.stylesheetVersion() + "\"");
    }

    private String stylesheetVersion() throws IOException {
        final Matcher version = Pattern.compile("design\\.css\\?v=([0-9a-f]+)\"")
                .matcher(this.read("404.html"));
        assertThat(version.find()).isTrue();
        return version.group(1);
    }

    @Test
    void logoIsShownWithOrWithoutName() throws IOException {
        final String logoId = given().multiPart("file", "logo.png", TestImages.png(TestImages.redBlue(600, 200)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");

        this.save(Map.of("color", "blue", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", logoId, "showName", false))
                .then().statusCode(200);
        String html = this.read("404.html");
        assertThat(html).contains("<img class=\"cayu-header__logo\" src=\"/media/" + logoId + "/logo-480.jpg\" alt=\"Praxis Muster\"");
        assertThat(html).doesNotContain("cayu-header__name");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/media/" + logoId + "/logo-480.jpg")).exists();

        this.save(Map.of("color", "blue", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", logoId, "showName", true))
                .then().statusCode(200);
        html = this.read("404.html");
        assertThat(html).contains("alt=\"\"").contains("<span class=\"cayu-header__name\">Praxis Muster</span>");
    }

    @Test
    void websiteGetsIconsFromTheLogoElseFromTheName() throws IOException {
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true)).then().statusCode(200);
        // without a logo: the letter in the SVG, linked on every page
        assertThat(this.read("favicon.svg")).contains(">P</text>").contains("fill=\"" + this.palette("teal.css").get("primary") + "\"");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/favicon.ico")).isNotEmptyFile();
        assertThat(this.read("404.html")).contains("<link rel=\"icon\" href=\"/favicon.ico\" sizes=\"32x32\">")
                .contains("<link rel=\"icon\" href=\"/favicon.svg\" type=\"image/svg+xml\">")
                .contains("<link rel=\"apple-touch-icon\" href=\"/apple-touch-icon.png\">");

        final String logoId = given().multiPart("file", "logo.png", TestImages.png(TestImages.redBlue(600, 200)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", logoId, "showName", true))
                .then().statusCode(200);
        // with a logo: no letter — the SVG of before is gone with the old release
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/favicon.svg")).doesNotExist();
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/apple-touch-icon.png")).isNotEmptyFile();
        assertThat(this.read("404.html")).contains("href=\"/favicon.ico\"").doesNotContain("favicon.svg");
    }

    @Test
    void unreadableOrMissingLogoFileStillPublishesWithIconsFromTheName() throws IOException {
        final String logoId = given().multiPart("file", "logo.png", TestImages.png(TestImages.redBlue(600, 200)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        // the version the icons are made from: broken, then gone
        final Path version = this.mediaConfig.dir().toAbsolutePath().resolve(logoId + "-480");
        Files.write(version, "no picture".getBytes(StandardCharsets.UTF_8));
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", logoId, "showName", true))
                .then().statusCode(200);
        assertThat(this.read("favicon.svg")).contains(">P</text>");

        // a PNG cut off inside its header: the reader fails instead of saying "no picture"
        Files.write(version, Arrays.copyOf(TestImages.png(TestImages.redBlue(600, 200)), PNG_CUT_IN_HEADER));
        given().when().post("/api/admin/site/generate").then().statusCode(204);
        assertThat(this.read("favicon.svg")).contains(">P</text>");

        Files.delete(version);
        given().when().post("/api/admin/site/generate").then().statusCode(204);
        assertThat(this.read("favicon.svg")).contains(">P</text>");
    }

    @Test
    void drawingAsLogoIsShownItselfAndIsTheSvgIcon() throws IOException {
        final String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 300 100\"><rect width=\"300\" height=\"100\" fill=\"#123456\"/></svg>";
        final String logoId = given().multiPart("file", "logo.svg", svg.getBytes(StandardCharsets.UTF_8))
                .multiPart("raster", "logo.png", TestImages.png(TestImages.redBlue(480, 160)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", logoId, "showName", true))
                .then().statusCode(200);

        // the drawing itself in the header, sharp at any size — its PNG version is not on the website
        assertThat(this.read("404.html")).contains("src=\"/media/" + logoId + "/logo.svg\"").contains("width=\"300\" height=\"100\"")
                .contains("href=\"/favicon.svg\"");
        assertThat(this.read("media/" + logoId + "/logo.svg")).contains("fill=\"#123456\"");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/media/" + logoId + "/logo-480.svg")).doesNotExist();
        assertThat(this.read("favicon.svg")).contains("fill=\"#123456\"");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/favicon.ico")).isNotEmptyFile();

        // without the browser's picture (imported, or it could not draw): still the drawing as SVG icon, the others from the name
        final String bareId = given().multiPart("file", "bare.svg", svg.getBytes(StandardCharsets.UTF_8))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        this.save(Map.of("color", "teal", "corners", "rounded", "font", "roboto", "nav", "top", "logoId", bareId, "showName", true))
                .then().statusCode(200);
        assertThat(this.read("favicon.svg")).contains("fill=\"#123456\"");
        assertThat(this.siteConfig.dir().toAbsolutePath().resolve("current/apple-touch-icon.png")).isNotEmptyFile();
    }

    @Test
    void invalidDesignIsRefused() {
        this.save(Map.of("color", "neon", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(400).body("code", is("design.unknownColor"));
        this.save(Map.of("color", "blue", "corners", "wavy", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(400);
        this.save(Map.of("color", "../../x", "corners", "rounded", "font", "roboto", "nav", "top", "showName", true))
                .then().statusCode(400);
        final String pdfId = given().multiPart("file", "info.pdf", "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.ISO_8859_1))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        final Map<String, Object> withPdf = new HashMap<>(Map.of("color", "blue", "corners", "rounded", "font", "roboto",
                "nav", "top", "showName", true));
        withPdf.put("logoId", pdfId);
        this.save(withPdf).then().statusCode(400).body("code", is("design.logoNotAnImage"));
    }

    @Test
    void themeBuildsOnKlarAndBringsOnlyItsOwnStyles() throws IOException {
        given().when().get(DESIGN + "/themes").then().statusCode(200).body("", contains("klar", "sanft", "solide", "elegant", "frisch", "klassisch", "minimal", "freundlich", "amtlich"));
        final Map<String, Object> design = new HashMap<>(Map.of("color", "teal", "corners", "rounded", "font", "roboto",
                "nav", "top", "showName", true));
        design.put("theme", "solide");
        this.save(design).then().statusCode(200).body("theme", is("solide"));

        // the stylesheet of klar, then what solide changes; the pages use klar's templates
        final String css = this.read("assets/theme.css");
        assertThat(css).contains("Theme \"Klar\"").contains("Theme \"Solide\"");
        assertThat(css.indexOf("Theme \"Klar\"")).isLessThan(css.indexOf("Theme \"Solide\""));
        assertThat(this.read("404.html")).contains("<header class=\"cayu-header\">");
        given().when().get("/api/admin/preview/assets/theme.css").then().statusCode(200)
                .body(containsString("Theme \"Solide\""));

        // without a theme in the request: the default one
        design.remove("theme");
        this.save(design).then().statusCode(200).body("theme", is("klar"));
    }

    @Test
    void unknownThemesAreRefused() {
        final Map<String, Object> design = new HashMap<>(Map.of("color", "blue", "corners", "rounded", "font", "roboto",
                "nav", "top", "showName", true));
        design.put("theme", "gibt-es-nicht");
        this.save(design).then().statusCode(400).body("code", is("design.unknownTheme"));
        design.put("theme", "../klar");
        this.save(design).then().statusCode(400);
    }

    @Test
    void paletteKeysAreListed() {
        // the preset colours of design-system/js/sitePalette.js (SITE_COLORS), violet first and slate last
        final int presetColors = 17;
        final int last = presetColors - 1;
        given().when().get(DESIGN + "/colors").then().statusCode(200)
                .body("size()", is(presetColors)).body("[0]", is("violet")).body("[" + last + "]", is("slate"));
    }

    @Test
    void previewServesTheDesignToo() {
        this.save(Map.of("color", "red", "corners", "soft", "font", "roboto", "nav", "centered", "showName", true))
                .then().statusCode(200);
        given().when().get("/api/admin/preview/assets/design.css")
                .then().statusCode(200).contentType(containsString("text/css")).body(containsString("palette \"red\""));
    }

    private io.restassured.response.Response save(final Map<String, Object> design) {
        return given().contentType(ContentType.JSON).body(design).when().put(DESIGN);
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + file));
    }
}
