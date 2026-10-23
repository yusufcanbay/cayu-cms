package de.cayu.cms.core.media.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Files of the media, outside of anything served directly: {@code <dir>/<id>} (prepared original) and
 * {@code <dir>/<id>-<width>} (variants). Blocking I/O — call from a worker thread.
 */
@ApplicationScoped
public class MediaStorage {

    @Inject
    MediaConfig mediaConfig;

    public void write(final UUID id, final MediaProcessor.Prepared prepared) {
        try {
            final Path dir = this.dir();
            Files.createDirectories(dir);
            Files.write(dir.resolve(id.toString()), prepared.original());
            for (final MediaProcessor.Variant variant : prepared.variants()) {
                Files.write(dir.resolve(id + "-" + variant.width()), variant.bytes());
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The original, or the variant of the given width if there is one. */
    public Optional<byte[]> read(final UUID id, final Integer width) {
        try {
            final Path dir = this.dir();
            if (width != null) {
                final Path variant = dir.resolve(id + "-" + width);
                if (Files.isRegularFile(variant)) {
                    return Optional.of(Files.readAllBytes(variant));
                }
            }
            final Path original = dir.resolve(id.toString());
            return Files.isRegularFile(original) ? Optional.of(Files.readAllBytes(original)) : Optional.empty();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void delete(final UUID id) {
        try (Stream<Path> files = Files.list(this.dir())) {
            for (final Path file : files.filter(f -> f.getFileName().toString().startsWith(id.toString())).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path dir() {
        return this.mediaConfig.dir().toAbsolutePath();
    }
}
