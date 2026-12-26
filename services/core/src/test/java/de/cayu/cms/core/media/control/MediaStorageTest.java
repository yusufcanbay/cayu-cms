package de.cayu.cms.core.media.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class MediaStorageTest {

    @TempDir
    Path dir;

    @Test
    void deletingTakesEveryVersionOfTheMediumAndNoOther() throws IOException {
        final UUID gone = UUID.randomUUID();
        final UUID stays = UUID.randomUUID();
        for (final String name : new String[]{gone.toString(), gone + "-480", gone + ".webp", stays.toString()}) {
            Files.writeString(this.dir.resolve(name), "x");
        }
        this.storageIn(this.dir).delete(gone);
        assertThat(this.dir.toFile().list()).containsExactly(stays.toString());
    }

    /** No file was ever stored, so there is no folder: nothing to delete — not an error that would keep the medium in the library. */
    @Test
    void deletingWithoutTheFolderIsDone() {
        final Path missing = this.dir.resolve("missing");
        this.storageIn(missing).delete(UUID.randomUUID());
        assertThat(missing).doesNotExist();
    }

    private MediaStorage storageIn(final Path folder) {
        final MediaStorage storage = new MediaStorage();
        storage.mediaConfig = () -> folder;
        return storage;
    }
}
