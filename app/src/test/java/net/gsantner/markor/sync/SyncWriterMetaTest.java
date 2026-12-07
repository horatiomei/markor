/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class SyncWriterMetaTest {

    @Test
    public void metaPathIsBelowTheMetaFolder() {
        assertThat(SyncWriterMeta.metaPathFor("notes/todo.md")).isEqualTo(".markor/meta/notes/todo.md.json");
    }

    @Test
    public void metaSurvivesJsonRoundtrip() {
        final SyncWriterMeta meta = new SyncWriterMeta("hash123", "device1", "Work phone", 1700000000000L);
        final SyncWriterMeta parsed = SyncWriterMeta.fromJson(meta.toJson());

        assertThat(parsed).isNotNull();
        assertThat(parsed.hash).isEqualTo("hash123");
        assertThat(parsed.device).isEqualTo("device1");
        assertThat(parsed.name).isEqualTo("Work phone");
        assertThat(parsed.time).isEqualTo(1700000000000L);
    }

    @Test
    public void brokenJsonIsIgnored() {
        assertThat(SyncWriterMeta.fromJson("not json")).isNull();
    }
}
