/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Calculates the difference between the local and the remote storage.
 * <p>
 * The engine is pure logic without any Android or network dependency so that it
 * can be unit tested. For every file three states are compared:
 * <ul>
 * <li>the local version</li>
 * <li>the remote version</li>
 * <li>the version of the last successful synchronization (base)</li>
 * </ul>
 */
public class SyncEngine {

    public SyncPlan buildPlan(final Map<String, SyncEntry> local,
                               final Map<String, SyncEntry> remote,
                               final Map<String, SyncStateEntry> state,
                               final SyncOptions options) {
        final SyncPlan plan = new SyncPlan();
        final Set<String> paths = new TreeSet<>();
        if (local != null) {
            paths.addAll(local.keySet());
        }
        if (remote != null) {
            paths.addAll(remote.keySet());
        }

        for (final String path : paths) {
            final SyncEntry localEntry = local != null ? local.get(path) : null;
            final SyncEntry remoteEntry = remote != null ? remote.get(path) : null;
            final SyncStateEntry stateEntry = state != null ? state.get(path) : null;

            if (localEntry != null && remoteEntry == null) {
                if (stateEntry == null) {
                    plan.add(new SyncAction(SyncAction.Type.UPLOAD, path, "new local file", localEntry, null));
                } else if (stateEntry.remoteDeleted) {
                    // The remote deletion was handled before and the local copy was kept on purpose
                    if (stateEntry.isLocalModified(localEntry)) {
                        plan.add(new SyncAction(SyncAction.Type.UPLOAD, path, "changed again after remote deletion", localEntry, null));
                    } else {
                        plan.add(new SyncAction(SyncAction.Type.SKIP, path, "remote deletion kept, local copy preserved", localEntry, null));
                    }
                } else if (options.propagateDeletions) {
                    if (stateEntry.isLocalModified(localEntry)) {
                        // Unsynchronized local changes must not be thrown away by a remote deletion
                        plan.add(new SyncAction(SyncAction.Type.CONFLICT, path, "deleted on remote, changed locally", localEntry, null));
                    } else {
                        plan.add(new SyncAction(SyncAction.Type.DELETE_LOCAL, path, "file deleted on remote", localEntry, null));
                    }
                } else {
                    plan.add(new SyncAction(SyncAction.Type.SKIP, path, "remote deletion not propagated", localEntry, null));
                }
            } else if (localEntry == null && remoteEntry != null) {
                if (stateEntry == null) {
                    plan.add(new SyncAction(SyncAction.Type.DOWNLOAD, path, "new remote file", null, remoteEntry));
                } else if (options.propagateDeletions) {
                    plan.add(new SyncAction(SyncAction.Type.DELETE_REMOTE, path, "file deleted locally", null, remoteEntry));
                } else {
                    plan.add(new SyncAction(SyncAction.Type.SKIP, path, "local deletion not propagated", null, remoteEntry));
                }
            } else if (localEntry != null && remoteEntry != null) {
                final boolean localChanged = stateEntry == null || stateEntry.isLocalModified(localEntry);
                final boolean remoteChanged = stateEntry == null || stateEntry.isRemoteModified(remoteEntry);

                if (!localChanged && !remoteChanged) {
                    plan.add(new SyncAction(SyncAction.Type.SKIP, path, "unchanged", localEntry, remoteEntry));
                } else if (localChanged && !remoteChanged) {
                    plan.add(new SyncAction(SyncAction.Type.UPLOAD, path, "changed locally", localEntry, remoteEntry));
                } else if (!localChanged && remoteChanged) {
                    plan.add(new SyncAction(SyncAction.Type.DOWNLOAD, path, "changed on remote", localEntry, remoteEntry));
                } else if (localEntry.hasSameContent(remoteEntry)) {
                    plan.add(new SyncAction(SyncAction.Type.SKIP, path, "both sides have the same content", localEntry, remoteEntry));
                } else if (stateEntry == null && localEntry.size <= 0 && remoteEntry.size > 0) {
                    // First synchronization on this device: an empty local file carries no user content,
                    // so the version that is already on the remote is taken over
                    plan.add(new SyncAction(SyncAction.Type.DOWNLOAD, path, "first sync, local file is empty", localEntry, remoteEntry));
                } else {
                    plan.add(new SyncAction(SyncAction.Type.CONFLICT, path, "changed on both sides", localEntry, remoteEntry));
                }
            }
        }
        return plan;
    }
}
