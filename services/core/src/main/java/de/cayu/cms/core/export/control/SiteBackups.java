package de.cayu.cms.core.export.control;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.media.control.MediaConfig;

/**
 * The website as it was before something replaced it (an import), kept on the server as an export with the earlier versions of the pages — beside the media
 * (their volume is the one that is backed up), in {@value #DIRECTORY}. The newest {@value #KEPT} stay; the people of the website have no access to the
 * server, so this is their way back.
 */
@ApplicationScoped
public class SiteBackups {

    static final String DIRECTORY = "site-backups";
    private static final String ZIP = ".zip";
    private static final int KEPT = 5;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    @Inject
    ExportService exportService;

    @Inject
    MediaConfig mediaConfig;

    /** Writes the backup; the file. */
    public Uni<Path> keep() {
        final Uni<Path> written = this.exportService.export(true);
        return written.flatMap(file -> Workers.blocking(() -> this.moved(file)));
    }

    /** An export written elsewhere (the website online before a new version went online) among the backups; the file there. */
    public Path adopt(final Path file) {
        return this.moved(file);
    }

    private Path moved(final Path file) {
        try {
            final Path directory = this.directory();
            Files.createDirectories(directory);
            final Path target = directory.resolve("cayu-export-" + NAME.format(Instant.now()) + ZIP);
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
            this.oldestRemoved(directory);
            Log.infof("website kept as %s", target.getFileName());
            return target;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Only the newest stay — the names sort by time. */
    private void oldestRemoved(final Path directory) throws IOException {
        final List<Path> backups;
        try (Stream<Path> files = Files.list(directory)) {
            backups = files.filter(file -> file.getFileName().toString().endsWith(ZIP)).sorted(Comparator.reverseOrder()).toList();
        }
        for (final Path old : backups.subList(Math.min(KEPT, backups.size()), backups.size())) {
            Files.deleteIfExists(old);
            Log.infof("old backup %s removed", old.getFileName());
        }
    }

    private Path directory() {
        return this.mediaConfig.dir().toAbsolutePath().resolve(DIRECTORY);
    }
}
