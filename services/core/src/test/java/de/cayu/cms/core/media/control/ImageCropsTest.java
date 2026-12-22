package de.cayu.cms.core.media.control;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.ImageCrops.Crop;

import static org.assertj.core.api.Assertions.assertThat;

class ImageCropsTest {

    /** Side of the test image: large enough for every zoom. */
    private static final int PHOTO_SIDE = 200;
    /** A zoom for the sections below (1.5×). */
    private static final int ZOOM = 150;
    /** Longer ago than any other section of the test. */
    private static final Duration LONG_AGO = Duration.ofHours(1);

    @TempDir
    Path dir;

    @Test
    void atMostSoManySectionsPerMediumTheOldestUnusedGo() throws IOException {
        final UUID id = UUID.randomUUID();
        Files.write(this.dir.resolve(id.toString()), TestImages.png(TestImages.redBlue(PHOTO_SIDE, PHOTO_SIDE)));
        final ImageCrops crops = new ImageCrops();
        crops.mediaConfig = () -> this.dir;
        final ImageCrops.Made first = crops.ensure(id, Crop.of(0, 0, ZOOM));
        // asked again: the same files, made once
        assertThat(crops.ensure(id, Crop.of(0, 0, ZOOM)).file()).isEqualTo(first.file());
        // clearly the one used longest ago: Linux stamps new files only every few milliseconds, all of these are made within that time
        Files.setLastModifiedTime(first.file(), FileTime.from(Instant.now().minus(LONG_AGO)));
        // moving the section around in the preview: one more each time
        for (int position = 1; position <= ImageCrops.MAX_PER_MEDIUM; position++) {
            crops.ensure(id, Crop.of(position, 0, ZOOM));
        }
        try (Stream<Path> files = Files.list(this.dir)) {
            final long sections = files.filter(path -> path.getFileName().toString().contains("-crop-")
                    && !path.getFileName().toString().endsWith(".webp")).count();
            assertThat(sections).isEqualTo(ImageCrops.MAX_PER_MEDIUM);
        }
        assertThat(first.file()).doesNotExist();
        // a section gone is made again when needed
        assertThat(crops.ensure(id, Crop.of(0, 0, ZOOM)).file()).exists();
    }

    @Test
    void sectionIsTheShorterSideSmallerByTheZoom() {
        final BufferedImage section = ImageCrops.section(TestImages.redBlue(800, 600), Crop.of(50, 50, 200));

        assertThat(section.getWidth()).isEqualTo(300);
        assertThat(section.getHeight()).isEqualTo(300);
        assertThat(ImageCrops.side(800, 600, Crop.of(50, 50, 200))).isEqualTo(300);
    }

    @Test
    void xChoosesWhichPartOfTheOverflowShows() {
        final BufferedImage left = ImageCrops.section(TestImages.redBlue(800, 600), Crop.of(0, 50, 200));
        final BufferedImage right = ImageCrops.section(TestImages.redBlue(800, 600), Crop.of(100, 50, 200));

        assertThat(new Color(left.getRGB(150, 150)).getRed()).isGreaterThan(200);
        assertThat(new Color(right.getRGB(150, 150)).getBlue()).isGreaterThan(200);
    }

    @Test
    void largeSectionsAreScaledDownToTheSide() {
        final BufferedImage section = ImageCrops.section(TestImages.redBlue(2000, 1500), Crop.of(50, 50, 100));

        assertThat(section.getWidth()).isEqualTo(ImageCrops.SIDE);
        assertThat(ImageCrops.side(2000, 1500, Crop.of(50, 50, 100))).isEqualTo(ImageCrops.SIDE);
    }

    @Test
    void valuesOutOfRangeGiveNoSection() {
        assertThat(Crop.of(101, 50, 100)).isNull();
        assertThat(Crop.of(50, -1, 100)).isNull();
        assertThat(Crop.of(50, 50, 99)).isNull();
        assertThat(Crop.of(50, 50, 401)).isNull();
    }

    @Test
    void sectionIsReadFromItsName() {
        assertThat(Crop.ofName("anna-crop-40-25-150.jpg")).isEqualTo(Crop.of(40, 25, 150));
        assertThat(Crop.ofName("anna-crop-40-25-150.webp")).isEqualTo(Crop.of(40, 25, 150));
        assertThat(Crop.ofName("0b6c…-crop-0-100-400")).isEqualTo(Crop.of(0, 100, 400));
        assertThat(Crop.ofName("anna-960.jpg")).isNull();
        assertThat(Crop.ofName("anna-crop-40-25-999.jpg")).isNull();
    }
}
