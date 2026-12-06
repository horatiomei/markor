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

public class SyncStateEntryTest {

    private static SyncStateEntry state() {
        final SyncStateEntry entry = new SyncStateEntry("a.md");
        entry.localSize = 10;
        entry.localHash = "h1";
        entry.remoteSize = 10;
        entry.remoteHash = "h1";
        entry.remoteEtag = "\"abc\"";
        return entry;
    }

    @Test
    public void unchangedLocalFileIsNotModified() {
        assertThat(state().isLocalModified(new SyncEntry("a.md", 10, 1, "h1", null))).isFalse();
    }

    @Test
    public void changedLocalFileIsDetected() {
        assertThat(state().isLocalModified(new SyncEntry("a.md", 11, 1, "h2", null))).isTrue();
    }

    @Test
    public void sizeIsUsedWhenNoHashIsKnown() {
        final SyncStateEntry entry = new SyncStateEntry("a.md");
        entry.localSize = 10;
        entry.remoteSize = 10;
        assertThat(entry.isLocalModified(new SyncEntry("a.md", 12, 1, null, null))).isTrue();
        assertThat(entry.isLocalModified(new SyncEntry("a.md", 10, 1, null, null))).isFalse();
    }

    @Test
    public void etagIsUsedForTheRemoteSide() {
        final SyncStateEntry entry = state();
        entry.remoteHash = null;
        assertThat(entry.isRemoteModified(new SyncEntry("a.md", 10, 1, null, "\"abc\""))).isFalse();
        assertThat(entry.isRemoteModified(new SyncEntry("a.md", 10, 1, null, "\"def\""))).isTrue();
    }

    @Test
    public void nullEntryIsNeverModified() {
        assertThat(state().isLocalModified(null)).isFalse();
        assertThat(state().isRemoteModified(null)).isFalse();
    }
}
