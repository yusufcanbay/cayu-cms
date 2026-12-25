package de.cayu.cms.core.export.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.media.boundary.MediaUpdateDto;

/**
 * Reads the ZIP of an export (written by {@link ExportService}) — a file from elsewhere, so nothing in it is trusted: only content.json, the readme and
 * {@code media/<id>/<file>}, each limited in size, read at most one byte further than allowed. The media go into a temporary folder (they can be large);
 * the caller deletes it with {@link #delete}.
 */
@ApplicationScoped
public class ImportArchive {

    /** The ZIP is no export of CaYu (wrong files, names or content). */
    public static final String BAD_FILE = "import.badExport";
    /** Made by a newer CaYu: its format is not known here yet. */
    static final String NEWER = "import.newerExport";
    static final String TOO_LARGE = "import.tooLarge";
    static final String CONTENT = "content.json";
    private static final String README = "LIESMICH.txt";
    private static final String MEDIA = "media/";
    /** The oldest format read: the first export already had all the parts read here (later ones only added). */
    private static final int OLDEST_VERSION = 3;
    private static final int MAX_ENTRIES = 20_000;
    private static final long MAX_CONTENT_BYTES = 64L * 1024 * 1024;
    /** A video may be 100 MB (MediaProcessor checks each kind again when it is made). */
    private static final long MAX_MEDIUM_BYTES = 101L * 1024 * 1024;
    /** Like the limit of the upload (Caddyfile, application.properties) — the files unpacked are hardly larger than the ZIP. */
    private static final long MAX_TOTAL_BYTES = 1024L * 1024 * 1024;
    private static final int MAX_FILE_NAME = MediaUpdateDto.MAX_FILE_NAME;
    /** Bytes copied at a time from the ZIP into a file. */
    private static final int COPY_BUFFER = 64 * 1024;

    @Inject
    ObjectMapper objectMapper;

    /** content.json, the media files in the temporary folder by their id, and the folder itself. */
    public record Read(ObjectNode content, Map<UUID, Medium> media, Path directory) {
    }

    /** A medium in the ZIP: its file name there (shown in the admin) and where it lies now. */
    public record Medium(String fileName, Path file) {
    }

    /** How much a ZIP may hold: a file from elsewhere is limited like an upload, the website's own export (parked by a new version) not at all. */
    record Limits(int entries, long content, long medium, long total) {
    }

    private static final Limits UPLOAD = new Limits(MAX_ENTRIES, MAX_CONTENT_BYTES, MAX_MEDIUM_BYTES, MAX_TOTAL_BYTES);
    /** content.json is read into one array: its largest size. */
    private static final Limits OWN = new Limits(Integer.MAX_VALUE, Integer.MAX_VALUE - 8L, Long.MAX_VALUE, Long.MAX_VALUE);

    public Read read(final Path upload) {
        return this.read(upload, UPLOAD);
    }

    /**
     * The website's own export, written here: its names are checked like any other, its size not — the website online with more than an upload may
     * hold (e.g. many videos) must come back after a new version is put aside.
     */
    public Read readOwn(final Path export) {
        return this.read(export, OWN);
    }

    Read read(final Path upload, final Limits limits) {
        final Path directory;
        try {
            directory = Files.createTempDirectory("cayu-import-");
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
        try {
            return this.readInto(upload, directory, limits);
        } catch (final RuntimeException exception) {
            this.delete(directory);
            throw exception;
        }
    }

    /** Removes the temporary folder of a read ZIP. */
    public void delete(final Path directory) {
        try (Stream<Path> files = Files.walk(directory)) {
            files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        } catch (final IOException exception) {
            Log.warnf("temporary folder of an import not deleted: %s", directory);
        }
    }

    private Read readInto(final Path upload, final Path directory, final Limits limits) {
        byte[] content = null;
        final Map<UUID, Medium> media = new HashMap<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(upload.toFile())) {
            if (zip.size() > limits.entries()) {
                throw ApiErrors.badRequest(TOO_LARGE);
            }
            final Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                final ZipEntry entry = entries.nextElement();
                final String name = entry.getName();
                if (entry.isDirectory() || README.equals(name)) {
                    continue;
                }
                if (CONTENT.equals(name)) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        content = in.readNBytes((int) Math.min(limits.content() + 1, Integer.MAX_VALUE - 8L));
                    }
                    total += content.length;
                    if (content.length > limits.content()) {
                        throw ApiErrors.badRequest(TOO_LARGE);
                    }
                    continue;
                }
                final Medium medium = this.medium(name, directory, media.size());
                final UUID id = this.idOf(name);
                try (InputStream in = zip.getInputStream(entry)) {
                    total += this.copied(in, medium.file(), Math.min(limits.medium(), limits.total() - total));
                }
                media.put(id, medium);
            }
        } catch (final ZipException exception) {
            throw ApiErrors.badRequest(BAD_FILE);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
        if (content == null) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        return new Read(this.current(content), media, directory);
    }

    /**
     * Only {@code media/<id>/<file name>}: an id of a medium, then a name without folders. "media/01a1b205-ccb9-7f20-8f68-6bb53648b02d/foto.jpg" ✓,
     * "media/../x.jpg" ✗, "media/abc/foto.jpg" ✗, "skript.sh" ✗. Each is written under a number of its own, never under its name.
     */
    private Medium medium(final String name, final Path directory, final int number) {
        if (!name.startsWith(MEDIA)) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        final String rest = name.substring(MEDIA.length());
        final int slash = rest.indexOf('/');
        if (slash < 0) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        final String fileName = rest.substring(slash + 1);
        if (fileName.isEmpty() || fileName.length() > MAX_FILE_NAME || fileName.contains("/") || fileName.contains("\\")) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        return new Medium(fileName, directory.resolve("medium-" + number));
    }

    private UUID idOf(final String name) {
        final String rest = name.substring(MEDIA.length());
        final UUID id = TextRules.uuidOrNull(rest.substring(0, rest.indexOf('/')));
        if (id == null) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        return id;
    }

    /** Copies at most {@code limit} bytes (one medium, or what is left of the whole); more → refused. */
    private long copied(final InputStream in, final Path file, final long limit) throws IOException {
        final byte[] buffer = new byte[COPY_BUFFER];
        long copied = 0;
        try (OutputStream out = Files.newOutputStream(file)) {
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                copied += read;
                if (copied > limit) {
                    throw ApiErrors.badRequest(TOO_LARGE);
                }
                out.write(buffer, 0, read);
            }
        }
        return copied;
    }

    /** content.json of an export this CaYu reads: its name, a version not newer than the one written here. */
    private ObjectNode current(final byte[] content) {
        final JsonNode root;
        try {
            root = this.objectMapper.readTree(content);
        } catch (final JacksonException exception) {
            // not JSON: no export (the message would quote the file)
            throw ApiErrors.badRequest(BAD_FILE);
        }
        if (!(root instanceof final ObjectNode object) || !ExportJson.FORMAT_NAME.equals(root.path(ExportJson.FORMAT).asString())) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        final int version = root.path(ExportJson.VERSION).asInt(0);
        if (version > ExportService.FORMAT_VERSION) {
            throw ApiErrors.badRequest(NEWER);
        }
        if (version < OLDEST_VERSION) {
            throw ApiErrors.badRequest(BAD_FILE);
        }
        return object;
    }
}
