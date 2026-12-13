package de.cayu.cms.core.publish.control;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

/**
 * The icons of a website in the browser tab and on the home screen (ticket #36), made when it is published — no field of its own:
 * from the logo if there is one, else the first letter of the website's name in its main colour.
 * <p>
 * Letters are drawn only in the SVG — the browser has the fonts; the server image has none Java could use, so the PNG and ICO without a logo
 * are a plain surface in the main colour.
 */
final class SiteIcons {

    /** The files below the root of the website — browsers ask for {@code /favicon.ico} even without a link. */
    static final String ICO = "favicon.ico";
    static final String SVG = "favicon.svg";
    static final String APPLE_TOUCH = "apple-touch-icon.png";

    /** Size of the icon in the tab (pixels): 32 is sharp on high-density screens, where the tab shows 16. */
    static final int ICO_SIZE = 32;
    /** Size Apple devices ask for on the home screen (pixels) — Apple "Configuring Web Applications". */
    static final int APPLE_TOUCH_SIZE = 180;
    /** Space around the logo on the home screen, as part of the side: iOS rounds the corners and would cut a logo filling all of it. */
    private static final double APPLE_TOUCH_MARGIN = 0.1;
    /** Width of the SVG's drawing (its own units) and how large the letter is in it. */
    private static final int SVG_BOX = 64;
    private static final int SVG_LETTER_SIZE = 40;
    private static final String FILL = "\" fill=\"";

    /** Main colour when the design gives none (the blue of the design system, tokens.css). */
    static final String FALLBACK_PRIMARY = "#005bbf";
    static final String FALLBACK_ON_PRIMARY = "#ffffff";

    /** The light main colour in the palette's stylesheet (the first; the dark ones come later). "--md-sys-color-primary: #36618e;" ✓ (group 1), "--md-sys-color-primary: var(--x);" ✗ */
    private static final Pattern PRIMARY = Pattern.compile("--md-sys-color-primary:\\s*(#[0-9a-fA-F]{6})\\s*;");
    /** The colour on the main colour, the same way. "--md-sys-color-on-primary: #ffffff;" ✓ (group 1), "--md-sys-color-on-primary: white;" ✗ */
    private static final Pattern ON_PRIMARY = Pattern.compile("--md-sys-color-on-primary:\\s*(#[0-9a-fA-F]{6})\\s*;");

    /** ICO: header of 6 bytes (0, type 1 = icon, count), one entry of 16 bytes, then the picture — a PNG, which every browser reads in an ICO. */
    private static final int ICO_HEADER = 6;
    private static final int ICO_ENTRY = 16;
    private static final short ICO_TYPE_ICON = 1;
    private static final short ICO_PLANES = 1;
    private static final short ICO_BITS_PER_PIXEL = 32;

    static {
        // readers of further formats (WebP) register themselves as ImageIO plugins — the logo may be any uploaded image
        ImageIO.scanForPlugins();
    }

    private SiteIcons() {
    }

    /** The icons from the logo: in the tab with see-through space around it, on the home screen on white (iOS would fill see-through parts black). */
    static Map<String, byte[]> fromLogo(final BufferedImage logo) {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(ICO, ico(png(fitted(logo, ICO_SIZE, 0, null))));
        final int margin = (int) Math.round(APPLE_TOUCH_SIZE * APPLE_TOUCH_MARGIN);
        files.put(APPLE_TOUCH, png(fitted(logo, APPLE_TOUCH_SIZE, margin, Color.WHITE)));
        return files;
    }

    /** The icons without a logo: the letter in the SVG; in the tab a round surface, on the home screen a full one (iOS rounds it itself). */
    static Map<String, byte[]> fromName(final String siteName, final String designCss) {
        final String primary = color(designCss, PRIMARY, FALLBACK_PRIMARY);
        final String onPrimary = color(designCss, ON_PRIMARY, FALLBACK_ON_PRIMARY);
        final Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(SVG, svg(firstLetter(siteName), primary, onPrimary).getBytes(StandardCharsets.UTF_8));
        files.put(ICO, ico(png(surface(ICO_SIZE, Color.decode(primary), true))));
        files.put(APPLE_TOUCH, png(surface(APPLE_TOUCH_SIZE, Color.decode(primary), false)));
        return files;
    }

