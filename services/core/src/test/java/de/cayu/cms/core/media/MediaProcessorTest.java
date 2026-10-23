package de.cayu.cms.core.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.cayu.cms.core.media.control.MediaProcessor;
import jakarta.ws.rs.BadRequestException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

class MediaProcessorTest {

    @Test
    void phonePhotoIsTurnedUprightAndLosesItsMetadata() throws IOException {
        // stored sideways (40x20, red left) + orientation 6 = "rotate 90° clockwise to view"
        final byte[] upload = TestImages.jpegWithOrientation(TestImages.redBlue(40, 20), 6);

        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(upload);

        final BufferedImage result = ImageIO.read(new ByteArrayInputStream(prepared.original()));
        assertThat(result.getWidth()).isEqualTo(20);
        assertThat(result.getHeight()).isEqualTo(40);
        assertThat(this.isRed(result.getRGB(10, 5))).isTrue();
        assertThat(this.isRed(result.getRGB(10, 35))).isFalse();
        assertThat(prepared.mimeType()).isEqualTo("image/jpeg");
        assertThat(new String(prepared.original(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif").doesNotContain("GPS");
    }

    @Test
    void largeImagesGetSmallerVersions() throws IOException {
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(2000, 1000)));

        assertThat(prepared.width()).isEqualTo(2000);
        assertThat(prepared.variants()).extracting(MediaProcessor.Variant::width).containsExactly(480, 960, 1600);
        assertThat(prepared.variants()).extracting(MediaProcessor.Variant::height).containsExactly(240, 480, 800);
        final BufferedImage small = ImageIO.read(new ByteArrayInputStream(prepared.variants().get(0).bytes()));
        assertThat(small.getWidth()).isEqualTo(480);
    }

    @Test
    void transparentImagesStayPng() throws IOException {
        final BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(TestImages.png(image));

        assertThat(prepared.mimeType()).isEqualTo("image/png");
        assertThat(prepared.extension()).isEqualTo("png");
        assertThat(prepared.variants()).isEmpty();
    }

    @Test
    void pdfIsKeptAsItIs() {
        final byte[] pdf = "%PDF-1.7\n%âãÏÓ\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes(StandardCharsets.ISO_8859_1);

        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(pdf);

        assertThat(prepared.mimeType()).isEqualTo("application/pdf");
        assertThat(prepared.original()).isEqualTo(pdf);
    }

    @Test
    void typeComesFromContentNotFromName() {
        assertThatThrownBy(() -> MediaProcessor.prepare("<svg onload=\"alert(1)\"></svg>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare("MZ\u0090\u0000 executable".getBytes(StandardCharsets.ISO_8859_1)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(new byte[0])).isInstanceOf(BadRequestException.class);
    }

    @Test
    void brokenImageIsRefused() {
        final byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02};
        assertThatThrownBy(() -> MediaProcessor.prepare(broken)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void pixelBombIsRefusedBeforeDecoding() {
        assertThatThrownBy(() -> MediaProcessor.prepare(TestImages.pngClaiming(50_000, 50_000)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void fileNamesBecomeSafe() {
        assertThat(MediaProcessor.baseName("Mein Foto (1).HEIC")).isEqualTo("mein-foto-1");
        assertThat(MediaProcessor.baseName("../../etc/passwd")).isEqualTo("etc-passwd");
        assertThat(MediaProcessor.baseName("Größe.jpg")).isEqualTo("groesse");
        assertThat(MediaProcessor.baseName("....")).isEqualTo("datei");
    }

    private boolean isRed(final int rgb) {
        final Color color = new Color(rgb);
        return color.getRed() > 200 && color.getBlue() < 60;
    }
}
