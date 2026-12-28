package de.cayu.cms.core.update.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.update.boundary.UpdateDto;

import static org.assertj.core.api.Assertions.assertThat;

/** What the server wrote about versions (scripts/docker.sh publish_update_status), as the admin sees it — and a person asking for an update. */
class UpdateStateTest {

    @TempDir
    Path state;

    private UpdateState updateState;

    @BeforeEach
    void setUp() throws IOException {
        this.updateState = new UpdateState();
        this.updateState.stateConfig = () -> this.state;
        Files.createDirectories(this.folder());
    }

    @Test
    void nothingWrittenIsUnknown() {
        assertThat(this.updateState.read()).isEqualTo(UpdateDto.unknown());
    }

    @Test
    void noNewerVersionShowsOnlyWhatRuns() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1\n");
        this.write(UpdateState.AVAILABLE, "");
        final UpdateDto read = this.updateState.read();
        assertThat(read.known()).isTrue();
        assertThat(read.running()).isEqualTo("v0.1.1");
        assertThat(read.available()).isNull();
        assertThat(read.failed()).isNull();
    }

    @Test
    void whenTheVersionsWereLastFetchedIsReadWithAndWithoutAnOffer() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        this.write(UpdateState.CHECKED, "2026-12-28T03:15:07Z\n");
        final Instant fetched = Instant.parse("2026-12-28T03:15:07Z");
        assertThat(this.updateState.read().checkedAt()).isEqualTo(fetched);
        this.write(UpdateState.AVAILABLE, "v0.1.2");
        assertThat(this.updateState.read().checkedAt()).isEqualTo(fetched);
    }

    @Test
    void withoutATimeTheRestIsStillShown() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        // the server fetched nothing yet: an empty file
        this.write(UpdateState.CHECKED, "");
        assertThat(this.updateState.read().checkedAt()).isNull();
        this.write(UpdateState.CHECKED, "yesterday");
        assertThat(this.updateState.read().checkedAt()).isNull();
        assertThat(this.updateState.read().running()).isEqualTo("v0.1.1");
    }

    @Test
    void aFixHasNoNewFeatures() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        this.write(UpdateState.AVAILABLE, "v0.1.2");
        this.write(UpdateState.CHANGES_DE, "## 0.1.2 — 22.12.2026\n\n- Fehler behoben\n");
        this.write(UpdateState.CHANGES_EN, "## 0.1.2 — 2026-12-22\n\n- Fixed\n");
        final UpdateDto read = this.updateState.read();
        assertThat(read.available()).isEqualTo("v0.1.2");
        assertThat(read.newFeatures()).isFalse();
        assertThat(read.changesDe()).isEqualTo("## 0.1.2 — 22.12.2026\n\n- Fehler behoben");
        assertThat(read.changesEn()).isEqualTo("## 0.1.2 — 2026-12-22\n\n- Fixed");
    }

    @Test
    void anotherMinorOrACommitBetweenVersionsHasNewFeatures() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        this.write(UpdateState.AVAILABLE, "v0.2.0");
        assertThat(this.updateState.read().newFeatures()).isTrue();
        // a commit of main: what it has is unknown, a person decides
        this.write(UpdateState.RUNNING, "1d3c0d37");
        assertThat(this.updateState.read().newFeatures()).isTrue();
    }

    @Test
    void onlyAFailedVersionNewerThanWhatRunsIsShown() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.4");
        this.write(UpdateState.FAILED, "v0.1.3\nv0.1.4\n");
        assertThat(this.updateState.read().failed()).as("older and the running one are past").isNull();
        this.write(UpdateState.FAILED, "v0.1.3\nv0.1.6\nv0.1.5\n");
        assertThat(this.updateState.read().failed()).as("the newest, not the last line").isEqualTo("v0.1.6");
        this.write(UpdateState.RUNNING, "1d3c0d37");
        this.write(UpdateState.FAILED, "v0.1.3\n");
        assertThat(this.updateState.read().failed()).as("a commit runs: any failed version counts").isEqualTo("v0.1.3");
    }

    @Test
    void onlyTheOfferedVersionCanBeAskedFor() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        this.write(UpdateState.AVAILABLE, "v0.2.0");
        assertThat(this.updateState.request("v0.3.0")).isFalse();
        assertThat(this.wanted()).doesNotExist();
        assertThat(this.updateState.request("v0.2.0")).isTrue();
        assertThat(this.wanted()).hasContent("v0.2.0");
        assertThat(this.updateState.read().requested()).isEqualTo("v0.2.0");
    }

    @Test
    void nothingOfferedNothingAskedFor() throws IOException {
        this.write(UpdateState.RUNNING, "v0.1.1");
        assertThat(this.updateState.request("v0.1.1")).isFalse();
        assertThat(this.wanted()).doesNotExist();
    }

    private Path folder() {
        return this.state.resolve(UpdateState.FOLDER);
    }

    private Path wanted() {
        return this.state.resolve(UpdateState.WANTED);
    }

    private void write(final String name, final String content) throws IOException {
        Files.writeString(this.folder().resolve(name), content);
    }
}
