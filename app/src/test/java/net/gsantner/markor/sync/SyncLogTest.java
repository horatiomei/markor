/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class SyncLogTest {

    @Rule
    public TemporaryFolder _folder = new TemporaryFolder();

    @Test
    public void entriesAreWrittenAndReadBack() throws Exception {
        final File dir = _folder.newFolder("app");
        final SyncLog log = new SyncLog(dir);

        log.append("start", "", "remote=https://example.com/dav");
        log.append("download", "notes/a.md", "");
        log.append("error", "notes/b.md", "not found on remote");

        final List<SyncLog.Entry> entries = log.read();
        assertThat(entries).hasSizeGreaterThanOrEqualTo(3);
        assertThat(entries).anyMatch(entry -> "start".equals(entry.type)
                && entry.message.contains("remote="));
        assertThat(entries).anyMatch(entry -> "notes/a.md".equals(entry.path)
                && "download".equals(entry.type));
        assertThat(entries).anyMatch(entry -> "not found on remote".equals(entry.message));
    }

    @Test
    public void logFileIsCreatedInTheAppDirectory() throws Exception {
        final File dir = _folder.newFolder("app");
        final SyncLog log = new SyncLog(dir);
        log.append("sync", "", "done");

        assertThat(new File(dir, SyncLog.LOG_FILE)).exists();
    }

    @Test
    public void everyEntryIsOneLineInTheFile() throws Exception {
        final File dir = _folder.newFolder("app");
        final SyncLog log = new SyncLog(dir);

        log.append("upload", "a.md", "");
        log.append("download", "b.md", "");
        log.append("sync", "", "done");

        final String content = new String(SyncUtil.readFile(new File(dir, SyncLog.LOG_FILE)), "UTF-8");
        final String[] lines = content.split("\n");
        int count = 0;
        for (final String line : lines) {
            if (!line.trim().isEmpty()) {
                count++;
            }
        }
        assertThat(count).isEqualTo(3);
    }

    @Test
    public void logIsCompactedToTheMaximumNumberOfEntries() throws Exception {
        final File dir = _folder.newFolder("app");
        final SyncLog log = new SyncLog(dir);

        for (int i = 0; i < 600; i++) {
            log.append("download", "file-" + i + ".md", "");
        }

        final String content = new String(SyncUtil.readFile(new File(dir, SyncLog.LOG_FILE)), "UTF-8");
        int count = 0;
        for (final String line : content.split("\n")) {
            if (!line.trim().isEmpty()) {
                count++;
            }
        }
        assertThat(count).isEqualTo(500);
        // The newest entries are kept
        assertThat(log.read().get(log.read().size() - 1).path).isEqualTo("file-599.md");
    }

    @Test
    public void legacyJsonLogIsMigrated() throws Exception {
        final File dir = _folder.newFolder("app");
        final File legacy = new File(dir, SyncLog.LEGACY_LOG_FILE);
        SyncUtil.writeFile(legacy, ("[{\"time\":1,\"type\":\"sync\",\"path\":\"\",\"message\":\"old\"}]")
                .getBytes("UTF-8"));

        final SyncLog log = new SyncLog(dir);

        assertThat(legacy).doesNotExist();
        assertThat(log.read()).anyMatch(entry -> "old".equals(entry.message));
    }
}
