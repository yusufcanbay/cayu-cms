package de.cayu.cms.core.health.control;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.microprofile.health.HealthCheckResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** A folder that is there and writable is up, with its free space; a missing one is down and says why. */
class FolderHealthTest {

    @TempDir
    Path folder;

    @Test
    void aWritableFolderIsUpWithItsFreeSpace() {
        final HealthCheckResponse response = FolderHealth.of(HealthPart.MEDIA, this.folder);
        assertThat(response.getStatus()).isEqualTo(HealthCheckResponse.Status.UP);
        assertThat(response.getName()).isEqualTo("media");
        assertThat((Long) response.getData().orElseThrow().get(FolderHealth.FREE_BYTES)).isGreaterThan(0L);
    }

    @Test
    void aMissingFolderIsDownAndSaysWhy() {
        final Path missing = this.folder.resolve("gone");
        assertThat(Files.exists(missing)).isFalse();
        final HealthCheckResponse response = FolderHealth.of(HealthPart.WEBSITE, missing);
        assertThat(response.getStatus()).isEqualTo(HealthCheckResponse.Status.DOWN);
        assertThat(response.getData().orElseThrow().get(FolderHealth.PROBLEM)).isEqualTo("notWritable");
    }
}
