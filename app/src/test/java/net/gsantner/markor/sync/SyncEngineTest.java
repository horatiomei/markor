/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class SyncEngineTest {

    private final SyncEngine _engine = new SyncEngine();

    private static SyncEntry entry(final String path, final String hash, final long size) {
        return new SyncEntry(path, size, 1000L, hash, null);
    }

    private static SyncStateEntry state(final String path, final String hash, final long size) {
        final SyncStateEntry entry = new SyncStateEntry(path);
        entry.localSize = size;
        entry.localLastModified = 1000L;
        entry.localHash = hash;
        entry.remoteSize = size;
        entry.remoteLastModified = 1000L;
        entry.remoteHash = hash;
        entry.lastSyncMillis = 0L;
        return entry;
    }

    private Map<String, SyncEntry> map(final SyncEntry... entries) {
        final Map<String, SyncEntry> map = new HashMap<>();
        for (final SyncEntry entry : entries) {
            map.put(entry.path, entry);
        }
        return map;
    }

    private Map<String, SyncStateEntry> stateMap(final SyncStateEntry... entries) {
        final Map<String, SyncStateEntry> map = new HashMap<>();
        for (final SyncStateEntry entry : entries) {
            map.put(entry.path, entry);
        }
        return map;
    }

    @Test
    public void newLocalFileIsUploaded() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(),
                stateMap(),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.UPLOAD)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isZero();
    }

    @Test
    public void newRemoteFileIsDownloaded() {
        final SyncPlan plan = _engine.buildPlan(
                map(),
                map(entry("a.md", "h1", 10)),
                stateMap(),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isEqualTo(1);
    }

    @Test
    public void unchangedFileIsSkipped() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(entry("a.md", "h1", 10)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.SKIP)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.UPLOAD)).isZero();
        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isZero();
    }

    @Test
    public void localChangeIsUploaded() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(entry("a.md", "h1", 10)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.UPLOAD)).isEqualTo(1);
    }

    @Test
    public void remoteChangeIsDownloaded() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(entry("a.md", "h2", 11)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isEqualTo(1);
    }

    @Test
    public void sameContentOnBothSidesIsNoConflict() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(entry("a.md", "h2", 11)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.CONFLICT)).isZero();
        assertThat(plan.count(SyncAction.Type.SKIP)).isEqualTo(1);
    }

    @Test
    public void differentContentOnBothSidesIsConflict() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(entry("a.md", "h3", 12)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.CONFLICT)).isEqualTo(1);
        assertThat(plan.hasConflicts()).isTrue();
    }

    @Test
    public void remoteDeletionIsPropagatedToLocal() {
        final SyncOptions options = new SyncOptions();
        options.propagateDeletions = true;
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(),
                stateMap(state("a.md", "h1", 10)),
                options);

        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isEqualTo(1);
    }

    @Test
    public void remoteDeletionCanBeKeptLocal() {
        final SyncOptions options = new SyncOptions();
        options.propagateDeletions = false;
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(),
                stateMap(state("a.md", "h1", 10)),
                options);

        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isZero();
        assertThat(plan.count(SyncAction.Type.SKIP)).isEqualTo(1);
    }

    @Test
    public void localDeletionIsPropagatedToRemote() {
        final SyncPlan plan = _engine.buildPlan(
                map(),
                map(entry("a.md", "h1", 10)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DELETE_REMOTE)).isEqualTo(1);
    }

    @Test
    public void localDeletionCanBeKeptRemote() {
        final SyncOptions options = new SyncOptions();
        options.propagateDeletions = false;
        final SyncPlan plan = _engine.buildPlan(
                map(),
                map(entry("a.md", "h1", 10)),
                stateMap(state("a.md", "h1", 10)),
                options);

        assertThat(plan.count(SyncAction.Type.DELETE_REMOTE)).isZero();
    }

    @Test
    public void multipleFilesAreHandledIndependently() {
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10), entry("b.md", "h2", 10)),
                map(entry("a.md", "h1", 10), entry("c.md", "h3", 10)),
                stateMap(state("a.md", "h1", 10), state("b.md", "h2", 10)),
                new SyncOptions());

        // a.md: unchanged on both sides
        assertThat(plan.count(SyncAction.Type.SKIP)).isEqualTo(1);
        // b.md: exists locally and was synced before, but is gone on the remote -> delete locally
        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isEqualTo(1);
        // c.md: new file on the remote -> download
        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isEqualTo(1);
    }

    @Test
    public void remoteDeletionDoesNotThrowAwayLocalChanges() {
        // The file was deleted on the remote, but the local version has unsynchronized changes
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isZero();
        assertThat(plan.count(SyncAction.Type.CONFLICT)).isEqualTo(1);
    }

    @Test
    public void handledRemoteDeletionKeepsTheLocalCopy() {
        final SyncStateEntry state = state("a.md", "h1", 10);
        state.remoteDeleted = true;
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h1", 10)),
                map(),
                stateMap(state),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isZero();
        assertThat(plan.count(SyncAction.Type.CONFLICT)).isZero();
        assertThat(plan.count(SyncAction.Type.SKIP)).isEqualTo(1);
    }

    @Test
    public void changedFileAfterRemoteDeletionIsUploadedAgain() {
        final SyncStateEntry state = state("a.md", "h1", 10);
        state.remoteDeleted = true;
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(),
                stateMap(state),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.UPLOAD)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.DELETE_LOCAL)).isZero();
    }

    @Test
    public void firstSyncTakesRemoteVersionWhenLocalFileIsEmpty() {
        // Fresh installation: the app created an empty file, the remote already has content
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "", 0)),
                map(entry("a.md", "h1", 10)),
                stateMap(),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.CONFLICT)).isZero();
        assertThat(plan.count(SyncAction.Type.UPLOAD)).isZero();
    }

    @Test
    public void firstSyncWithDifferentNonEmptyFilesIsAConflict() {
        // Both sides have content but there is no baseline - nothing may get lost
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "h2", 11)),
                map(entry("a.md", "h1", 10)),
                stateMap(),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.CONFLICT)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isZero();
        assertThat(plan.count(SyncAction.Type.UPLOAD)).isZero();
    }

    @Test
    public void emptyLocalFileIsNotOverwrittenByRemoteAfterSync() {
        // With a baseline the normal rules apply - an empty local file is a local change
        final SyncPlan plan = _engine.buildPlan(
                map(entry("a.md", "", 0)),
                map(entry("a.md", "h1", 10)),
                stateMap(state("a.md", "h1", 10)),
                new SyncOptions());

        assertThat(plan.count(SyncAction.Type.UPLOAD)).isEqualTo(1);
        assertThat(plan.count(SyncAction.Type.DOWNLOAD)).isZero();
    }
}
