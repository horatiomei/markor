/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

/**
 * Metadata of a single file inside the sync scope.
 * All paths are relative to the sync root and use '/' as separator.
 */
public class SyncEntry {
    public final String path;
    public final long size;
    public final long lastModified;
    /** Content hash (sha256, hex) or null if unknown */
    public final String hash;
    /** Remote entity tag or null if the remote does not provide one */
    public final String etag;

    public SyncEntry(final String path, final long size, final long lastModified, final String hash, final String etag) {
        this.path = path;
        this.size = size;
        this.lastModified = lastModified;
        this.hash = hash;
        this.etag = etag;
    }

    public boolean hasHash() {
        return hash != null && !hash.isEmpty();
    }

    /**
     * @return true if both entries are known to have the same content
     */
    public boolean hasSameContent(final SyncEntry other) {
        if (other == null) {
            return false;
        }
        if (hasHash() && other.hasHash()) {
            return hash.equalsIgnoreCase(other.hash);
        }
        return size == other.size;
    }

    @Override
    public String toString() {
        return "SyncEntry{" + path + ", size=" + size + ", hash=" + hash + ", etag=" + etag + "}";
    }
}
