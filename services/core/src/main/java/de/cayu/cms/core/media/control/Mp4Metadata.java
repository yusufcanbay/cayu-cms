package de.cayu.cms.core.media.control;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;

/**
 * Removes metadata from an MP4/MOV file in place: user data and metadata boxes ({@code udta}, {@code meta}, XMP in {@code uuid}) — where
 * phones store the place of recording, the device and the like — become {@code free} boxes of the same size with
 * zeroed content. Nothing moves, so all offsets inside the file stay valid and the video plays as before.
 *
 * <p>Looks at the top level, inside {@code moov} and inside each {@code trak}. A broken box structure is rejected
 * ({@link BrokenVideo}).</p>
 */
public final class Mp4Metadata {

    private static final Set<String> METADATA = Set.of("udta", "meta");
    private static final Set<String> CONTAINERS = Set.of("moov", "trak");
    private static final byte[] FREE = "free".getBytes(StandardCharsets.US_ASCII);
    private static final int ZEROS = 64 * 1024;
    /** A box of its own kind, named by 16 bytes after its header (ISO/IEC 14496-12 §4.2). */
    private static final String UUID_BOX = "uuid";
    /** The kind of an XMP box (Adobe XMP Specification Part 3): device, software, often the place too. */
    private static final byte[] XMP = HexFormat.of().parseHex("be7acfcb97a942e89c71999491e3afac");

    /** The boxes of the file make no sense — unlike an {@link IOException} of the disk, that is the fault of the file. */
    public static final class BrokenVideo extends IOException {
        BrokenVideo(final String box, final String problem) {
            super("box " + box + " " + problem);
        }
    }

    private Mp4Metadata() {
    }

    /** @return number of boxes emptied */
    public static int scrub(final Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            return scrub(channel, 0, channel.size(), 0);
        }
    }

    private static int scrub(final FileChannel channel, final long start, final long end, final int depth) throws IOException {
        int emptied = 0;
        long position = start;
        while (position + 8 <= end) {
            final ByteBuffer header = ByteBuffer.allocate(16);
            channel.read(header, position);
            header.flip();
            long size = Integer.toUnsignedLong(header.getInt());
            final String type = new String(header.array(), 4, 4, StandardCharsets.ISO_8859_1);
            int headerSize = 8;
            if (size == 1) {
                if (header.limit() < 16) {
                    throw new BrokenVideo(type, "truncated");
                }
                size = header.getLong(8);
                headerSize = 16;
            } else if (size == 0) {
                size = end - position;
            }
            // compared with what is left: a size near the largest number would turn "position + size" negative
            if (size < headerSize || size > end - position) {
                throw new BrokenVideo(type, "has an invalid size");
            }
            if (METADATA.contains(type) || isXmp(channel, type, position + headerSize, position + size)) {
                channel.write(ByteBuffer.wrap(FREE), position + 4);
                zero(channel, position + headerSize, position + size);
                emptied++;
            } else if (CONTAINERS.contains(type) && depth < 2) {
                emptied += scrub(channel, position + headerSize, position + size, depth + 1);
            }
            position += size;
        }
        return emptied;
    }

    /** A uuid box holding XMP — other uuid boxes (players may need them) stay. */
    private static boolean isXmp(final FileChannel channel, final String type, final long content, final long end) throws IOException {
        if (!UUID_BOX.equals(type) || content + XMP.length > end) {
            return false;
        }
        final ByteBuffer kind = ByteBuffer.allocate(XMP.length);
        channel.read(kind, content);
        return Arrays.equals(kind.array(), XMP);
    }

    private static void zero(final FileChannel channel, final long from, final long to) throws IOException {
        final ByteBuffer zeros = ByteBuffer.allocate(ZEROS);
        long position = from;
        while (position < to) {
            zeros.clear().limit((int) Math.min(ZEROS, to - position));
            position += channel.write(zeros, position);
        }
    }
}
