package de.cayu.cms.core.publish.control;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.media.TestImages;

import static org.assertj.core.api.Assertions.assertThat;

/** The icons of a website: from the logo, else from the name in the main colour — readable files of the right size. */
class SiteIconsTest {

    /** A logo three times as wide as high: in a square it fills the width, a third of the height. */
    private static final int WIDE_LOGO_WIDTH = 600;
    private static final int WIDE_LOGO_HEIGHT = 200;
    /** A logo exactly the size of the tab icon and one pixel smaller: neither is halved, both still fill the icon. */
    private static final int EXACT = SiteIcons.ICO_SIZE;
    /** The light primary of a palette and a dark one after it — the light one counts. */
    private static final String PALETTE = ":root { --md-sys-color-primary: #36618e; --md-sys-color-on-primary: #fefefe; }"
            + " .dark { --md-sys-color-primary: #a0cafd; }";
    /** The light primary of PALETTE. */
    private static final String LIGHT_PRIMARY = "#36618e";
    /** Bytes of the ICO before its PNG: header and one entry. */
    private static final int ICO_PNG_AT = 22;
    /** Places in the ICO: type (2, 1 = icon), count of pictures (4), width (6), height (7), length of the PNG (14), where it starts (18). */
    private static final int ICO_TYPE = 2;
    private static final int ICO_COUNT = 4;
    private static final int ICO_WIDTH = 6;
    private static final int ICO_HEIGHT = 7;
    private static final int ICO_LENGTH = 14;
    private static final int ICO_OFFSET = 18;
    /** Alpha of a see-through pixel. */
    private static final int TRANSPARENT = 0;

    @Test
    void logoBecomesTabAndHomeScreenIconWithoutSvg() throws IOException {
        final Map<String, byte[]> files = SiteIcons.fromLogo(TestImages.redBlue(WIDE_LOGO_WIDTH, WIDE_LOGO_HEIGHT));

        assertThat(files).containsOnlyKeys(SiteIcons.ICO, SiteIcons.APPLE_TOUCH);
        final BufferedImage tab = icoPicture(files.get(SiteIcons.ICO));
        assertThat(tab.getWidth()).isEqualTo(SiteIcons.ICO_SIZE);
        // wide logo: left red, right blue in the middle row, see-through above it
        final int middle = SiteIcons.ICO_SIZE / 2;
        assertThat(new Color(tab.getRGB(1, middle), true)).isEqualTo(Color.RED);
        assertThat(new Color(tab.getRGB(SiteIcons.ICO_SIZE - 2, middle), true)).isEqualTo(Color.BLUE);
        assertThat(tab.getRGB(middle, 0) >>> 24).isEqualTo(TRANSPARENT);

        final BufferedImage home = ImageIO.read(new ByteArrayInputStream(files.get(SiteIcons.APPLE_TOUCH)));
        assertThat(home.getWidth()).isEqualTo(SiteIcons.APPLE_TOUCH_SIZE);
        assertThat(home.getHeight()).isEqualTo(SiteIcons.APPLE_TOUCH_SIZE);
        // on white with space around: iOS fills see-through parts black and cuts the corners
        assertThat(new Color(home.getRGB(0, 0), true)).isEqualTo(Color.WHITE);
        assertThat(new Color(home.getRGB(SiteIcons.APPLE_TOUCH_SIZE / 2 - 1, SiteIcons.APPLE_TOUCH_SIZE / 2), true)).isEqualTo(Color.RED);
    }

    @Test
    void logoAtTheSizeOfTheIconAndOneSmallerFillsIt() {
        // halving stops at the size: a swapped >= would halve the exact one to half the icon
        final BufferedImage exact = SiteIcons.fitted(TestImages.redBlue(EXACT, EXACT), EXACT, 0, null);
        assertThat(new Color(exact.getRGB(0, 0), true)).isEqualTo(Color.RED);
        assertThat(new Color(exact.getRGB(EXACT - 1, EXACT - 1), true)).isEqualTo(Color.BLUE);
        final BufferedImage twice = SiteIcons.fitted(TestImages.redBlue(2 * EXACT, 2 * EXACT), EXACT, 0, null);
        assertThat(new Color(twice.getRGB(0, 0), true)).isEqualTo(Color.RED);
        assertThat(new Color(twice.getRGB(EXACT - 1, EXACT - 1), true)).isEqualTo(Color.BLUE);
        final BufferedImage smaller = SiteIcons.fitted(TestImages.redBlue(EXACT - 1, EXACT - 1), EXACT, 0, null);
        assertThat(new Color(smaller.getRGB(EXACT - 1, EXACT - 1), true).getAlpha()).isPositive();
    }

