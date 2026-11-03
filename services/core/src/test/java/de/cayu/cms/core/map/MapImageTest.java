package de.cayu.cms.core.map;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.map.control.Coordinates;
import de.cayu.cms.core.map.control.MapImage;

import static org.assertj.core.api.Assertions.assertThat;

class MapImageTest {

    @Test
    void fewTilesAreStitchedAndTheMarkerPointsAtThePlace() throws IOException {
        final Set<String> loaded = new HashSet<>();
        final byte[] png = MapImage.render(new Coordinates(52.5200, 13.4050), (zoom, column, row) -> {
            loaded.add(zoom + "/" + column + "/" + row);
            return FakeOsmClient.greenTile();
        });

        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(MapImage.WIDTH);
        assertThat(image.getHeight()).isEqualTo(MapImage.HEIGHT);
        // 960 × 540 pixels need at most 5 × 4 tiles — far from bulk downloading
        assertThat(loaded).hasSizeBetween(12, 20).allMatch(tile -> tile.startsWith("16/"));
        // marker head above the place, map around it
        assertThat(this.isRed(image.getRGB(MapImage.WIDTH / 2 - 10, MapImage.HEIGHT / 2 - 36))).isTrue();
        assertThat(this.isRed(image.getRGB(20, 20))).isFalse();
    }

    @Test
    void placesNearTheEdgeOfTheWorldStillWork() throws IOException {
        final byte[] png = MapImage.render(new Coordinates(84.9, 179.99), (zoom, column, row) -> {
            assertThat(column).isBetween(0, (1 << zoom) - 1);
            assertThat(row).isBetween(0, (1 << zoom) - 1);
            return FakeOsmClient.greenTile();
        });
        assertThat(ImageIO.read(new ByteArrayInputStream(png)).getWidth()).isEqualTo(MapImage.WIDTH);
    }

    private boolean isRed(final int rgb) {
        final Color color = new Color(rgb);
        return color.getRed() > 150 && color.getGreen() < 80 && color.getBlue() < 80;
    }
}
