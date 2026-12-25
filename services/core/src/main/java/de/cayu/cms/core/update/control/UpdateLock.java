package de.cayu.cms.core.update.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.publish.control.SiteConfig;

/**
 * While an update runs (scripts/docker.sh update), the admin takes no changes: the update backs up first and goes back to that backup if the new
 * version fails — a change made in between would be lost. The script writes the file {@value #FILE} into the folder of the website (the start in
 * seconds) and removes it at the end. One older than {@link #AT_MOST} no longer counts, so an update that broke off never locks the admin for good.
 */
@ApplicationScoped
public class UpdateLock {

    /** Next to releases/ and current — not served: Caddy shows only current/. */
    public static final String FILE = "update-running";
    /** Longer than any update with its way back takes. */
    static final Duration AT_MOST = Duration.ofMinutes(30);

    @Inject
    SiteConfig siteConfig;

    /** An update runs right now. */
    public boolean active() {
        final Path file = this.siteConfig.dir().toAbsolutePath().resolve(FILE);
        if (!Files.exists(file)) {
            return false;
        }
        final Instant started;
        try {
            started = started(file);
        } catch (final NoSuchFileException _) {
            // removed just now: the update is through
            return false;
        } catch (final IOException exception) {
            Log.warnf("update lock unreadable (%s), counts as running", exception.getClass().getSimpleName());
            return true;
        }
        final boolean running = stillRunning(started, Instant.now());
        if (!running) {
            Log.warnf("update lock of %s left behind — no longer counts", started);
        }
        return running;
    }

    /** When the update began, as the script wrote it — broken off while writing (the disk full: an empty file), the time of the file itself. */
    private static Instant started(final Path file) throws IOException {
        final String written = Files.readString(file).strip();
        try {
            return Instant.ofEpochSecond(Long.parseLong(written));
        } catch (final NumberFormatException _) {
            // never locked for good: the time of the file is just as old as the update
            return Files.getLastModifiedTime(file).toInstant();
        }
    }

    /** An update counts as running for {@link #AT_MOST} after it started — at exactly that time the lock is left behind. */
    static boolean stillRunning(final Instant started, final Instant now) {
        return now.isBefore(started.plus(AT_MOST));
    }
}
