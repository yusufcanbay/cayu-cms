package de.cayu.cms.core.health.control;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.health.boundary.HealthDto;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.publish.control.SiteConfig;

/**
 * The checks beyond /q/health/ready, which only warn: room on the disk; on a server (a website at an HTTPS address, as install.sh sets it up)
 * also the last backup, whether the website answers from outside and how long its certificate holds. Locally (http) the last three are left out:
 * there is no nightly backup and no certificate.
 */
@ApplicationScoped
public class ServerWatch {

    /** A megabyte as disks count it (SI, 1000 × 1000 bytes) — for the log. */
    private static final long MEGABYTE = 1000L * 1000;
    /** Below this much free space, or {@value #MIN_FREE_PERCENT} % of the disk, the disk counts as almost full — time enough to make room. */
    static final long MIN_FREE_BYTES = 2000 * MEGABYTE;
    static final int MIN_FREE_PERCENT = 10;
    /** The backup runs every night at 3:30 — older than a day and a bit, the last one did not work. */
    static final Duration BACKUP_MAX_AGE = Duration.ofHours(26);
    /** Caddy renews 30 days before the end — 14 days before, it has not managed for two weeks. */
    static final Duration CERTIFICATE_MIN_LEFT = Duration.ofDays(14);
    /** Touched by scripts/docker.sh backup after each backup that worked. */
    static final String BACKUP_DONE = "backup-done";
    private static final String HTTPS = "https://";

    @Inject
    MediaConfig mediaConfig;

    @Inject
    StateConfig stateConfig;

    @Inject
    SiteConfig siteConfig;

    @Inject
    WebsiteProbe websiteProbe;

    /** A server with its own address over HTTPS — not a computer of a developer (http://localhost). */
    public boolean onServer() {
        return this.siteConfig.baseUrl().startsWith(HTTPS);
    }

    /** The parts, at {@code now}: the disk; on a server also the backup, the website from outside and its certificate. */
    public Uni<List<HealthDto.Part>> parts(final Instant now) {
        final List<HealthDto.Part> parts = new ArrayList<>();
        parts.add(this.disk());
        if (!this.onServer()) {
            return Uni.createFrom().item(parts);
        }
        parts.add(this.backup(now));
        final URI address = URI.create(this.siteConfig.baseUrl() + "/");
        final Uni<WebsiteProbe.Answer> answer = this.websiteProbe.ask(address);
        return answer.map(given -> {
            parts.addAll(outside(given, now));
            return parts;
        });
    }

    /** The disk the media lie on — on a server the one of Docker, where the database, the website and the backups lie too. */
    HealthDto.Part disk() {
        final String name = HealthPart.DISK.key();
        final FileStore store;
        final long free;
        final long total;
        try {
            store = Files.getFileStore(this.mediaConfig.dir().toAbsolutePath());
            free = store.getUsableSpace();
            total = store.getTotalSpace();
        } catch (final IOException exception) {
            Log.warnf("health: free space of the disk unknown (%s)", exception.getClass().getSimpleName());
            return HealthDto.Part.down(name, HealthProblem.UNREADABLE.key());
        }
        final boolean low = almostFull(free, total);
        if (low) {
            Log.warnf("health: the disk has only %d MB of %d MB free", free / MEGABYTE, total / MEGABYTE);
        }
        final String problem = low ? HealthProblem.DISK_LOW.key() : null;
        return new HealthDto.Part(name, !low, free, total, null, null, null, problem);
    }

    /** Too little free: below {@link #MIN_FREE_BYTES}, or below {@link #MIN_FREE_PERCENT} % of the disk — exactly at either limit is still enough. */
    static boolean almostFull(final long free, final long total) {
        return free < MIN_FREE_BYTES || free * 100 < total * MIN_FREE_PERCENT;
    }

    /** The last backup is older than {@link #BACKUP_MAX_AGE} — exactly that old is still fine. */
    static boolean backupTooOld(final Instant at, final Instant now) {
        return at.isBefore(now.minus(BACKUP_MAX_AGE));
    }

    /** The certificate holds less than {@link #CERTIFICATE_MIN_LEFT} more — exactly that long is still fine. */
    static boolean certificateExpiring(final Instant validUntil, final Instant now) {
        return validUntil.isBefore(now.plus(CERTIFICATE_MIN_LEFT));
    }

    /** When the last backup was made, from the file scripts/docker.sh backup touches. */
    HealthDto.Part backup(final Instant now) {
        final String name = HealthPart.BACKUP.key();
        final Path done = this.stateConfig.dir().resolve(BACKUP_DONE);
        final Instant at;
        try {
            at = Files.getLastModifiedTime(done).toInstant();
        } catch (final NoSuchFileException _) {
            // never touched: no backup has worked here yet
            return HealthDto.Part.down(name, HealthProblem.NO_BACKUP.key());
        } catch (final IOException exception) {
            Log.warnf("health: time of the last backup unknown (%s)", exception.getClass().getSimpleName());
            return HealthDto.Part.down(name, HealthProblem.UNREADABLE.key());
        }
        final boolean old = backupTooOld(at, now);
        final String problem = old ? HealthProblem.BACKUP_OLD.key() : null;
        return new HealthDto.Part(name, !old, null, null, null, at.toString(), null, problem);
    }

    /** The website from outside and its certificate — the certificate left out when the website did not answer for another reason. */
    static List<HealthDto.Part> outside(final WebsiteProbe.Answer answer, final Instant now) {
        final String outside = HealthPart.OUTSIDE.key();
        final String certificate = HealthPart.CERTIFICATE.key();
        if (answer.certificateInvalid()) {
            return List.of(HealthDto.Part.down(outside, HealthProblem.NOT_REACHABLE.key()),
                    HealthDto.Part.down(certificate, HealthProblem.CERTIFICATE_INVALID.key()));
        }
        if (!answer.reachable()) {
            return List.of(HealthDto.Part.down(outside, HealthProblem.NOT_REACHABLE.key()));
        }
        if (answer.validUntil() == null) {
            return List.of(HealthDto.Part.fine(outside));
        }
        final boolean expiring = certificateExpiring(answer.validUntil(), now);
        final String problem = expiring ? HealthProblem.CERTIFICATE_EXPIRING.key() : null;
        return List.of(HealthDto.Part.fine(outside),
                new HealthDto.Part(certificate, !expiring, null, null, null, null, answer.validUntil().toString(), problem));
    }
}