    @Test
    void withoutLogoTheLetterIsInTheSvgInTheLightMainColour() throws IOException {
        final Map<String, byte[]> files = SiteIcons.fromName("  praxis Muster", PALETTE);

        assertThat(files).containsOnlyKeys(SiteIcons.SVG, SiteIcons.ICO, SiteIcons.APPLE_TOUCH);
        assertThat(new String(files.get(SiteIcons.SVG), StandardCharsets.UTF_8))
                .contains("fill=\"" + LIGHT_PRIMARY + "\"").contains("fill=\"#fefefe\"").contains(">P</text>").doesNotContain("#a0cafd");
        // the tab: a circle — the main colour in the middle, see-through in the corner
        final BufferedImage tab = icoPicture(files.get(SiteIcons.ICO));
        assertThat(new Color(tab.getRGB(SiteIcons.ICO_SIZE / 2, SiteIcons.ICO_SIZE / 2))).isEqualTo(Color.decode(LIGHT_PRIMARY));
        assertThat(tab.getRGB(0, 0) >>> 24).isEqualTo(TRANSPARENT);
        // the home screen: full, iOS rounds it
        final BufferedImage home = ImageIO.read(new ByteArrayInputStream(files.get(SiteIcons.APPLE_TOUCH)));
        assertThat(new Color(home.getRGB(0, 0))).isEqualTo(Color.decode(LIGHT_PRIMARY));
    }

    @Test
    void withoutColoursInTheDesignTheBlueOfTheDesignSystem() {
        final String svg = new String(SiteIcons.fromName("Verein", "/* no palette */").get(SiteIcons.SVG), StandardCharsets.UTF_8);
        assertThat(svg).contains("fill=\"" + SiteIcons.FALLBACK_PRIMARY + "\"").contains("fill=\"" + SiteIcons.FALLBACK_ON_PRIMARY + "\"");
        // a value that is no colour is not taken
        final String broken = new String(SiteIcons.fromName("Verein", "--md-sys-color-primary: var(--x);").get(SiteIcons.SVG), StandardCharsets.UTF_8);
        assertThat(broken).contains("fill=\"" + SiteIcons.FALLBACK_PRIMARY + "\"");
    }

    @Test
    void firstLetterIsOneWholeSignInCapitals() {
        assertThat(SiteIcons.firstLetter("ünal")).isEqualTo("Ü");
        // outside the basic plane: two chars, one sign
        assertThat(SiteIcons.firstLetter("𝔸x")).isEqualTo("𝔸");
        assertThat(SiteIcons.firstLetter("   ")).isEmpty();
        assertThat(SiteIcons.firstLetter(null)).isEmpty();
    }

    @Test
    void letterCannotBreakTheSvg() {
        assertThat(SiteIcons.svg("<", "#000000", "#ffffff")).contains(">&lt;</text>").doesNotContain("><</text>");
        assertThat(SiteIcons.svg("&", "#000000", "#ffffff")).contains(">&amp;</text>");
        assertThat(SiteIcons.svg(">", "#000000", "#ffffff")).contains(">&gt;</text>");
    }

    @Test
    void icoHasOneEntryOfItsSizePointingAtThePng() {
        final byte[] png = {1, 2, 3};
        final byte[] ico = SiteIcons.ico(png);
        final ByteBuffer buffer = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(buffer.getShort(ICO_TYPE)).isEqualTo((short) 1);
        assertThat(buffer.getShort(ICO_COUNT)).isEqualTo((short) 1);
        assertThat(ico[ICO_WIDTH]).isEqualTo((byte) SiteIcons.ICO_SIZE);
        assertThat(ico[ICO_HEIGHT]).isEqualTo((byte) SiteIcons.ICO_SIZE);
        assertThat(buffer.getInt(ICO_LENGTH)).isEqualTo(png.length);
        assertThat(buffer.getInt(ICO_OFFSET)).isEqualTo(ICO_PNG_AT);
        assertThat(Arrays.copyOfRange(ico, ICO_PNG_AT, ico.length)).isEqualTo(png);
    }

    /** The PNG inside an ICO, as a picture. */
    private static BufferedImage icoPicture(final byte[] ico) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(Arrays.copyOfRange(ico, ICO_PNG_AT, ico.length)));
    }
}
