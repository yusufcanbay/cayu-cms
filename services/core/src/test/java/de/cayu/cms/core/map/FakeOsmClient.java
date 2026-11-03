package de.cayu.cms.core.map;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;
import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.test.Mock;

import de.cayu.cms.core.map.control.Coordinates;
import de.cayu.cms.core.map.control.OsmClient;

/**
 * Stands in for OpenStreetMap in every test — no test ever talks to an outside server. Knows one address; "Offline"
 * behaves like an unreachable server. Tiles are plain green squares.
 */
@Mock
@ApplicationScoped
public class FakeOsmClient extends OsmClient {

    public static final Coordinates BERLIN = new Coordinates(52.5200, 13.4050);
    public static final AtomicInteger TILES = new AtomicInteger();

    @Override
    public Optional<Coordinates> geocode(final String address, final String language) throws IOException {
        if (address.contains("Offline")) {
            throw new IOException("unreachable");
        }
        return address.contains("Musterstadt") ? Optional.of(BERLIN) : Optional.empty();
    }

    @Override
    public byte[] tile(final int zoom, final int column, final int row) {
        TILES.incrementAndGet();
        return greenTile();
    }

    public static byte[] greenTile() {
        final BufferedImage tile = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = tile.createGraphics();
        graphics.setColor(new Color(0x80, 0xC0, 0x80));
        graphics.fillRect(0, 0, 256, 256);
        graphics.dispose();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(tile, "png", out);
            return out.toByteArray();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
