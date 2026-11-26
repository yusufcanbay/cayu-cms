package de.cayu.cms.core.media;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

/**
 * Small images for tests, built in memory.
 */
public final class TestImages {

    private TestImages() {
    }

    /** Left half red, right half blue. */
    public static BufferedImage redBlue(final int width, final int height) {
        final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height);
        graphics.dispose();
        return image;
    }

    public static byte[] jpeg(final BufferedImage image) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    public static byte[] png(final BufferedImage image) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** A JPEG as phones write it: pixels stored sideways plus EXIF orientation and a GPS-like text marker. */
    public static byte[] jpegWithOrientation(final BufferedImage image, final int orientation) throws IOException {
        final byte[] jpeg = jpeg(image);
        final byte[] tiff = {
                'M', 'M', 0, 42, 0, 0, 0, 8,             // big endian, IFD0 at offset 8
                0, 2,                                    // two entries
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0,   // orientation (SHORT)
                0x01, 0x0E, 0, 2, 0, 0, 0, 4, 'G', 'P', 'S', 0,             // ImageDescription "GPS"
                0, 0, 0, 0                               // no next IFD
        };
        final int length = 2 + 6 + tiff.length;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(new byte[]{(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length, 'E', 'x', 'i', 'f', 0, 0});
        out.write(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** PNG header claiming a huge image ("pixel bomb") — no real pixel data needed to be refused. */
    /** JPEG "start of frame" markers: baseline and progressive (ITU T.81 Table B.1). */
    private static final int BASELINE_FRAME = 0xC0;
    private static final int PROGRESSIVE_FRAME = 0xC2;

    /** Only the header of a JPEG with this size — baseline or progressive — and no picture: for the limits checked before decoding. */
    public static byte[] jpegClaiming(final int width, final int height, final boolean progressive) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final int frame = progressive ? PROGRESSIVE_FRAME : BASELINE_FRAME;
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD8});
        // frame: length 17, 8 bits, height, width, three components (id, sampling 1×1, table)
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) frame, 0, 17, 8,
                (byte) (height >> 8), (byte) height, (byte) (width >> 8), (byte) width,
                3, 1, 0x11, 0, 2, 0x11, 0, 3, 0x11, 0});
        out.writeBytes(new byte[]{(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    public static byte[] pngClaiming(final int width, final int height) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        final byte[] ihdr = {'I', 'H', 'D', 'R',
                (byte) (width >> 24), (byte) (width >> 16), (byte) (width >> 8), (byte) width,
                (byte) (height >> 24), (byte) (height >> 16), (byte) (height >> 8), (byte) height,
                8, 2, 0, 0, 0};
        out.writeBytes(new byte[]{0, 0, 0, 13});
        out.writeBytes(ihdr);
        final CRC32 crc = new CRC32();
        crc.update(ihdr);
        final long value = crc.getValue();
        out.writeBytes(new byte[]{(byte) (value >> 24), (byte) (value >> 16), (byte) (value >> 8), (byte) value});
        return out.toByteArray();
    }
}
