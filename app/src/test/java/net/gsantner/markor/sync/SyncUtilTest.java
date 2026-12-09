/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

public class SyncUtilTest {

    @Test
    public void timeoutIsParsedIndependentlyOfTheStoredType() {
        assertThat(SyncUtil.parseTimeoutSeconds("90", 60)).isEqualTo(90);
        assertThat(SyncUtil.parseTimeoutSeconds(Integer.valueOf(120), 60)).isEqualTo(120);
        assertThat(SyncUtil.parseTimeoutSeconds(Long.valueOf(45L), 60)).isEqualTo(45);
        assertThat(SyncUtil.parseTimeoutSeconds(Double.valueOf(30.0), 60)).isEqualTo(30);
        assertThat(SyncUtil.parseTimeoutSeconds(" not a number ", 60)).isEqualTo(60);
        assertThat(SyncUtil.parseTimeoutSeconds("", 60)).isEqualTo(60);
        assertThat(SyncUtil.parseTimeoutSeconds(null, 60)).isEqualTo(60);
    }

    @Test
    public void relativePathUsesForwardSlashes() {
        final File root = new File("/storage/emulated/0/Documents/markor");
        final File file = new File(root, "notes/sub/todo.md");
        assertThat(SyncUtil.relativePath(root, file)).isEqualTo("notes/sub/todo.md");
    }

    @Test
    public void syncStateAndSnapshotsAreExcluded() {
        assertThat(SyncUtil.isExcluded(".markor/sync/state.json")).isTrue();
        assertThat(SyncUtil.isExcluded(".markor/snapshots/20261206-151500/a.md")).isTrue();
        assertThat(SyncUtil.isExcluded(".markor/trash/a.md")).isTrue();
    }

    @Test
    public void todoAndQuicknoteAreNotExcluded() {
        assertThat(SyncUtil.isExcluded(".markor/todo.txt")).isFalse();
        assertThat(SyncUtil.isExcluded(".markor/QuickNote.md")).isFalse();
        assertThat(SyncUtil.isExcluded(".markor/conflicts/notes/a.md/2026-conflict.md")).isFalse();
        assertThat(SyncUtil.isExcluded("notes/a.md")).isFalse();
    }

    @Test
    public void hashIsStableAndContentDependent() {
        final String hash1 = SyncUtil.sha256("hello".getBytes(StandardCharsets.UTF_8));
        final String hash2 = SyncUtil.sha256("hello".getBytes(StandardCharsets.UTF_8));
        final String hash3 = SyncUtil.sha256("world".getBytes(StandardCharsets.UTF_8));
        assertThat(hash1).isEqualTo(hash2);
        assertThat(hash1).isNotEqualTo(hash3);
        assertThat(hash1).hasSize(64);
    }

    @Test
    public void hiddenFilesAreDetected() {
        assertThat(SyncUtil.isHidden(".markor")).isTrue();
        assertThat(SyncUtil.isHidden("notes")).isFalse();
    }
}
