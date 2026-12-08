/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

/**
 * State of a file as it was at the last successful synchronization.
 * Used to detect which side (local or remote) has been modified since then.
 * <p>
 * Local and remote are tracked separately: a WebDAV server without entity tags
 * cannot provide a content hash without downloading the file.
 */
public class SyncStateEntry {
    public String path;

    public long localSize;
    public long localLastModified;
    public String localHash;

    public long remoteSize;
    public long remoteLastModified;
    public String remoteHash;
    public String remoteEtag;

    /** Name of the device that authored the current local content */
    public String localWriter;
    /** Time the current local content was authored */
    public long localWriterTime;

    /** Name of the device that authored the current remote content */
    public String remoteWriter;
    /** Time the current remote content was authored */
    public long remoteWriterTime;

    /**
     * true if the file was deleted on the remote side but the local copy was kept
     * because it contained changes that were not synchronized yet
     */
    public boolean remoteDeleted;

    public long lastSyncMillis;

    public SyncStateEntry() {
    }

    public SyncStateEntry(final String path) {
        this.path = path;
    }

    /**
     * @return true if the local version differs from the last synchronized one
     */
    public boolean isLocalModified(final SyncEntry entry) {
        if (entry == null) {
            return false;
        }
        if (localHash != null && !localHash.isEmpty() && entry.hasHash()) {
            return !localHash.equalsIgnoreCase(entry.hash);
        }
        return localSize != entry.size;
    }

    /**
     * @return true if the remote version differs from the last synchronized one
     */
    public boolean isRemoteModified(final SyncEntry entry) {
        if (entry == null) {
            return false;
        }
        if (remoteHash != null && !remoteHash.isEmpty() && entry.hasHash()) {
            return !remoteHash.equalsIgnoreCase(entry.hash);
        }
        if (remoteEtag != null && !remoteEtag.isEmpty() && entry.etag != null) {
            return !remoteEtag.equals(entry.etag);
        }
        // Without a hash the size and the modification time are used to detect changes
        return remoteSize != entry.size
                || (remoteLastModified > 0 && entry.lastModified > 0 && remoteLastModified != entry.lastModified);
    }
}
