/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

/**
 * Options that control how a synchronization run is performed
 */
public class SyncOptions {
    /**
     * How to handle a file that was modified on both sides
     */
    public enum ConflictPolicy {
        /** Keep the local version as main file, store the remote version as conflict copy */
        KEEP_BOTH,
        /** The version with the newer timestamp wins, the other one is archived */
        NEWEST_WINS,
        /** Do not resolve automatically, the user has to choose */
        MANUAL
    }

    /** Propagate deletions between the local and the remote storage */
    public boolean propagateDeletions = true;
    /** Conflict resolution strategy */
    public ConflictPolicy conflictPolicy = ConflictPolicy.KEEP_BOTH;
    /** Include files and folders starting with a dot (except the app directory) */
    public boolean includeHiddenFiles = false;
    /** Maximum size of a file that is synchronized, in bytes. -1 means no limit */
    public long maxFileSize = -1;
    /** Create a local snapshot of the notebook before a synchronization run */
    public boolean createSnapshot = true;

    public SyncOptions() {
    }

    public SyncOptions(final ConflictPolicy policy, final boolean propagateDeletions) {
        this.conflictPolicy = policy;
        this.propagateDeletions = propagateDeletions;
    }
}
