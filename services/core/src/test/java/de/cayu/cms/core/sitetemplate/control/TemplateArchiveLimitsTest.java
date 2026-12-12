package de.cayu.cms.core.sitetemplate.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** How large an uploaded template ZIP may be — entries, site.json: each exactly at its limit read, one more refused as too large. */
class TemplateArchiveLimitsTest {

    private final TemplateArchive archive = new TemplateArchive();

    @TempDir
    Path folder;

    @Test
    void entriesUpToTheLimit() throws IOException {
        // notes only: they are skipped when read, so only their count can be the reason
        assertThat(this.archive.entries(this.notes(TemplateArchive.MAX_ENTRIES))).isEmpty();
        assertThat(this.refusal(this.notes(TemplateArchive.MAX_ENTRIES + 1))).isEqualTo(TemplateArchive.TOO_LARGE);
    }

    @Test
    void siteFileUpToTheLimit() throws IOException {
        final int largest = Math.toIntExact(TemplateArchive.MAX_SITE_BYTES);
        assertThat(this.archive.entries(this.site(largest)).get(TemplateArchive.SITE)).hasSize(largest);
        assertThat(this.refusal(this.site(largest + 1))).isEqualTo(TemplateArchive.TOO_LARGE);
    }

    private String refusal(final Path zip) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> this.archive.entries(zip));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    private Path notes(final int count) throws IOException {
        final Path zip = Files.createTempFile(this.folder, "notes", ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (int note = 0; note < count; note++) {
                out.putNextEntry(new ZipEntry("note" + note + ".md"));
                out.closeEntry();
            }
        }
        return zip;
    }

    private Path site(final int bytes) throws IOException {
        final Path zip = Files.createTempFile(this.folder, "site", ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry(TemplateArchive.SITE));
            out.write(new byte[bytes]);
            out.closeEntry();
        }
        return zip;
    }
}
