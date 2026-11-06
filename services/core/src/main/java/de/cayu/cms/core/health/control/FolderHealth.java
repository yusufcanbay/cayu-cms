package de.cayu.cms.core.health.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.HealthCheckResponseBuilder;

import io.quarkus.logging.Log;

/** A folder CaYu writes to: it must be there and writable, with room left — else the website cannot be built or a photo not uploaded. */
final class FolderHealth {

    /** Free space below which a folder counts as full: a website build or a few photos need more. */
    static final long MIN_FREE_BYTES = 100L * 1024 * 1024;
    /** In the data of a check: the free space in bytes, and why it is down. */
    static final String FREE_BYTES = "freeBytes";
    static final String PROBLEM = "problem";

    private FolderHealth() {
    }

    static HealthCheckResponse of(final HealthPart part, final Path folder) {
        final Path directory = folder.toAbsolutePath();
        final HealthCheckResponseBuilder response = HealthCheckResponse.named(part.key());
        if (!Files.isDirectory(directory) || !Files.isWritable(directory)) {
            Log.warnf("health: folder of %s missing or not writable", part.key());
            return response.down().withData(PROBLEM, HealthProblem.NOT_WRITABLE.key()).build();
        }
        final long free;
        try {
            free = Files.getFileStore(directory).getUsableSpace();
        } catch (final IOException exception) {
            Log.warnf("health: free space of %s unknown (%s)", part.key(), exception.getClass().getSimpleName());
            return response.down().withData(PROBLEM, HealthProblem.UNREADABLE.key()).build();
        }
        response.withData(FREE_BYTES, free);
        if (free < MIN_FREE_BYTES) {
            Log.warnf("health: %s has only %d MB free", part.key(), free / (1024 * 1024));
            return response.down().withData(PROBLEM, HealthProblem.ALMOST_FULL.key()).build();
        }
        return response.up().build();
    }
}
