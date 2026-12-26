package de.cayu.cms.core.media;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Small MP4/WebM files built in memory — just the box structure, enough for type detection and metadata removal.
 */
public final class TestVideos {

    /** Place of recording as phones store it (ISO 6709). */
    static final String LOCATION = "+52.5200+013.4050/";

    private TestVideos() {
    }

    /** ftyp + moov (mvhd, udta with location, trak with udta) + top-level meta + mdat. */
    public static byte[] phoneMp4(final String brand) {
        final byte[] udta = box("udta", box("©xyz", ascii(LOCATION)));
        final byte[] trak = box("trak", box("tkhd", new byte[20]), box("udta", box("name", ascii("iPhone 17 Pro"))));
        return concat(
                box("ftyp", ascii(brand), new byte[4], ascii("isommp41")),
                box("moov", box("mvhd", new byte[100]), udta, trak),
                box("meta", ascii("com.apple.quicktime.make Apple")),
                box("mdat", ascii("VIDEO-DATA-VIDEO-DATA")));
    }

    static byte[] webm() {
        final byte[] head = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) 0x9F, 0x42, (byte) 0x86, (byte) 0x81, 0x01,
                0x42, (byte) 0x82, (byte) 0x84};
        return concat(head, ascii("webm"), new byte[40]);
    }

    static byte[] box(final String type, final byte[]... contents) {
        final byte[] content = concat(contents);
        final ByteBuffer buffer = ByteBuffer.allocate(8 + content.length);
        buffer.putInt(8 + content.length);
        buffer.put(type.getBytes(StandardCharsets.ISO_8859_1));
        buffer.put(content);
        return buffer.array();
    }

    static byte[] ascii(final String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    static byte[] concat(final byte[]... parts) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (final byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
