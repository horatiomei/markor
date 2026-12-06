/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

public class ConflictResolverTest {

    private final ConflictResolver _resolver = new ConflictResolver();

    private static ConflictResolver.Version version(final String source, final String text, final long time) {
        return new ConflictResolver.Version(source, text.getBytes(StandardCharsets.UTF_8), time);
    }

    @Test
    public void keepBothKeepsLocalAsMainAndStoresRemoteCopy() {
        final ConflictResolver.Resolution resolution = _resolver.resolve(
                "notes/todo.md",
                version(ConflictResolver.SOURCE_LOCAL, "local", 1000L),
                version(ConflictResolver.SOURCE_REMOTE, "remote", 2000L),
                1_700_000_000_000L,
                "phone",
                SyncOptions.ConflictPolicy.KEEP_BOTH);

        assertThat(resolution.winnerSource).isEqualTo(ConflictResolver.SOURCE_LOCAL);
        assertThat(new String(resolution.winnerContent, StandardCharsets.UTF_8)).isEqualTo("local");
        assertThat(resolution.archives).hasSize(1);
        assertThat(resolution.archives.get(0).relativePath).startsWith(".markor/conflicts/notes/todo.md/");
        assertThat(resolution.conflictCopies).hasSize(1);
        assertThat(resolution.conflictCopies.get(0).localPath)
                .isEqualTo("notes/todo.conflict-" + ConflictResolver.timestamp(1_700_000_000_000L) + "-remote.md");
        assertThat(new String(resolution.conflictCopies.get(0).content, StandardCharsets.UTF_8)).isEqualTo("remote");
        assertThat(resolution.needsUserDecision).isFalse();
    }

    @Test
    public void newestWinsPicksNewerVersion() {
        final ConflictResolver.Resolution resolution = _resolver.resolve(
                "todo.md",
                version(ConflictResolver.SOURCE_LOCAL, "local", 1000L),
                version(ConflictResolver.SOURCE_REMOTE, "remote", 2000L),
                1_700_000_000_000L,
                "phone",
                SyncOptions.ConflictPolicy.NEWEST_WINS);

        assertThat(resolution.winnerSource).isEqualTo(ConflictResolver.SOURCE_REMOTE);
        assertThat(new String(resolution.winnerContent, StandardCharsets.UTF_8)).isEqualTo("remote");
        assertThat(resolution.archives).hasSize(1);
        assertThat(resolution.conflictCopies).isEmpty();
    }

    @Test
    public void manualPolicyAsksTheUser() {
        final ConflictResolver.Resolution resolution = _resolver.resolve(
                "todo.md",
                version(ConflictResolver.SOURCE_LOCAL, "local", 1000L),
                version(ConflictResolver.SOURCE_REMOTE, "remote", 2000L),
                1_700_000_000_000L,
                "phone",
                SyncOptions.ConflictPolicy.MANUAL);

        assertThat(resolution.needsUserDecision).isTrue();
        assertThat(resolution.winnerSource).isNull();
        assertThat(resolution.archives).hasSize(2);
    }

    @Test
    public void conflictCopyNameKeepsExtensionAndFolder() {
        assertThat(ConflictResolver.conflictCopyName("a/b/c.txt", "20231206-151500", "remote"))
                .isEqualTo("a/b/c.conflict-20231206-151500-remote.txt");
        assertThat(ConflictResolver.conflictCopyName("noext", "20231206-151500", "local"))
                .isEqualTo("noext.conflict-20231206-151500-local");
    }

    @Test
    public void archivePathContainsVersionAndDevice() {
        final ConflictResolver.Archive archive = ConflictResolver.archive(
                "notes/todo.md", "20231206-151500", "remote", "phone",
                version(ConflictResolver.SOURCE_REMOTE, "x", 1L));

        assertThat(archive.relativePath).isEqualTo(".markor/conflicts/notes/todo.md/20231206-151500-remote-phone.md");
    }
}
