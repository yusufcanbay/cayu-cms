package de.cayu.cms.core.media;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.media.control.Mp4Metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Mp4MetadataTest {

    @TempDir
    Path dir;

    @Test
    void placeOfRecordingAndDeviceAreRemovedWithoutMovingAnything() throws IOException {
        final byte[] original = TestVideos.phoneMp4("isom");
        final Path file = this.dir.resolve("clip");
        Files.write(file, original);

        assertThat(Mp4Metadata.scrub(file)).isEqualTo(3);

        final byte[] scrubbed = Files.readAllBytes(file);
        final String text = new String(scrubbed, StandardCharsets.ISO_8859_1);
        assertThat(scrubbed).hasSameSizeAs(original);
        assertThat(text).doesNotContain(TestVideos.LOCATION).doesNotContain("iPhone").doesNotContain("Apple")
                .doesNotContain("udta").doesNotContain("meta");
        // video data and structure untouched
        assertThat(text).contains("ftypisom").contains("moov").contains("mvhd").contains("trak").contains("tkhd")
                .contains("mdatVIDEO-DATA-VIDEO-DATA");
    }

    @Test
    void xmpInAUuidBoxIsRemovedOtherUuidBoxesStay() throws IOException {
        final byte[] xmp = TestVideos.box("uuid", HexFormat.of().parseHex("be7acfcb97a942e89c71999491e3afac"), TestVideos.ascii("GPS 52.5"));
        final byte[] other = TestVideos.box("uuid", HexFormat.of().parseHex("00112233445566778899aabbccddeeff"), TestVideos.ascii("PLAYER"));
        final Path file = this.dir.resolve("xmp");
        Files.write(file, TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")), xmp, other));

        assertThat(Mp4Metadata.scrub(file)).isEqualTo(1);
        assertThat(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1)).doesNotContain("GPS 52.5").contains("PLAYER");
    }

    @Test
    void brokenBoxSizesAreRefused() throws IOException {
        final byte[] broken = TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")),
                new byte[]{0x7F, 0x00, 0x00, 0x00}, TestVideos.ascii("moov"));
        final Path file = this.dir.resolve("broken");
        Files.write(file, broken);

        assertThatThrownBy(() -> Mp4Metadata.scrub(file)).isInstanceOf(Mp4Metadata.BrokenVideo.class);
    }

    @Test
    void boxesWithA64BitSizeOrUpToTheEndAreReadToo() throws IOException {
        // "udta" with the size in 64 bits (size field 1), then "meta" with size 0 = up to the end of the file
        final byte[] udta = TestVideos.concat(new byte[]{0, 0, 0, 1}, TestVideos.ascii("udta"),
                new byte[]{0, 0, 0, 0, 0, 0, 0, 30}, TestVideos.ascii(TestVideos.LOCATION.substring(0, 14)));
        final byte[] meta = TestVideos.concat(new byte[]{0, 0, 0, 0}, TestVideos.ascii("meta"), TestVideos.ascii("Apple iPhone"));
        final byte[] original = TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")),
                TestVideos.box("moov", TestVideos.box("mvhd", new byte[8]), udta), meta);
        final Path file = this.dir.resolve("large");
        Files.write(file, original);

        assertThat(Mp4Metadata.scrub(file)).isEqualTo(2);
        final String text = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        assertThat(text).doesNotContain("+52.5200").doesNotContain("Apple").contains("ftypisom").contains("mvhd");
    }

    @Test
    void a64BitSizeCutShortIsRefused() throws IOException {
        final byte[] broken = TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")),
                new byte[]{0, 0, 0, 1}, TestVideos.ascii("moov"), new byte[]{0, 0});
        final Path file = this.dir.resolve("cut");
        Files.write(file, broken);

        assertThatThrownBy(() -> Mp4Metadata.scrub(file)).isInstanceOf(Mp4Metadata.BrokenVideo.class).hasMessageContaining("truncated");
    }

    /** The size of a box near the largest number there is: its end would lie before its start — refused, not an error of the server. */
    @Test
    void a64BitSizeBeyondTheFileIsRefused() throws IOException {
        final byte[] largest = {0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
        final byte[] broken = TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")),
                new byte[]{0, 0, 0, 1}, TestVideos.ascii("moov"), largest, new byte[16]);
        final Path file = this.dir.resolve("huge");
        Files.write(file, broken);

        assertThatThrownBy(() -> Mp4Metadata.scrub(file)).isInstanceOf(Mp4Metadata.BrokenVideo.class).hasMessageContaining("invalid size");
    }
}
