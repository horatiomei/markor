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
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class SyncHistoryTest {

    private static File tempDir() throws Exception {
        final File dir = Files.createTempDirectory("markor-sync-history").toFile();
        dir.deleteOnExit();
        return dir;
    }

    @Test
    public void archiveCreatesVersionFile() throws Exception {
        final SyncHistory history = new SyncHistory(tempDir());
        final File archived = history.archive("notes/todo.md", "v1".getBytes(StandardCharsets.UTF_8),
                1_700_000_000_000L, "phone");
        assertThat(archived).isNotNull();
        assertThat(archived.exists()).isTrue();
        assertThat(archived.getName()).contains("phone");
        assertThat(archived.getName()).contains(ConflictResolver.timestamp(1_700_000_000_000L));
        assertThat(history.getDirectory("notes/todo.md").getAbsolutePath()).contains(".markor" + File.separator + "history");
    }

    @Test
    public void listReturnsNewestFirst() throws Exception {
        final SyncHistory history = new SyncHistory(tempDir());
        history.archive("a.md", "v1".getBytes(StandardCharsets.UTF_8), 1_700_000_000_000L, "phone");
        history.archive("a.md", "v2".getBytes(StandardCharsets.UTF_8), 1_700_000_060_000L, "tablet");
        final List<SyncHistory.Version> versions = history.list("a.md");
        assertThat(versions).hasSize(2);
        assertThat(versions.get(0).device).isEqualTo("tablet");
        assertThat(versions.get(1).device).isEqualTo("phone");
    }

    @Test
    public void pruneKeepsOnlyNewestVersions() throws Exception {
        final SyncHistory history = new SyncHistory(tempDir());
        for (int i = 0; i < 12; i++) {
            history.archive("a.md", ("v" + i).getBytes(StandardCharsets.UTF_8),
                    1_700_000_000_000L + i * 60_000L, "phone");
        }
        assertThat(history.list("a.md")).hasSize(12);
        history.prune("a.md", 10);
        final List<SyncHistory.Version> versions = history.list("a.md");
        assertThat(versions).hasSize(10);
        // The newest ones are kept
        assertThat(versions.get(0).time).isGreaterThan(versions.get(9).time);
    }

    @Test
    public void restoreCopiesContentBack() throws Exception {
        final SyncHistory history = new SyncHistory(tempDir());
        history.archive("a.md", "old content".getBytes(StandardCharsets.UTF_8), 1_700_000_000_000L, "phone");
        final List<SyncHistory.Version> versions = history.list("a.md");
        final File target = new File(tempDir(), "restored.md");
        assertThat(history.restore(versions.get(0), target)).isTrue();
        assertThat(new String(SyncUtil.readFile(target), StandardCharsets.UTF_8)).isEqualTo("old content");
    }

    @Test
    public void sameContentIsNotArchivedTwice() throws Exception {
        final SyncHistory history = new SyncHistory(tempDir());
        final File first = history.archive("a.md", "same".getBytes(StandardCharsets.UTF_8),
                1_700_000_000_000L, "phone");
        final File second = history.archive("a.md", "same".getBytes(StandardCharsets.UTF_8),
                1_700_000_060_000L, "phone");
        assertThat(second.getAbsolutePath()).isEqualTo(first.getAbsolutePath());
        assertThat(history.list("a.md")).hasSize(1);
    }

    @Test
    public void historyIsNotSynchronized() {
        assertThat(SyncUtil.isExcluded(".markor/history/a.md")).isTrue();
    }
}
