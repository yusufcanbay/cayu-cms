package de.cayu.cms.core.media.control;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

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
            if (prepared.file() != null) {
                Files.copy(prepared.file(), dir.resolve(id.toString()), StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.write(dir.resolve(id.toString()), prepared.original());
            }
            for (final MediaProcessor.Variant variant : prepared.variants()) {
                Files.write(dir.resolve(id + "-" + variant.width()), variant.bytes());
            }
            for (final MediaProcessor.Variant webp : prepared.webp()) {
                Files.write(dir.resolve(webpName(id.toString(), webp.width() == prepared.width() ? null : webp.width())),
                        webp.bytes());
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** The stored original, or the variant of the given width if there is one — sent as a file, never loaded. */
    public Optional<Path> file(final UUID id, final Integer width) {
        final Path dir = this.dir();
        if (width != null) {
            final Path variant = dir.resolve(id + "-" + width);
            if (Files.isRegularFile(variant)) {
                return Optional.of(variant);
            }
        }
        final Path original = dir.resolve(id.toString());
        return Files.isRegularFile(original) ? Optional.of(original) : Optional.empty();
    }

    /** {@code <id>.webp} for the original, {@code <id>-960.webp} for a smaller version. */
    public static String webpName(final String id, final Integer width) {
        return (width == null ? id : id + "-" + width) + ".webp";
    }

    public void delete(final UUID id) {
        // no folder before the first upload: no files to delete
        if (!Files.isDirectory(this.dir())) {
            return;
        }
        try (Stream<Path> files = Files.list(this.dir())) {
            for (final Path file : files.filter(path -> path.getFileName().toString().startsWith(id.toString())).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Path dir() {
        return this.mediaConfig.dir().toAbsolutePath();
    }
}
