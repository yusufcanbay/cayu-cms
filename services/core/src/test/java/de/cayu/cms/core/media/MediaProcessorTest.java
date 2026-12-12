package de.cayu.cms.core.media;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;
import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.WebpEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MediaProcessorTest {

    private static final int WIDTH = 40;
    private static final int HEIGHT = 20;
    /** EXIF orientation "rotate 90° clockwise to view". */
    private static final int SIDEWAYS = 6;

    @TempDir
    Path dir;


    @Test
    void exifPointingBeforeItselfIsIgnored() throws IOException {
        final byte[] upload = TestImages.jpegWithOrientation(TestImages.redBlue(WIDTH, HEIGHT), SIDEWAYS);
        // the offset of IFD0 (4 bytes after "MM", 0, 42) with the top bit set: negative as an int
        final int tiff = new String(upload, StandardCharsets.ISO_8859_1).indexOf("MM\u0000*");
        final int offsetAt = tiff + 4;
        upload[offsetAt] = (byte) 0x80;
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(upload);
        // no orientation read: as stored
        assertThat(ImageIO.read(new ByteArrayInputStream(prepared.original())).getWidth()).isEqualTo(WIDTH);
    }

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
    void largePhotosAreMadeSmallerOnUpload() throws IOException {
        // a phone photo, upright and landscape: at most 2560 px on the longest side
        final MediaProcessor.Prepared wide = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(4000, 3000)));
        assertThat(wide.width()).isEqualTo(2560);
        assertThat(wide.height()).isEqualTo(1920);
        assertThat(ImageIO.read(new ByteArrayInputStream(wide.original())).getWidth()).isEqualTo(2560);
        final MediaProcessor.Prepared tall = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(3000, 4000)));
        assertThat(tall.width()).isEqualTo(1920);
        assertThat(tall.height()).isEqualTo(2560);
    }

    @Test
    void veryLargePhotosAreReadCoarserAndStillSmooth() throws IOException {
        // longer than twice the stored size: read with every second pixel, then scaled to 2560
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(6000, 1500)));
        assertThat(prepared.width()).isEqualTo(2560);
        assertThat(prepared.height()).isEqualTo(640);
        assertThat(prepared.variants()).extracting(MediaProcessor.Variant::width).containsExactly(480, 960, 1600);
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
    void photosGetWebpForEverySizeUpTo1600() throws IOException {
        assumeTrue(WebpEncoder.available(), "libwebp not installed");
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(2000, 1000)));

        // the 2000 px original has no WebP — the website never uses more than 1600 px
        assertThat(prepared.webp()).extracting(MediaProcessor.Variant::width).containsExactly(480, 960, 1600);
        final BufferedImage webp = ImageIO.read(new ByteArrayInputStream(prepared.webp().get(1).bytes()));
        assertThat(webp.getWidth()).isEqualTo(960);
        assertThat(webp.getHeight()).isEqualTo(480);
        assertThat(this.isRed(webp.getRGB(100, 240))).isTrue();
        assertThat(this.isRed(webp.getRGB(860, 240))).isFalse();
        assertThat(prepared.webp().get(2).bytes().length).isLessThan(prepared.variants().get(2).bytes().length);
    }

    @Test
    void transparentImagesGetLosslessWebpOfTheOriginal() throws IOException {
        assumeTrue(WebpEncoder.available(), "libwebp not installed");
        final BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(2, 2, 0xFF00FF00);
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(TestImages.png(image));

        assertThat(prepared.webp()).extracting(MediaProcessor.Variant::width).containsExactly(10);
        final BufferedImage webp = ImageIO.read(new ByteArrayInputStream(prepared.webp().get(0).bytes()));
        assertThat(webp.getRGB(2, 2)).isEqualTo(0xFF00FF00);
        assertThat(webp.getRGB(5, 5) >>> 24).isZero();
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
    void aGifIsKnownButNotTaken() {
        // "GIF89a": the start of every GIF — an animation would not move on the website as people expect
        final byte[] gif = "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> MediaProcessor.prepare(gif)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aWebpUploadBecomesAPhotoLikeAnyOther() throws IOException {
        assumeTrue(WebpEncoder.available(), "libwebp not installed");
        final byte[] webp = MediaProcessor.prepare(TestImages.jpeg(TestImages.redBlue(WIDTH, HEIGHT))).webp().getFirst().bytes();
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(webp);
        assertThat(prepared.width()).isEqualTo(WIDTH);
        assertThat(prepared.mimeType()).isEqualTo("image/jpeg");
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
    void videosStayFilesAndPhotosInVideoContainersAreRefused() throws IOException {
        final Path mp4 = this.write("clip.mov", TestVideos.phoneMp4("qt  "));
        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(mp4);
        assertThat(prepared.mimeType()).isEqualTo("video/mp4");
        assertThat(prepared.file()).isEqualTo(mp4);
        assertThat(prepared.original()).isNull();

        assertThat(MediaProcessor.prepare(this.write("clip.webm", TestVideos.webm())).mimeType()).isEqualTo("video/webm");
        // HEIC/AVIF photos share the container, but are no videos
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("foto.heic", TestVideos.phoneMp4("heic"))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("foto.avif", TestVideos.phoneMp4("avif"))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void aVideoOfExactlyTheLargestSizeIsTaken() throws IOException {
        final Path file = this.write("genau.mp4", TestVideos.phoneMp4("isom"));
        try (RandomAccessFile big = new RandomAccessFile(file.toFile(), "rw")) {
            big.setLength(MediaProcessor.MAX_VIDEO_BYTES);
        }
        assertThat(MediaProcessor.prepare(file).mimeType()).isEqualTo("video/mp4");
    }

    @Test
    void aFileOfExactlyTheLargestSizeIsTakenOneByteMoreNot() throws IOException {
        // a PDF is kept as it is: only the size decides
        final byte[] start = "%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1);
        final byte[] largest = Arrays.copyOf(start, (int) MediaProcessor.MAX_BYTES);
        assertThat(MediaProcessor.prepare(largest).mimeType()).isEqualTo("application/pdf");
        assertThat(MediaProcessor.prepare(this.write("genau.pdf", largest)).mimeType()).isEqualTo("application/pdf");
        final byte[] tooLarge = Arrays.copyOf(start, (int) MediaProcessor.MAX_BYTES + 1);
        assertThatThrownBy(() -> MediaProcessor.prepare(tooLarge)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("zu-gross.pdf", tooLarge))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void subtitlesOfExactlyTheLargestSizeAreTakenOneByteMoreNot() throws IOException {
        final byte[] start = "WEBVTT\n\n00:00.000 --> 00:02.000\n".getBytes(StandardCharsets.UTF_8);
        final int fill = (int) MediaProcessor.MAX_CAPTIONS_BYTES - start.length;
        final byte[] largest = TestVideos.concat(start, "x".repeat(fill).getBytes(StandardCharsets.UTF_8));
        assertThat(MediaProcessor.prepare(largest).mimeType()).isEqualTo("text/vtt");
        assertThat(MediaProcessor.prepare(this.write("genau.vtt", largest)).mimeType()).isEqualTo("text/vtt");
        final byte[] tooLarge = TestVideos.concat(largest, "x".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> MediaProcessor.prepare(tooLarge)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("zu-gross.vtt", tooLarge))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void videosLargerThan100MegabytesAreRefused() throws IOException {
        final Path file = this.write("lang.mp4", TestVideos.phoneMp4("isom"));
        try (RandomAccessFile big = new RandomAccessFile(file.toFile(), "rw")) {
            big.setLength(MediaProcessor.MAX_VIDEO_BYTES + 1);
        }
        assertThatThrownBy(() -> MediaProcessor.prepare(file)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void subtitlesMustBeCleanUtf8Text() throws IOException {
        final String vtt = "WEBVTT\n\n00:00.000 --> 00:02.000\nGrüß Gott!\n";
        final byte[] withBom = TestVideos.concat(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, vtt.getBytes(StandardCharsets.UTF_8));

        final MediaProcessor.Prepared prepared = MediaProcessor.prepare(this.write("de.vtt", withBom));
        assertThat(prepared.mimeType()).isEqualTo("text/vtt");
        assertThat(new String(prepared.original(), StandardCharsets.UTF_8)).isEqualTo(vtt);

        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("latin1.vtt", "WEBVTT\n\nGr\u00FC\u00DF".getBytes(StandardCharsets.ISO_8859_1))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("nul.vtt", "WEBVTT\n\u0000".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("fake.vtt", "WEBVTTX\n".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void subtitlesFromMemoryAreCheckedTooAndMayNotBeLarge() throws IOException {
        final byte[] vtt = "WEBVTT\n\n00:00.000 --> 00:02.000\nHallo\n".getBytes(StandardCharsets.UTF_8);
        assertThat(MediaProcessor.prepare(vtt).mimeType()).isEqualTo("text/vtt");

        // more than half a megabyte of subtitles is no subtitle file — from memory and from an upload
        final byte[] large = TestVideos.concat(vtt, "x".repeat((int) MediaProcessor.MAX_CAPTIONS_BYTES).getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> MediaProcessor.prepare(large)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaProcessor.prepare(this.write("gross.vtt", large))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void fileNamesBecomeSafe() {
        assertThat(MediaProcessor.baseName("Mein Foto (1).HEIC")).isEqualTo("mein-foto-1");
        assertThat(MediaProcessor.baseName("../../etc/passwd")).isEqualTo("etc-passwd");
        assertThat(MediaProcessor.baseName("Größe.jpg")).isEqualTo("groesse");
        assertThat(MediaProcessor.baseName("....")).isEqualTo("datei");
    }

    private Path write(final String name, final byte[] bytes) throws IOException {
        final Path file = this.dir.resolve(name);
        Files.write(file, bytes);
        return file;
    }

    private boolean isRed(final int rgb) {
        final Color color = new Color(rgb);
        return color.getRed() > 200 && color.getBlue() < 60;
    }
}
