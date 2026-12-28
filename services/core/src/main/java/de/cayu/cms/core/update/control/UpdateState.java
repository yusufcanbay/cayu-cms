package de.cayu.cms.core.update.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.health.control.StateConfig;
import de.cayu.cms.core.update.boundary.UpdateDto;

/**
 * What the server tells about versions (scripts/docker.sh publish_update_status, after each update and each night): plain files in
 * {@value #FOLDER}/ of the state folder — {@value #RUNNING}, {@value #AVAILABLE}, {@value #CHANGES_DE}, {@value #CHANGES_EN}, {@value #FAILED},
 * {@value #CHECKED}.
 * The other way, a person asks for an update with {@value #WANTED} (the version in it); scripts/docker.sh update-requested looks for it every
 * 5 minutes, checks it once more and removes it. core itself runs nothing on the server.
 */
@ApplicationScoped
public class UpdateState {

    static final String FOLDER = "update";
    static final String RUNNING = "running";
    static final String AVAILABLE = "available";
    static final String CHANGES_DE = "changes.de.md";
    static final String CHANGES_EN = "changes.en.md";
    static final String FAILED = "failed";
    /** When the server last fetched the list of versions, e.g. "2026-12-28T03:15:07Z". */
    static final String CHECKED = "checked";
    static final String WANTED = "update-wanted";

    @Inject
    StateConfig stateConfig;

    /** What the server wrote, and a request not yet taken up — unknown when the server wrote nothing (channel main, a developer's computer). */
    public UpdateDto read() {
        final Path folder = this.stateConfig.dir().resolve(FOLDER);
        final String running = this.text(folder.resolve(RUNNING));
        if (running == null) {
            return UpdateDto.unknown();
        }
        final String offered = this.text(folder.resolve(AVAILABLE));
        final Release now = Release.of(running);
        final Release available = Release.of(offered);
        final String failedText = this.text(folder.resolve(FAILED));
        final List<String> failed = failedText == null ? List.of() : failedText.lines().toList();
        final Release failedNewer = newestFailed(failed, now);
        final String requested = this.text(this.stateConfig.dir().resolve(WANTED));
        final Instant checkedAt = this.checkedAt(folder);
        if (available == null) {
            return new UpdateDto(true, running, null, false, null, null, string(failedNewer), requested, checkedAt);
        }
        return new UpdateDto(true, running, available.toString(), newFeatures(now, available), this.text(folder.resolve(CHANGES_DE)),
                this.text(folder.resolve(CHANGES_EN)), string(failedNewer), requested, checkedAt);
    }

    /**
     * A person asks for {@code version}: only the one the server offers right now (else false). The server checks it once more before it
     * starts the update. A request that cannot be written down (disk full, wrong rights) is an error of its own: the version is still offered.
     */
    public boolean request(final String version) {
        final UpdateDto state = this.read();
        if (state.available() == null || !state.available().equals(version.strip())) {
            // only what is a version goes into the log: the text comes from a request and may be long or have lines of its own
            Log.warnf("update to %s refused: offered is %s", Release.of(version), state.available());
            return false;
        }
        try {
            Files.writeString(this.stateConfig.dir().resolve(WANTED), state.available(), StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            Log.errorf("update request not written (%s) — disk full, or no right to write into the state folder?", exception.getClass().getSimpleName());
            throw ApiErrors.unavailable("update.notWritten");
        }
        Log.infof("update to %s requested", state.available());
        return true;
    }

    /** New features (not only fixes): another major or minor — or a commit between versions runs, which may be anything. */
    static boolean newFeatures(final Release running, final Release available) {
        return running == null || !running.sameSeries(available);
    }

    /** The newest failed version still newer than what runs — one that is older or runs by now (installed by hand later) is past. */
    static Release newestFailed(final List<String> failed, final Release running) {
        Release newest = null;
        for (final String line : failed) {
            final Release version = Release.of(line);
            final boolean newer = version != null && (running == null || version.compareTo(running) > 0);
            if (newer && (newest == null || version.compareTo(newest) > 0)) {
                newest = version;
            }
        }
        return newest;
    }

    private static String string(final Release release) {
        if (release == null) {
            return null;
        }
        return release.toString();
    }

    /** Null when the server noted no time (not fetched since the version that notes it) or something that is none. */
    private Instant checkedAt(final Path folder) {
        final String text = this.text(folder.resolve(CHECKED));
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (final DateTimeParseException _) {
            Log.warnf("update state %s is not a time", CHECKED);
            return null;
        }
    }

    /** The text of a file, stripped; null when it is missing or empty. */
    private String text(final Path file) {
        final String content;
        try {
            content = Files.readString(file, StandardCharsets.UTF_8).strip();
        } catch (final NoSuchFileException _) {
            // not written (yet): nothing to say
            return null;
        } catch (final IOException exception) {
            Log.warnf("update state %s unreadable (%s)", file.getFileName(), exception.getClass().getSimpleName());
            return null;
        }
        if (content.isEmpty()) {
            return null;
        }
        return content;
    }
}
