/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import android.content.Context;
import android.util.Log;

import net.gsantner.markor.R;
import net.gsantner.markor.model.AppSettings;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a synchronization of the notebook directory with a WebDAV server.
 * <p>
 * The synchronization itself is implemented in {@link SyncEngine} (pure logic),
 * this class only collects the local and remote state, executes the resulting
 * actions and keeps the state and log files up to date.
 */
public class SyncManager {
    public static final String TAG = "SyncManager";

    /**
     * Callback that reports the progress of a synchronization run
     */
    public interface ProgressListener {
        void onProgress(String message);
    }

    /**
     * Result of a synchronization run
     */
    public static class Result {
        public boolean success = false;
        public String message = "";
        public int uploaded = 0;
        public int downloaded = 0;
        public int deletedLocal = 0;
        public int deletedRemote = 0;
        public int conflicts = 0;
        public int skipped = 0;
        public int localFileCount = 0;
        public int remoteFileCount = 0;
        /** Number of planned actions per type, filled before the actions are executed */
        public int plannedUpload = 0;
        public int plannedDownload = 0;
        public int plannedDelete = 0;
        public int plannedConflict = 0;
        public int plannedSkip = 0;
        /** Names of the files that were found on the remote */
        public final List<String> remoteFiles = new ArrayList<>();
        /** The log entries of this run, shown in the result dialog */
        public final List<String> logLines = new ArrayList<>();
        public final List<String> conflictPaths = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();

        public String summary(final Context context) {
            final StringBuilder sb = new StringBuilder();
            if (success) {
                sb.append("↑").append(uploaded).append(" ↓").append(downloaded)
                        .append(" ✕").append(deletedLocal + deletedRemote)
                        .append(" ⚠").append(conflicts);
            }
            sb.append("\n").append(context.getString(R.string.sync_file_counts, localFileCount, remoteFileCount));
            sb.append("\n").append(context.getString(R.string.sync_plan_counts,
                    plannedUpload, plannedDownload, plannedDelete, plannedConflict, plannedSkip));
            if (message != null && !message.isEmpty()) {
                sb.append("\n").append(message);
            }
            return sb.toString();
        }
    }

    /**
     * Run a full synchronization
     */
    public static Result sync(final Context context) {
        return sync(context, null);
    }

