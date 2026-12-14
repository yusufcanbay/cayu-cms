package de.cayu.cms.core.export.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * How much an uploaded export may hold — entries, content.json, one medium, all together: each exactly at its limit read, one more refused as
 * too large. Small limits stand in for the real ones (gigabytes), the comparisons are the same.
 */
class ImportArchiveLimitsTest {

    /** The smallest export: its format and version, padded with spaces to the length a test needs. */
    private static final String CONTENT = "{\"format\": \"cayu-export\", \"version\": " + ExportService.FORMAT_VERSION + "}";
    private static final String MEDIUM_A = "media/01a1b780-0000-7000-8000-00000000000a/a.jpg";
    private static final String MEDIUM_B = "media/01a1b780-0000-7000-8000-00000000000b/b.jpg";
    /** Bytes of each medium here; the limits below are set around them. */
    private static final int MEDIUM = 10;
    /** Room enough for what a test does not look at. */
    private static final long PLENTY = 1_000_000;
    /** content.json and two media. */
    private static final int ENTRIES = 3;

    @TempDir
    Path folder;

    private final ImportArchive archive = new ImportArchive();

    ImportArchiveLimitsTest() {
        this.archive.objectMapper = JsonMapper.builder().build();
    }

    @Test
    void entriesUpToTheLimit() throws IOException {
        final Path zip = this.zip(CONTENT.length(), MEDIUM, MEDIUM);
        this.read(zip, new ImportArchive.Limits(ENTRIES, PLENTY, PLENTY, PLENTY));
        assertThat(this.refusal(zip, new ImportArchive.Limits(ENTRIES - 1, PLENTY, PLENTY, PLENTY))).isEqualTo(ImportArchive.TOO_LARGE);
    }

    @Test
    void contentUpToTheLimit() throws IOException {
        final int length = CONTENT.length() + MEDIUM;
        final ImportArchive.Limits limits = new ImportArchive.Limits(ENTRIES, length, PLENTY, PLENTY);
        assertThat(this.read(this.zip(length), limits).content().path("format").asString()).isEqualTo("cayu-export");
        assertThat(this.refusal(this.zip(length + 1), limits)).isEqualTo(ImportArchive.TOO_LARGE);
    }

    @Test
    void oneMediumUpToTheLimit() throws IOException {
        final ImportArchive.Limits limits = new ImportArchive.Limits(ENTRIES, PLENTY, MEDIUM, PLENTY);
        assertThat(this.read(this.zip(CONTENT.length(), MEDIUM), limits).media()).hasSize(1);
        assertThat(this.refusal(this.zip(CONTENT.length(), MEDIUM + 1), limits)).isEqualTo(ImportArchive.TOO_LARGE);
    }

    @Test
    void everythingTogetherUpToTheLimit() throws IOException {
        // content.json and both media count: exactly their sum is taken
        final long sum = CONTENT.length() + 2L * MEDIUM;
        final Path zip = this.zip(CONTENT.length(), MEDIUM, MEDIUM);
        assertThat(this.read(zip, new ImportArchive.Limits(ENTRIES, PLENTY, PLENTY, sum)).media()).hasSize(2);
        assertThat(this.refusal(zip, new ImportArchive.Limits(ENTRIES, PLENTY, PLENTY, sum - 1))).isEqualTo(ImportArchive.TOO_LARGE);
    }

    private ImportArchive.Read read(final Path zip, final ImportArchive.Limits limits) {
        final ImportArchive.Read read = this.archive.read(zip, limits);
        this.archive.delete(read.directory());
        return read;
    }

    private String refusal(final Path zip, final ImportArchive.Limits limits) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> this.archive.read(zip, limits));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    /** A ZIP with content.json of this length, then media of these sizes. */
    private Path zip(final int contentLength, final int... media) throws IOException {
        final Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(ImportArchive.CONTENT, (CONTENT + " ".repeat(contentLength - CONTENT.length())).getBytes(StandardCharsets.UTF_8));
        final String[] names = {MEDIUM_A, MEDIUM_B};
        for (int medium = 0; medium < media.length; medium++) {
            entries.put(names[medium], new byte[media[medium]]);
        }
        final Path zip = Files.createTempFile(this.folder, "export", ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (final Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return zip;
    }
}
