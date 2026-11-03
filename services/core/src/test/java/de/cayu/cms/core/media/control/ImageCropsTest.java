package de.cayu.cms.core.media.control;

import java.awt.Color;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.ImageCrops.Crop;

import static org.assertj.core.api.Assertions.assertThat;

class ImageCropsTest {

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
