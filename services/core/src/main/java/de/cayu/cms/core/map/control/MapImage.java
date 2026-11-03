package de.cayu.cms.core.map.control;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/**
 * Builds a map picture from OpenStreetMap tiles (Web Mercator, 256-pixel tiles) with a marker in the middle.
 */
public final class MapImage {

    public static final int WIDTH = 960;
    public static final int HEIGHT = 540;
    public static final int ZOOM = 16;
    private static final int TILE = 256;
    // the marker is part of the generated picture, not of the website's design — fixed colours are fine here
    private static final Color MARKER = new Color(0xB3, 0x26, 0x1E);
    private static final Color OUTSIDE = new Color(0xE0, 0xE0, 0xE0);

    /** Loads one tile (PNG bytes). */
    @FunctionalInterface
    public interface Tiles {
        byte[] load(int zoom, int column, int row) throws IOException;
    }

    private MapImage() {
    }

    /** PNG of {@value #WIDTH} × {@value #HEIGHT} pixels, centred on the place. */
    public static byte[] render(final Coordinates place, final Tiles tiles) throws IOException {
        final double worldSize = TILE * Math.pow(2, ZOOM);
        final double centerX = (place.lon() + 180) / 360 * worldSize;
        final double latRad = Math.toRadians(place.lat());
        final double centerY = (1 - Math.log(Math.tan(latRad) + 1 / Math.cos(latRad)) / Math.PI) / 2 * worldSize;
        final int left = (int) Math.round(centerX - WIDTH / 2.0);
        final int top = (int) Math.round(centerY - HEIGHT / 2.0);
        final int tileCount = 1 << ZOOM;

        final BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = image.createGraphics();
        graphics.setColor(OUTSIDE);
        graphics.fillRect(0, 0, WIDTH, HEIGHT);
        for (int tileRow = Math.floorDiv(top, TILE); tileRow <= Math.floorDiv(top + HEIGHT - 1, TILE); tileRow++) {
            if (tileRow < 0 || tileRow >= tileCount) {
                continue;
            }
            for (int tileColumn = Math.floorDiv(left, TILE); tileColumn <= Math.floorDiv(left + WIDTH - 1, TILE); tileColumn++) {
                final BufferedImage tile = ImageIO.read(new ByteArrayInputStream(tiles.load(ZOOM, Math.floorMod(tileColumn, tileCount), tileRow)));
                if (tile == null) {
                    throw new IOException("tile " + tileColumn + "/" + tileRow + " is no image");
                }
                graphics.drawImage(tile, tileColumn * TILE - left, tileRow * TILE - top, null);
            }
        }
        drawMarker(graphics, WIDTH / 2.0, HEIGHT / 2.0);
        graphics.dispose();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        }
    }

    /** A pin whose tip is on the place: round head, white border and dot. */
    private static void drawMarker(final Graphics2D graphics, final double tipX, final double tipY) {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        final double radius = 16;
        final double headY = tipY - 36;
        final Path2D pin = new Path2D.Double();
        pin.moveTo(tipX, tipY);
        pin.curveTo(tipX - 6, tipY - 14, tipX - radius, headY + 8, tipX - radius, headY);
        pin.curveTo(tipX - radius, headY - radius * 1.2, tipX + radius, headY - radius * 1.2, tipX + radius, headY);
        pin.curveTo(tipX + radius, headY + 8, tipX + 6, tipY - 14, tipX, tipY);
        pin.closePath();
        graphics.setColor(MARKER);
        graphics.fill(pin);
        graphics.setColor(Color.WHITE);
        graphics.setStroke(new BasicStroke(3f));
        graphics.draw(pin);
        graphics.fill(new Ellipse2D.Double(tipX - 6, headY - 6, 12, 12));
    }
}
