package de.cayu.cms.core.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.cayu.cms.core.media.control.Mp4Metadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
    void brokenBoxSizesAreRefused() throws IOException {
        final byte[] broken = TestVideos.concat(TestVideos.box("ftyp", TestVideos.ascii("isom")),
                new byte[]{0x7F, 0x00, 0x00, 0x00}, TestVideos.ascii("moov"));
        final Path file = this.dir.resolve("broken");
        Files.write(file, broken);

        assertThatThrownBy(() -> Mp4Metadata.scrub(file)).isInstanceOf(IOException.class);
    }
}
