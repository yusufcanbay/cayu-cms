package de.cayu.cms.core.health.control;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.health.boundary.HealthDto;
import de.cayu.cms.core.publish.control.SiteConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The checks that only warn: the disk, the last backup, the website from outside and its certificate — the last three only on a server. */
class ServerWatchTest {

    /** 10 GB: its 10 % (1 GB) lie below the 2 GB, so the 2 GB decide. */
    private static final long BYTES_DECIDE = 10L * 1000 * 1000 * 1000;
    /** 100 GB: its 10 % (10 GB) lie above the 2 GB, so the share decides. */
    private static final long SHARE_DECIDES = 100L * 1000 * 1000 * 1000;
    private static final long PERCENT = 100;

    private static final Instant NOW = Instant.parse("2026-11-13T12:00:00Z");
    private static final String SERVER = "https://praxis-muster.de";

    @TempDir
    Path folder;

    private ServerWatch watch;
    private String baseUrl;
    private WebsiteProbe.Answer answer;

    @BeforeEach
    void setUp() {
        this.baseUrl = "http://localhost:8480";
        this.answer = new WebsiteProbe.Answer(true, false, NOW.plus(Duration.ofDays(60)));
        this.watch = new ServerWatch();
        this.watch.mediaConfig = () -> this.folder;
        this.watch.stateConfig = () -> this.folder;
        this.watch.siteConfig = new SiteConfig() {
            @Override
            public Path dir() {
                return ServerWatchTest.this.folder;
            }

            @Override
            public String baseUrl() {
                return ServerWatchTest.this.baseUrl;
            }
        };
        this.watch.websiteProbe = new WebsiteProbe() {
            @Override
            public Uni<Answer> ask(final URI address) {
                assertThat(address.toString()).isEqualTo(SERVER + "/");
                return Uni.createFrom().item(ServerWatchTest.this.answer);
            }
        };
    }

    @Test
    void locallyOnlyTheDiskIsChecked() {
        assertThat(this.watch.onServer()).isFalse();
        final List<HealthDto.Part> parts = this.watch.parts(NOW).await().indefinitely();
        assertThat(parts).extracting(HealthDto.Part::name).containsExactly("disk");
    }

    @Test
    void onAServerAlsoTheBackupTheWebsiteFromOutsideAndItsCertificate() throws IOException {
        this.baseUrl = SERVER;
        this.backupAt(NOW.minus(Duration.ofHours(3)));
        final List<HealthDto.Part> parts = this.watch.parts(NOW).await().indefinitely();
        assertThat(parts).extracting(HealthDto.Part::name).containsExactly("disk", "backup", "outside", "certificate");
        assertThat(parts.get(1).up()).isTrue();
        assertThat(parts.get(1).backedUpAt()).isEqualTo(NOW.minus(Duration.ofHours(3)).toString());
        assertThat(parts.get(3).validUntil()).isEqualTo(NOW.plus(Duration.ofDays(60)).toString());
    }

    @Test
    void theDiskSaysHowMuchIsFree() {
        final HealthDto.Part disk = this.watch.disk();
        assertThat(disk.freeBytes()).isPositive();
        assertThat(disk.totalBytes()).isGreaterThanOrEqualTo(disk.freeBytes());
        assertThat(disk.up()).isEqualTo(!ServerWatch.almostFull(disk.freeBytes(), disk.totalBytes()));
    }

    @Test
    void theDiskIsAlmostFullExactlyBelowEitherLimit() {
        assertThat(ServerWatch.almostFull(ServerWatch.MIN_FREE_BYTES, BYTES_DECIDE)).as("exactly 2 GB free").isFalse();
        assertThat(ServerWatch.almostFull(ServerWatch.MIN_FREE_BYTES - 1, BYTES_DECIDE)).as("one byte below 2 GB").isTrue();
        final long tenth = SHARE_DECIDES * ServerWatch.MIN_FREE_PERCENT / PERCENT;
        assertThat(ServerWatch.almostFull(tenth, SHARE_DECIDES)).as("exactly 10 % free").isFalse();
        assertThat(ServerWatch.almostFull(tenth - 1, SHARE_DECIDES)).as("one byte below 10 %").isTrue();
    }

    @Test
    void aDiskThatCannotBeReadIsDown() {
        this.watch.mediaConfig = () -> this.folder.resolve("gone");
        final HealthDto.Part disk = this.watch.disk();
        assertThat(disk.up()).isFalse();
        assertThat(disk.problem()).isEqualTo("unreadable");
    }

    @Test
    void withoutABackupOrWithAnOldOneTheBackupIsDown() throws IOException {
        assertThat(this.watch.backup(NOW).problem()).isEqualTo("noBackup");
        this.backupAt(NOW.minus(Duration.ofHours(27)));
        final HealthDto.Part old = this.watch.backup(NOW);
        assertThat(old.up()).isFalse();
        assertThat(old.problem()).isEqualTo("backupOld");
        this.backupAt(NOW.minus(Duration.ofHours(25)));
        assertThat(this.watch.backup(NOW).up()).isTrue();
    }

    @Test
    void aBackupMarkThatCannotBeReadIsDown() throws IOException {
        // a folder nobody may look into: the mark is not "missing", it cannot be read (root may look everywhere)
        assumeFalse("root".equals(System.getProperty("user.name")));
        final Path locked = Files.createDirectory(this.folder.resolve("locked"));
        Files.setPosixFilePermissions(locked, Set.of());
        try {
            this.watch.stateConfig = () -> locked;
            assertThat(this.watch.backup(NOW).problem()).isEqualTo("unreadable");
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void theWebsiteFromOutside() {
        final Instant soon = NOW.plus(Duration.ofDays(13));
        assertThat(ServerWatch.outside(new WebsiteProbe.Answer(false, true, null), NOW))
                .extracting(HealthDto.Part::name, HealthDto.Part::problem)
                .containsExactly(tuple("outside", "notReachable"), tuple("certificate", "certificateInvalid"));
        assertThat(ServerWatch.outside(new WebsiteProbe.Answer(false, false, null), NOW))
                .extracting(HealthDto.Part::name).containsExactly("outside");
        assertThat(ServerWatch.outside(new WebsiteProbe.Answer(true, false, null), NOW))
                .extracting(HealthDto.Part::name, HealthDto.Part::up).containsExactly(tuple("outside", true));
        final List<HealthDto.Part> expiring = ServerWatch.outside(new WebsiteProbe.Answer(true, false, soon), NOW);
        assertThat(expiring.get(1).up()).isFalse();
        assertThat(expiring.get(1).problem()).isEqualTo("certificateExpiring");
    }

    private void backupAt(final Instant at) throws IOException {
        final Path done = this.folder.resolve(ServerWatch.BACKUP_DONE);
        if (!Files.exists(done)) {
            Files.createFile(done);
        }
        Files.setLastModifiedTime(done, FileTime.from(at));
    }
}
