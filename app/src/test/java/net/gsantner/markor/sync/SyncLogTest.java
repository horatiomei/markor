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

        assertThat(log.read()).isEmpty();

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
}
