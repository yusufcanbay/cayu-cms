package de.cayu.cms.core.publish.control;

import com.github.f4b6a3.uuid.UuidCreator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

/**
 * Writes a complete website into a new folder {@code releases/<id>} and then switches the symlink
 * {@code current} to it in one atomic step — visitors never see a half-written site. Keeps the newest
 * {@value #KEEP_RELEASES} releases. Media unchanged since the previous release are hard links to its file (no copy,
 * no extra space); new ones are copied from the media folder. Blocking I/O: call from a worker thread only.
 */
@ApplicationScoped
public class SiteWriter {

    static final int KEEP_RELEASES = 3;
    static final String CURRENT = "current";
    static final String RELEASES = "releases";

    @Inject
    SiteConfig siteConfig;

    public Path write(final SiteFiles files) {
        try {
            final Path root = this.siteConfig.dir().toAbsolutePath().normalize();
            final Path releases = root.resolve(RELEASES);
            final Path previous = Files.isDirectory(root.resolve(CURRENT)) ? root.resolve(CURRENT).toRealPath() : null;
            // time-ordered id, so names sort chronologically
            final String id = UuidCreator.getTimeOrderedEpoch().toString();
            final Path release = releases.resolve(id);
            Files.createDirectories(release);
            final int linked;
            try {
                linked = this.fill(release, files, previous);
                this.switchCurrent(root, id);
            } catch (final IOException | RuntimeException exception) {
                // never online (current still shows the one before) — a half-written release must not stay and, as the newest,
                // push a good one out of the kept ones
                this.deleteFailed(release);
                throw exception;
            }
            this.deleteOldReleases(releases);
            Log.infof("website written: %d files, %d media (%d unchanged), release %s", files.generated().size(),
                    files.media().size(), linked, id);
            return release;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** The pages and the media into the new release; how many media are hard links to the previous one. */
    private int fill(final Path release, final SiteFiles files, final Path previous) throws IOException {
        for (final Map.Entry<String, byte[]> file : files.generated().entrySet()) {
            Files.write(this.target(release, file.getKey()), file.getValue());
        }
        int linked = 0;
        for (final Map.Entry<String, Path> medium : files.media().entrySet()) {
            final Path before = previous != null ? previous.resolve(medium.getKey()) : null;
            if (this.linkOrCopy(medium.getValue(), this.target(release, medium.getKey()), before)) {
                linked++;
            }
        }
        return linked;
    }

    /** Removes a release that failed; if even that fails, the next successful run deletes it with the old ones. */
    private void deleteFailed(final Path release) {
        try {
            this.deleteRecursively(release);
            Log.warnf("website not written, unfinished release %s removed — the one before stays online", release.getFileName());
        } catch (final IOException exception) {
            Log.warnf("website not written, unfinished release %s could not be removed: %s", release.getFileName(), exception.getMessage());
        }
    }

    /** Path inside the release (never outside of it), with its folders created. */
    private Path target(final Path release, final String file) throws IOException {
        final Path target = release.resolve(file).normalize();
        if (!target.startsWith(release)) {
            throw new IllegalArgumentException("file outside of release: " + file);
        }
        Files.createDirectories(target.getParent());
        return target;
    }

    /**
     * Hard link to the same file of the previous release if it is there and has the source's size — media files never
     * change under their id, a new name means a new path. Otherwise (or if the file system cannot link) a copy.
     *
     * @return true if linked
     */
    private boolean linkOrCopy(final Path source, final Path target, final Path previous) throws IOException {
        if (previous != null && Files.isRegularFile(previous) && Files.size(previous) == Files.size(source)) {
            try {
                Files.createLink(target, previous);
                return true;
            } catch (final IOException | UnsupportedOperationException exception) {
                Log.debugf("hard link not possible (%s), copying %s", exception.getMessage(), target.getFileName());
            }
        }
        Files.copy(source, target);
        return false;
    }

    private void switchCurrent(final Path root, final String id) throws IOException {
        final Path temporary = root.resolve(CURRENT + ".tmp");
        Files.deleteIfExists(temporary);
        // relative target, so the folder can be moved or mounted elsewhere (Docker volume)
        Files.createSymbolicLink(temporary, Path.of(RELEASES, id));
        Files.move(temporary, root.resolve(CURRENT), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private void deleteOldReleases(final Path releases) throws IOException {
        final List<Path> all;
        try (Stream<Path> list = Files.list(releases)) {
            all = list.filter(Files::isDirectory).sorted(Comparator.comparing(Path::getFileName).reversed()).toList();
        }
        for (final Path old : all.stream().skip(KEEP_RELEASES).toList()) {
            this.deleteRecursively(old);
        }
    }

    private void deleteRecursively(final Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (final Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
