package de.cayu.cms.core.media.control;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;

/**
 * Phones store photos as the sensor saw them and note in EXIF how to turn them (orientation 1–8). Every one of the
 * eight is checked pixel by pixel against what EXIF says it means — a mirrored turn would look almost right.
 */
class MediaProcessorOrientationTest {

    private static final int WIDTH = 3;
    private static final int HEIGHT = 2;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void everyOrientationShowsThePhotoTheRightWayUp(final int orientation) {
        final BufferedImage stored = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int column = 0; column < WIDTH; column++) {
            for (int row = 0; row < HEIGHT; row++) {
                stored.setRGB(column, row, this.color(column, row));
            }
        }

        final BufferedImage shown = MediaProcessor.upright(stored, orientation);

        final boolean turned = orientation >= 5;
        assertThat(shown.getWidth()).isEqualTo(turned ? HEIGHT : WIDTH);
        assertThat(shown.getHeight()).isEqualTo(turned ? WIDTH : HEIGHT);
        for (int column = 0; column < shown.getWidth(); column++) {
            for (int row = 0; row < shown.getHeight(); row++) {
                final int[] source = this.sourceOf(orientation, column, row);
                assertThat(shown.getRGB(column, row) & 0xFFFFFF).as("orientation %d at %d,%d", orientation, column, row)
                        .isEqualTo(this.color(source[0], source[1]));
            }
        }
    }

    @Test
    void orientationIsReadInBothByteOrdersAndBrokenOnesCountAsNone() {
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.tiff(true, 3)))).isEqualTo(3);
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.tiff(false, 8)))).isEqualTo(8);
        // not one of the eight
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.tiff(true, 9)))).isEqualTo(1);
        // cut short: the header, the list of entries, an entry
        final byte[] tiff = this.tiff(true, 6);
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.cut(tiff, 6)))).isEqualTo(1);
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.cut(tiff, 9)))).isEqualTo(1);
        assertThat(MediaProcessor.exifOrientation(this.jpeg(this.cut(tiff, 16)))).isEqualTo(1);
        // no EXIF at all
        assertThat(MediaProcessor.exifOrientation(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9})).isEqualTo(1);
    }

    @Test
    void contentTellsTheKindOfFile() {
        assertThat(FileKind.of(this.ascii("RIFF\0\0\0\0WEBPVP8 "))).isEqualTo(FileKind.WEBP);
        // subtitles, also with the byte order mark some editors write first
        final byte[] subtitles = this.ascii("WEBVTT\n\n00:00.000 --> 00:01.000\nHallo");
        final byte[] marked = new byte[subtitles.length + 3];
        marked[0] = (byte) 0xEF;
        marked[1] = (byte) 0xBB;
        marked[2] = (byte) 0xBF;
        System.arraycopy(subtitles, 0, marked, 3, subtitles.length);
        assertThat(FileKind.of(marked)).isEqualTo(FileKind.VTT);
        assertThat(FileKind.of(new byte[]{'R', 'I'})).isNull();
        assertThat(FileKind.of(this.ascii("GIF89a\1\0"))).isEqualTo(FileKind.GIF);
        assertThat(FileKind.of(this.ascii("%PDF-1.7"))).isEqualTo(FileKind.PDF);
        assertThat(FileKind.of(this.ascii("\0\0\0\u0018ftypisom"))).isEqualTo(FileKind.MP4);
        // the same container, but a photo (HEIC): no video
        assertThat(FileKind.of(this.ascii("\0\0\0\u0018ftypheic"))).isNull();
    }

    /** Where the pixel shown at column/row comes from in the stored image — as EXIF defines the eight orientations. */
    private int[] sourceOf(final int orientation, final int column, final int row) {
        return switch (orientation) {
            case 2 -> new int[]{WIDTH - 1 - column, row};
            case 3 -> new int[]{WIDTH - 1 - column, HEIGHT - 1 - row};
            case 4 -> new int[]{column, HEIGHT - 1 - row};
            case 5 -> new int[]{row, column};
            case 6 -> new int[]{row, HEIGHT - 1 - column};
            case 7 -> new int[]{WIDTH - 1 - row, HEIGHT - 1 - column};
            case 8 -> new int[]{WIDTH - 1 - row, column};
            default -> new int[]{column, row};
        };
    }

    /** One colour per pixel, all different. */
    private int color(final int column, final int row) {
        return (column * 60 + 40) << 16 | (row * 120 + 40) << 8 | 90;
    }

    /** TIFF with one entry: the orientation, little endian ("II") or big endian ("MM"). */
    private byte[] tiff(final boolean littleEndian, final int orientation) {
        if (littleEndian) {
            return new byte[]{'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0, 0, 0, 0, 0};
        }
        return new byte[]{'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0};
    }

    private byte[] cut(final byte[] bytes, final int length) {
        final byte[] cut = new byte[length];
        System.arraycopy(bytes, 0, cut, 0, length);
        return cut;
    }

    /** Start of a JPEG, then the APP1 "Exif" segment with the TIFF, then the end marker. */
    private byte[] jpeg(final byte[] tiff) {
        final int length = 2 + 6 + tiff.length;
        final byte[] head = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length, 'E', 'x', 'i', 'f', 0, 0};
        final byte[] jpeg = new byte[head.length + tiff.length + 2];
        System.arraycopy(head, 0, jpeg, 0, head.length);
        System.arraycopy(tiff, 0, jpeg, head.length, tiff.length);
        jpeg[jpeg.length - 2] = (byte) 0xFF;
        jpeg[jpeg.length - 1] = (byte) 0xD9;
        return jpeg;
    }

    private byte[] ascii(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