    /**
     * Run a full synchronization
     *
     * @param listener optional callback that is informed about the current step
     */
    public static Result sync(final Context context, final ProgressListener listener) {
        final Result result = new Result();
        final AppSettings settings = AppSettings.get(context);

        final SyncLog log = new SyncLog(SyncLog.directoryFor(context));

        if (!settings.isWebDavConfigured()) {
            result.message = context.getString(R.string.sync_not_configured);
            log.append("skip", "", result.message);
            return result;
        }
        if (!settings.isSyncEnabled()) {
            result.message = context.getString(R.string.sync_disabled);
            log.append("skip", "", result.message);
            return result;
        }

        final File notebook = settings.getNotebookDirectory();
        if (!isWritable(notebook)) {
            result.message = context.getString(R.string.sync_notebook_not_writable, notebook.getAbsolutePath());
            log.append("error", "", result.message);
            return result;
        }
        final SyncStateStore store = new SyncStateStore(SyncStateStore.directoryFor(context));
        final SyncStateStore.State state = loadState(context, settings);
        if (state.deviceId == null || state.deviceId.isEmpty()) {
            state.deviceId = settings.getSyncDeviceId();
        }

        final SyncOptions options = new SyncOptions(settings.getSyncConflictPolicy(), settings.isSyncPropagateDeletions());
        options.includeHiddenFiles = settings.isSyncIncludeHiddenFiles();
        options.maxFileSize = settings.getSyncMaxFileSizeMb() > 0
                ? settings.getSyncMaxFileSizeMb() * 1024L * 1024L : -1;
        options.createSnapshot = settings.isSyncSnapshotEnabled();

        final WebDavClient client = new WebDavClient(
                buildBaseUrl(settings),
                settings.getWebDavUsername(),
                settings.getWebDavPassword(),
                settings.getWebDavTimeoutSeconds() * 1000);
        final WebDavStorage remote = new WebDavStorage(client);
        log.append("start", "", "remote=" + buildBaseUrl(settings));

        try {
            notifyProgress(listener, context.getString(R.string.sync_progress_listing));
            final Map<String, SyncEntry> localEntries = scanLocal(notebook, options);
            final Map<String, SyncEntry> remoteEntries = scanRemote(remote);
            result.localFileCount = localEntries.size();
            result.remoteFileCount = remoteEntries.size();
            for (final String path : remoteEntries.keySet()) {
                if (result.remoteFiles.size() < 100) {
                    result.remoteFiles.add(path);
                }
            }
            final StringBuilder remoteNames = new StringBuilder();
            for (final String path : result.remoteFiles) {
                if (remoteNames.length() > 0) {
                    remoteNames.append(", ");
                }
                remoteNames.append(path);
            }
            log.append("info", "", "local files: " + result.localFileCount
                    + ", remote files: " + result.remoteFileCount
                    + (result.remoteFiles.isEmpty() ? " (none)" : ": " + remoteNames));

            final SyncPlan plan = new SyncEngine().buildPlan(localEntries, remoteEntries, state.files, options);
            result.plannedUpload = plan.count(SyncAction.Type.UPLOAD);
            result.plannedDownload = plan.count(SyncAction.Type.DOWNLOAD);
            result.plannedDelete = plan.count(SyncAction.Type.DELETE_LOCAL) + plan.count(SyncAction.Type.DELETE_REMOTE);
            result.plannedConflict = plan.count(SyncAction.Type.CONFLICT);
            result.plannedSkip = plan.count(SyncAction.Type.SKIP);
            log.append("info", "", "plan: upload=" + result.plannedUpload + " download=" + result.plannedDownload
                    + " delete=" + result.plannedDelete + " conflict=" + result.plannedConflict
                    + " skip=" + result.plannedSkip);
            final String snapshotDir = options.createSnapshot ? ".markor/snapshots/" + ConflictResolver.timestamp(System.currentTimeMillis()) : null;

            int done = 0;
            for (final SyncAction action : plan.actions) {
                notifyProgress(listener, context.getString(R.string.sync_progress_files,
                        ++done, plan.actions.size()));
                try {
                    execute(action, notebook, remote, state, options, snapshotDir, result, log, settings);
                } catch (Exception e) {
                    final String error = describeError(context, e);
                    Log.w(TAG, "Sync action failed: " + action, e);
                    result.errors.add(action.path + ": " + error);
                    log.append("error", action.path, error);
                }
            }

            // Drop state of files that do not exist anymore
            state.files.keySet().retainAll(union(localEntries.keySet(), remoteEntries.keySet()));
            state.lastSyncMillis = System.currentTimeMillis();
            store.save(state);

            result.success = result.errors.isEmpty();
            result.message = result.success
                    ? context.getString(R.string.sync_done)
                    : context.getString(R.string.sync_errors, result.errors.size());
            log.append("sync", "", result.summary(context));
        } catch (Throwable e) {
            String error = describeError(context, e);
            if (error.contains("404")) {
                error = context.getString(R.string.sync_remote_not_found, buildBaseUrl(settings));
            }
            Log.w(TAG, "Synchronization failed", e);
            result.success = false;
            result.message = error;
            result.errors.add(error);
            log.append("error", "remote=" + buildBaseUrl(settings), error);
        }
        // The entries of this run, also shown in the result dialog
        try {
            final List<SyncLog.Entry> entries = log.read();
            final int from = Math.max(0, entries.size() - 30);
            for (int i = from; i < entries.size(); i++) {
                final SyncLog.Entry entry = entries.get(i);
                result.logLines.add(entry.type + " " + entry.path
                        + (entry.message != null && !entry.message.isEmpty() ? " - " + entry.message : ""));
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    /**
     * @return a readable description of an error, timeouts get a hint how to fix them
     */
    private static String describeError(final Context context, final Throwable e) {
        if (e instanceof java.net.SocketTimeoutException) {
            return context.getString(R.string.sync_timeout);
        }
        String message = e.getMessage();
        if (message == null || message.isEmpty()) {
            message = e.toString();
        }
        return message;
    }

    private static void notifyProgress(final ProgressListener listener, final String message) {
        if (listener != null && message != null) {
            try {
                listener.onProgress(message);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Check that the notebook directory can really be written to. File.canWrite() is not
     * reliable on Android with scoped storage, so a small test file is written instead.
     */
    public static boolean isWritable(final File directory) {
        try {
            if (!directory.exists() && !directory.mkdirs()) {
                return false;
            }
            final File test = new File(directory, ".markor-write-test");
            SyncUtil.writeFile(test, new byte[0]);
            //noinspection ResultOfMethodCallIgnored
            test.delete();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Load the synchronization baseline. Older versions stored it inside the notebook
     * directory, that file is taken over if it exists.
     */
    public static SyncStateStore.State loadState(final Context context, final AppSettings settings) {
        final SyncStateStore.State state = new SyncStateStore(SyncStateStore.directoryFor(context)).load();
        if (state.files.isEmpty()) {
            final SyncStateStore.State legacy = new SyncStateStore(settings.getAppDirectory()).load();
            if (!legacy.files.isEmpty()) {
                if (state.deviceId == null || state.deviceId.isEmpty()) {
                    state.deviceId = legacy.deviceId;
                }
                legacy.deviceId = state.deviceId;
                return legacy;
            }
        }
        return state;
    }

    /**
     * Build the full url of the notebook folder on the remote storage
     */
    public static String buildBaseUrl(final AppSettings settings) {
        final String url = settings.getWebDavUrl().trim();
        final String dir = settings.getWebDavRemoteDirectory().trim();
        if (dir.isEmpty()) {
            return url;
        }
        if (url.endsWith("/" + dir)) {
            return url;
        }
        return url.endsWith("/") ? url + dir : url + "/" + dir;
    }

    private static void execute(final SyncAction action, final File notebook, final WebDavStorage remote,
                                final SyncStateStore.State state, final SyncOptions options,
                                final String snapshotDir, final Result result, final SyncLog log,
                                final AppSettings settings) throws IOException {
        switch (action.type) {
            case UPLOAD: {
                final File file = new File(notebook, action.path);
                if (!file.exists()) {
                    return;
                }
                final byte[] data = SyncUtil.readFile(file);
                remote.write(action.path, data, action.remote != null ? action.remote.etag : null);
                final SyncStateEntry entry = stateOf(state, action.path);
                entry.localSize = data.length;
                entry.localLastModified = file.lastModified();
                entry.localHash = SyncUtil.sha256(data);
                entry.remoteSize = data.length;
                entry.remoteLastModified = System.currentTimeMillis();
                entry.remoteHash = entry.localHash;
                // Read back the entity tag, otherwise the next run could not detect remote changes
                entry.remoteEtag = remote.getEtag(action.path);
                // The local change was made on this device
                entry.localWriter = settings.getSyncDeviceName();
                entry.localWriterTime = System.currentTimeMillis();
                entry.remoteWriter = entry.localWriter;
                entry.remoteWriterTime = entry.localWriterTime;
                entry.remoteDeleted = false;
                entry.lastSyncMillis = System.currentTimeMillis();
                // Let other devices know who wrote this version
                writeWriterMeta(remote, action.path, entry.localHash, settings.getSyncDeviceId(),
                        entry.localWriter, entry.localWriterTime);
                result.uploaded++;
                log.append("upload", action.path, "");
                break;
            }
            case DOWNLOAD: {
                final byte[] data = remote.read(action.path);
                if (data == null) {
                    final String error = "not found on remote";
                    result.errors.add(action.path + ": " + error);
                    log.append("error", action.path, error);
                    return;
                }
                final File file = new File(notebook, action.path);
                final File parent = file.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                final SyncStateEntry previous = state.files.get(action.path);
                if (file.exists()) {
                    archiveHistory(settings, action.path, file,
                            previous != null ? previous.localWriter : settings.getSyncDeviceName());
                }
                SyncUtil.writeFile(file, data);
                final SyncStateEntry entry = stateOf(state, action.path);
                entry.localSize = data.length;
                entry.localLastModified = file.lastModified();
                entry.localHash = SyncUtil.sha256(data);
                entry.remoteSize = data.length;
                entry.remoteLastModified = action.remote != null ? action.remote.lastModified : System.currentTimeMillis();
                entry.remoteHash = entry.localHash;
                entry.remoteEtag = action.remote != null ? action.remote.etag : null;
                entry.remoteDeleted = false;
                // The content was written by the device that changed it on the remote side
                final SyncWriterMeta meta = readWriterMeta(remote, action.path);
                if (meta != null) {
                    entry.localWriter = meta.name != null && !meta.name.isEmpty() ? meta.name
                            : (meta.device != null ? meta.device : "");
                    entry.localWriterTime = meta.time > 0 ? meta.time : System.currentTimeMillis();
                } else {
                    entry.localWriter = entry.remoteWriter != null ? entry.remoteWriter : "";
                    entry.localWriterTime = entry.remoteWriterTime > 0 ? entry.remoteWriterTime : System.currentTimeMillis();
                }
                entry.remoteWriter = entry.localWriter;
                entry.remoteWriterTime = entry.localWriterTime;
                entry.lastSyncMillis = System.currentTimeMillis();
                result.downloaded++;
                log.append("download", action.path, "");
                break;
            }
            case DELETE_LOCAL: {
                final File file = new File(notebook, action.path);
                if (file.exists()) {
                    if (snapshotDir != null) {
                        snapshot(notebook, file, snapshotDir);
                    }
                    file.delete();
                }
                state.files.remove(action.path);
                result.deletedLocal++;
                log.append("delete-local", action.path, "deleted on remote");
                break;
            }
            case DELETE_REMOTE: {
                if (!remote.moveToTrash(action.path)) {
                    remote.delete(action.path);
                }
                state.files.remove(action.path);
                result.deletedRemote++;
                log.append("delete-remote", action.path, "deleted locally");
                break;
            }
            case CONFLICT: {
                resolveConflict(action, notebook, remote, state, options, result, log, settings);
                break;
            }
            case SKIP:
            default: {
                result.skipped++;
                if (action.local != null && action.remote != null) {
                    final SyncStateEntry entry = stateOf(state, action.path);
                    entry.localSize = action.local.size;
                    entry.localLastModified = action.local.lastModified;
                    entry.localHash = action.local.hash;
                    entry.remoteSize = action.remote.size;
                    entry.remoteLastModified = action.remote.lastModified;
                    if (action.remote.hasHash()) {
                        entry.remoteHash = action.remote.hash;
                    }
                    entry.remoteEtag = action.remote.etag;
                    entry.lastSyncMillis = System.currentTimeMillis();
                }
                break;
            }
        }
    }

    private static void resolveConflict(final SyncAction action, final File notebook, final WebDavStorage remote,
                                        final SyncStateStore.State state, final SyncOptions options,
                                        final Result result, final SyncLog log, final AppSettings settings) throws IOException {
        final File localFile = new File(notebook, action.path);
        final byte[] remoteData = remote.read(action.path);
        if (remoteData == null) {
            // The file was deleted on the remote side but there are unsynchronized local changes
            handleRemoteDeletionConflict(action, notebook, state, result, log, settings);
            return;
        }
        if (!localFile.exists()) {
            return;
        }
        final byte[] localData = SyncUtil.readFile(localFile);

        final ConflictResolver resolver = new ConflictResolver();
        final long now = System.currentTimeMillis();
        final ConflictResolver.Resolution resolution = resolver.resolve(
                action.path,
                new ConflictResolver.Version(ConflictResolver.SOURCE_LOCAL, localData,
                        action.local != null ? action.local.lastModified : localFile.lastModified()),
                new ConflictResolver.Version(ConflictResolver.SOURCE_REMOTE, remoteData,
                        action.remote != null ? action.remote.lastModified : now),
                now, settings.getSyncDeviceId(), options.conflictPolicy);

        result.conflicts++;
        result.conflictPaths.add(action.path);

        // Archive all versions that are not the main file
        for (final ConflictResolver.Archive archive : resolution.archives) {
            SyncUtil.writeFile(new File(notebook, archive.relativePath), archive.content);
        }
        // Conflict copies next to the main file, on both sides
        for (final ConflictResolver.ConflictCopy copy : resolution.conflictCopies) {
            SyncUtil.writeFile(new File(notebook, copy.localPath), copy.content);
            remote.write(copy.remotePath, copy.content, null);
        }
        // The winning version becomes the main file on both sides
        if (resolution.winnerContent != null) {
            final SyncStateEntry previous = state.files.get(action.path);
            if (localFile.exists()) {
                archiveHistory(settings, action.path, localFile,
                        previous != null ? previous.localWriter : settings.getSyncDeviceName());
            }
            SyncUtil.writeFile(localFile, resolution.winnerContent);
            remote.write(action.path, resolution.winnerContent, action.remote != null ? action.remote.etag : null);

            final SyncStateEntry entry = stateOf(state, action.path);
            final String hash = SyncUtil.sha256(resolution.winnerContent);
            entry.localSize = resolution.winnerContent.length;
            entry.localLastModified = localFile.lastModified();
            entry.localHash = hash;
            entry.remoteSize = resolution.winnerContent.length;
            entry.remoteLastModified = now;
            entry.remoteHash = hash;
            entry.remoteEtag = remote.getEtag(action.path);
            entry.remoteDeleted = false;
            if (ConflictResolver.SOURCE_LOCAL.equals(resolution.winnerSource)) {
                entry.localWriter = settings.getSyncDeviceName();
                entry.localWriterTime = now;
            } else {
                entry.localWriter = entry.remoteWriter != null ? entry.remoteWriter : "";
                entry.localWriterTime = entry.remoteWriterTime > 0 ? entry.remoteWriterTime : now;
            }
            entry.remoteWriter = entry.localWriter;
            entry.remoteWriterTime = entry.localWriterTime;
            entry.lastSyncMillis = now;
            writeWriterMeta(remote, action.path, hash, settings.getSyncDeviceId(),
                    entry.localWriter, entry.localWriterTime);
        }
        log.append("conflict", action.path, "resolved, kept both versions");
    }

    /**
     * Write the information about the author of a version to the remote storage,
     * so that other devices can tell who has changed a file last.
     */
    private static void writeWriterMeta(final WebDavStorage remote, final String path, final String hash,
                                         final String deviceId, final String deviceName, final long time) {
        try {
            final SyncWriterMeta meta = new SyncWriterMeta(hash, deviceId, deviceName, time);
            remote.write(SyncWriterMeta.metaPathFor(path), meta.toJson().getBytes("UTF-8"), null);
        } catch (Exception ignored) {
        }
    }

    /**
     * Read the information about the author of a version from the remote storage
     */
    private static SyncWriterMeta readWriterMeta(final WebDavStorage remote, final String path) {
        try {
            final byte[] data = remote.read(SyncWriterMeta.metaPathFor(path));
            return data != null ? SyncWriterMeta.fromJson(new String(data, "UTF-8")) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The file was deleted on the remote side, but the local version contains changes that
     * were not synchronized yet. The local content is kept, the deletion is recorded in the
     * conflict archive so that nothing gets lost silently.
     */
    private static void handleRemoteDeletionConflict(final SyncAction action, final File notebook,
                                                     final SyncStateStore.State state, final Result result,
                                                     final SyncLog log, final AppSettings settings) {
        final File localFile = new File(notebook, action.path);
        if (!localFile.exists()) {
            return;
        }
        final long now = System.currentTimeMillis();
        try {
            final byte[] localData = SyncUtil.readFile(localFile);
            final ConflictResolver.Archive archive = ConflictResolver.archive(action.path,
                    ConflictResolver.timestamp(now), "remote-deleted", settings.getSyncDeviceId(),
                    new ConflictResolver.Version(ConflictResolver.SOURCE_LOCAL, localData, localFile.lastModified()));
            SyncUtil.writeFile(new File(notebook, archive.relativePath), localData);
        } catch (Exception ignored) {
        }

        final SyncStateEntry entry = stateOf(state, action.path);
        entry.localSize = localFile.length();
        entry.localLastModified = localFile.lastModified();
        entry.localHash = SyncUtil.sha256(localFile);
        entry.remoteHash = null;
        entry.remoteEtag = null;
        entry.remoteDeleted = true;
        entry.localWriter = settings.getSyncDeviceName();
        entry.localWriterTime = now;
        entry.lastSyncMillis = now;

        result.conflicts++;
        result.conflictPaths.add(action.path);
        log.append("conflict", action.path, "deleted on remote, local changes kept");
    }

    /**
     * Store the current content of a file in the local version history
     */
    public static void archiveHistory(final AppSettings settings, final String relativePath,
                                      final File file, final String author) {
        try {
            final int maxVersions = settings.getSyncHistoryVersions();
            if (maxVersions <= 0 || file == null || !file.exists()) {
                return;
            }
            if (file.length() > SyncHistory.MAX_ARCHIVE_FILE_SIZE) {
                return;
            }
            final byte[] data = SyncUtil.readFile(file);
            if (data == null) {
                return;
            }
            final SyncHistory history = new SyncHistory(settings.getAppDirectory());
            history.archive(relativePath, data, System.currentTimeMillis(), author);
            history.prune(relativePath, maxVersions);
        } catch (Exception ignored) {
        }
    }

    /**
     * Copy a file into the snapshot folder before it gets deleted
     */
    private static void snapshot(final File notebook, final File file, final String snapshotDir) {
        try {
            final File target = new File(notebook, snapshotDir + "/" + SyncUtil.relativePath(notebook, file));
            final File parent = target.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            SyncUtil.writeFile(target, SyncUtil.readFile(file));
        } catch (Exception ignored) {
        }
    }

    private static SyncStateEntry stateOf(final SyncStateStore.State state, final String path) {
        SyncStateEntry entry = state.files.get(path);
        if (entry == null) {
            entry = new SyncStateEntry(path);
            state.files.put(path, entry);
        }
        return entry;
    }

    /**
     * Collect all files of the notebook directory
     */
    public static Map<String, SyncEntry> scanLocal(final File notebook, final SyncOptions options) {
        final Map<String, SyncEntry> entries = new LinkedHashMap<>();
        scanLocal(notebook, notebook, entries, options);
        return entries;
    }

    private static void scanLocal(final File root, final File dir, final Map<String, SyncEntry> entries,
                                  final SyncOptions options) {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children, Comparator.comparing(File::getName));
        for (final File child : children) {
            final String relative = SyncUtil.relativePath(root, child);
            if (SyncUtil.isExcluded(relative)) {
                continue;
            }
            final boolean inAppDirectory = relative.startsWith(AppSettings.APP_DIR_NAME + "/");
            if (!inAppDirectory && !options.includeHiddenFiles && SyncUtil.isHidden(child.getName())) {
                continue;
            }
            if (child.isDirectory()) {
                scanLocal(root, child, entries, options);
            } else if (child.isFile()) {
                if (options.maxFileSize > 0 && child.length() > options.maxFileSize) {
                    continue;
                }
                entries.put(relative, new SyncEntry(relative, child.length(), child.lastModified(),
                        SyncUtil.sha256(child), null));
            }
        }
    }

    /**
     * Collect all files of the remote storage.
     * <p>
     * Files with an entity tag can be checked without any transfer. For servers without
     * entity tag the hash of the last synchronization is reused as long as size and
     * modification time did not change, so that only changed files have to be downloaded.
     */
    public static Map<String, SyncEntry> scanRemote(final RemoteStorage remote) throws IOException {
        final Map<String, SyncEntry> entries = new LinkedHashMap<>();
        for (final SyncEntry entry : remote.list()) {
            // The content is deliberately not downloaded here just to calculate its hash.
            // Size, modification time and entity tag are enough to detect changes, and
            // downloading every file twice made the first synchronization time out on
            // slow connections.
            entries.put(entry.path, entry);
        }
        return entries;
    }

    private static List<String> union(final java.util.Collection<String> a, final java.util.Collection<String> b) {
        final List<String> result = new ArrayList<>(a);
        for (final String item : b) {
            if (!result.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }
}