    /** The first letter of the name, large — "" for an empty name (then only the circle). Whole code points: "Ünal" → "Ü", "𝔸x" stays one sign. */
    static String firstLetter(final String siteName) {
        final String name = siteName == null ? "" : siteName.strip();
        if (name.isEmpty()) {
            return "";
        }
        return new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
    }

    /** A circle in the main colour with the letter in the middle; the letter escaped, the colours come only from the checked palette. */
    static String svg(final String letter, final String primary, final String onPrimary) {
        final int middle = SVG_BOX / 2;
        final String escaped = letter.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + SVG_BOX + " " + SVG_BOX + "\">"
                + "<circle cx=\"" + middle + "\" cy=\"" + middle + "\" r=\"" + middle + FILL + primary + "\"/>"
                + "<text x=\"50%\" y=\"50%\" dominant-baseline=\"central\" text-anchor=\"middle\" font-family=\"system-ui, sans-serif\" font-weight=\"bold\""
                + " font-size=\"" + SVG_LETTER_SIZE + FILL + onPrimary + "\">" + escaped + "</text></svg>";
    }

    /** The colour from the design's stylesheet, else the fallback. */
    private static String color(final String designCss, final Pattern pattern, final String fallback) {
        final Matcher found = pattern.matcher(designCss);
        // the hex value of the colour
        final int value = 1;
        return found.find() ? found.group(value) : fallback;
    }

    /** The picture in an ICO file: one entry, its size and the PNG after the header. A side of 256 would be written as 0 — ours are smaller. */
    static byte[] ico(final byte[] png) {
        final ByteBuffer buffer = ByteBuffer.allocate(ICO_HEADER + ICO_ENTRY + png.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort((short) 0).putShort(ICO_TYPE_ICON).putShort((short) 1);
        buffer.put((byte) ICO_SIZE).put((byte) ICO_SIZE).put((byte) 0).put((byte) 0);
        buffer.putShort(ICO_PLANES).putShort(ICO_BITS_PER_PIXEL).putInt(png.length).putInt(ICO_HEADER + ICO_ENTRY);
        buffer.put(png);
        return buffer.array();
    }

    /** The logo inside a square of {@code size}, whole and centred, {@code margin} free on every side; background see-through or {@code background}. */
    static BufferedImage fitted(final BufferedImage logo, final int size, final int margin, final Color background) {
        final int room = size - 2 * margin;
        final double scale = Math.min((double) room / logo.getWidth(), (double) room / logo.getHeight());
        final int width = Math.max(1, (int) Math.round(logo.getWidth() * scale));
        final int height = Math.max(1, (int) Math.round(logo.getHeight() * scale));
        final BufferedImage scaled = smaller(logo, width, height);
        final BufferedImage icon = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D graphics = icon.createGraphics();
        try {
            if (background != null) {
                graphics.setColor(background);
                graphics.fillRect(0, 0, size, size);
            }
            graphics.drawImage(scaled, (size - width) / 2, (size - height) / 2, null);
        } finally {
            graphics.dispose();
        }
        return icon;
    }

    /** Smaller in halving steps, then to the size — one big step would drop most pixels and leave the logo ragged. */
    private static BufferedImage smaller(final BufferedImage image, final int width, final int height) {
        BufferedImage current = image;
        while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
            current = drawn(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return drawn(current, width, height);
    }

    private static BufferedImage drawn(final BufferedImage image, final int width, final int height) {
        final BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /** A surface in one colour: round (see-through outside) or the full square. */
    static BufferedImage surface(final int size, final Color color, final boolean round) {
        final BufferedImage icon = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D graphics = icon.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(color);
            if (round) {
                graphics.fill(new Ellipse2D.Double(0, 0, size, size));
            } else {
                graphics.fillRect(0, 0, size, size);
            }
        } finally {
            graphics.dispose();
        }
        return icon;
    }

    static byte[] png(final BufferedImage image) {
        try {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (final IOException exception) {
            // written to memory: only a broken image library ends here
            throw new UncheckedIOException(exception);
        }
    }
}
