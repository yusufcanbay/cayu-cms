package de.cayu.cms.core.publish.control;

import com.github.f4b6a3.uuid.UuidCreator;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Writes a complete website into a new folder {@code releases/<id>} and then switches the symlink
 * {@code current} to it in one atomic step — visitors never see a half-written site. Keeps the newest
 * {@value #KEEP_RELEASES} releases. Blocking I/O: call from a worker thread only.
 */
@ApplicationScoped
public class SiteWriter {

    static final int KEEP_RELEASES = 3;
    static final String CURRENT = "current";
    static final String RELEASES = "releases";

    @Inject
    SiteConfig siteConfig;

    public Path write(final Map<String, byte[]> files) {
        try {
            final Path root = this.siteConfig.dir().toAbsolutePath().normalize();
            final Path releases = root.resolve(RELEASES);
            // time-ordered id, so names sort chronologically
            final String id = UuidCreator.getTimeOrderedEpoch().toString();
            final Path release = releases.resolve(id);
            Files.createDirectories(release);
            for (final Map.Entry<String, byte[]> file : files.entrySet()) {
                final Path target = release.resolve(file.getKey()).normalize();
                if (!target.startsWith(release)) {
                    throw new IllegalArgumentException("file outside of release: " + file.getKey());
                }
                Files.createDirectories(target.getParent());
                Files.write(target, file.getValue());
            }
            this.switchCurrent(root, id);
            this.deleteOldReleases(releases);
            Log.infof("website written: %d files, release %s", files.size(), id);
            return release;
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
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
