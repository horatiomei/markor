/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.util;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

import androidx.fragment.app.FragmentManager;

import net.gsantner.markor.R;
import net.gsantner.markor.format.ActionButtonBase;
import net.gsantner.markor.frontend.filebrowser.MarkorFileBrowserFactory;
import net.gsantner.markor.model.AppSettings;
import net.gsantner.markor.sync.SyncManager;
import net.gsantner.markor.sync.SyncUtil;
import net.gsantner.markor.sync.WebDavClient;
import net.gsantner.opoc.frontend.filebrowser.GsFileBrowserOptions;
import net.gsantner.opoc.util.GsBackupUtils;
import net.gsantner.opoc.util.GsFileUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class BackupUtils extends GsBackupUtils {

    public static final String TARGET_LOCAL = "local";
    public static final String TARGET_WEBDAV = "webdav";
    public static final String BACKUP_ZIP_SETTINGS = "settings.json";
    public static final String BACKUP_ZIP_NOTEBOOK = "notebook/";

    public static void showBackupSelectFromDialog(final Context context, final FragmentManager manager) {
        if (TARGET_WEBDAV.equals(AppSettings.get(context).getBackupTarget())) {
            showBackupSelectFromWebDavDialog(context);
            return;
        }
        if (context instanceof Activity) {
            final Activity activity = (Activity) context;

            MarkorFileBrowserFactory.showFileDialog(
                    new GsFileBrowserOptions.SelectionListenerAdapter() {
                        @Override
                        public void onFsViewerConfig(GsFileBrowserOptions.Options dopt) {
                            dopt.rootFolder = AppSettings.get(context).getNotebookDirectory();
                            dopt.titleText = R.string.select;
                        }

                        @Override
                        public void onFsViewerSelected(String request, File file, final Integer lineNumber) {
                            loadBackup(context, file);
                        }
                    }, manager, activity,
                    (c, file) -> file != null && file.exists() && isBackupFile(file)
            );
        }
    }

    public static void showBackupWriteToDialog(final Context context, final FragmentManager manager) {
        if (TARGET_WEBDAV.equals(AppSettings.get(context).getBackupTarget())) {
            showBackupWriteToWebDavDialog(context);
            return;
        }
        if (context instanceof Activity) {
            final Activity activity = (Activity) context;

            MarkorFileBrowserFactory.showFolderDialog(
                    new GsFileBrowserOptions.SelectionListenerAdapter() {
                        @Override
                        public void onFsViewerConfig(GsFileBrowserOptions.Options dopt) {
                            dopt.rootFolder = AppSettings.get(context).getNotebookDirectory();
                            dopt.titleText = R.string.select_folder;
                        }

                        @Override
                        public void onFsViewerSelected(String request, File dir, final Integer lineNumber) {
                            makeBackup(context, getPrefNamesToBackup(), generateBackupFilepath(context, dir));
                        }
                    }, manager, activity
            );
        }
    }

    public static List<String> getPrefNamesToBackup() {
        List<String> prefs = GsBackupUtils.getPrefNamesToBackup();
        prefs.add(ActionButtonBase.ACTION_ORDER_PREF_NAME);
        return prefs;
    }

    // ------------------------------------------------------------------------------------------
    // Backup and restore via WebDAV
    // ------------------------------------------------------------------------------------------

    public static void showBackupWriteToWebDavDialog(final Context context) {
        final AppSettings settings = AppSettings.get(context);
        if (!settings.isWebDavConfigured()) {
            Toast.makeText(context, R.string.webdav_connection_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            String error = "";
            boolean success = false;
            try {
                final File backup = createBackupFile(context);
                final String remotePath = settings.getWebDavBackupFolder() + "/" + backup.getName();
                final WebDavClient client = createWebDavClient(settings);
                client.mkdirs(settings.getWebDavBackupFolder());
                client.put(remotePath, SyncUtil.readFile(backup), null);
                success = true;
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final boolean ok = success;
            final String message = error;
            showToast(context, ok ? context.getString(R.string.backup_uploaded)
                    : context.getString(R.string.failed_to_create_backup) + ": " + message);
        }).start();
    }

    public static void showBackupSelectFromWebDavDialog(final Context context) {
        final AppSettings settings = AppSettings.get(context);
        if (!settings.isWebDavConfigured()) {
            Toast.makeText(context, R.string.webdav_connection_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            final List<String> names = new ArrayList<>();
            String error = "";
            try {
                final WebDavClient client = createWebDavClient(settings);
                for (final WebDavClient.DavItem item : client.list(settings.getWebDavBackupFolder())) {
                    if (!item.collection && item.path.contains("/") && isBackupName(item.path)) {
                        names.add(item.path.substring(item.path.lastIndexOf('/') + 1));
                    }
                }
                Collections.sort(names, Collections.reverseOrder());
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String message = error;
            final List<String> items = names;
            if (context instanceof Activity) {
                ((Activity) context).runOnUiThread(() -> {
                    if (!items.isEmpty()) {
                        new AlertDialog.Builder(context)
                                .setTitle(R.string.restore_settings)
                                .setItems(items.toArray(new String[0]), (dialog, which) ->
                                        restoreFromWebDav(context, items.get(which)))
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                    } else {
                        showToast(context, TextUtils_isEmpty(message)
                                ? context.getString(R.string.sync_log_empty)
                                : context.getString(R.string.webdav_connection_failed) + ": " + message);
                    }
                });
            }
        }).start();
    }

    private static void restoreFromWebDav(final Context context, final String name) {
        new Thread(() -> {
            String error = "";
            boolean success = false;
            try {
                final AppSettings settings = AppSettings.get(context);
                final WebDavClient client = createWebDavClient(settings);
                final byte[] data = client.get(settings.getWebDavBackupFolder() + "/" + name);
                if (data == null) {
                    error = "File not found";
                } else {
                    final File target = new File(context.getCacheDir(), name);
                    SyncUtil.writeFile(target, data);
                    loadBackup(context, target);
                    success = true;
                }
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final boolean ok = success;
            final String message = error;
            showToast(context, ok ? context.getString(R.string.backup_downloaded)
                    : context.getString(R.string.failed_to_restore_settings_from_backup) + ": " + message);
        }).start();
    }

    private static WebDavClient createWebDavClient(final AppSettings settings) {
        return new WebDavClient(
                SyncManager.buildBaseUrl(settings),
                settings.getWebDavUsername(),
                settings.getWebDavPassword(),
                settings.getWebDavTimeoutSeconds() * 1000);
    }

    // ------------------------------------------------------------------------------------------
    // Backup files
    // ------------------------------------------------------------------------------------------

    /**
     * Create a backup file. Depending on the settings this is either a plain json file
     * with the settings or a zip file that also contains the notebook directory.
     */
    public static File createBackupFile(final Context context) {
        final AppSettings settings = AppSettings.get(context);
        final File cache = context.getCacheDir();
        final String name = GsFileUtils.getFilenameWithTimestamp("BACKUP_markor", null,
                settings.isBackupIncludeNotebook() ? ".zip" : ".json");
        final File target = new File(cache, name);
        if (settings.isBackupIncludeNotebook()) {
            createBackupZip(context, target);
        } else {
            GsBackupUtils.makeBackup(context, getPrefNamesToBackup(), target);
        }
        return target;
    }

    private static void createBackupZip(final Context context, final File target) {
        final File settingsJson = new File(context.getCacheDir(), "BACKUP_markor_settings.json");
        GsBackupUtils.makeBackup(context, getPrefNamesToBackup(), settingsJson);
        try (final ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
            zos.putNextEntry(new ZipEntry(BACKUP_ZIP_SETTINGS));
            zos.write(GsFileUtils.readTextFileFast(settingsJson).first.getBytes("UTF-8"));
            zos.closeEntry();

            final File notebook = AppSettings.get(context).getNotebookDirectory();
            addDirectoryToZip(zos, notebook, notebook);
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            settingsJson.delete();
        }
    }

    private static void addDirectoryToZip(final ZipOutputStream zos, final File root, final File dir) throws Exception {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        java.util.Arrays.sort(children, Comparator.comparing(File::getName));
        for (final File child : children) {
            final String relative = SyncUtil.relativePath(root, child);
            if (relative.startsWith(".markor/sync/") || relative.startsWith(".markor/snapshots/")
                    || relative.startsWith(".markor/trash/")) {
                continue;
            }
            if (child.isDirectory()) {
                addDirectoryToZip(zos, root, child);
            } else if (child.isFile()) {
                zos.putNextEntry(new ZipEntry(BACKUP_ZIP_NOTEBOOK + relative));
                try (final InputStream is = new FileInputStream(child)) {
                    copy(is, zos);
                }
                zos.closeEntry();
            }
        }
    }

    private static void copy(final InputStream is, final OutputStream os) throws Exception {
        final byte[] buffer = new byte[16384];
        int read;
        while ((read = is.read(buffer)) > 0) {
            os.write(buffer, 0, read);
        }
    }

    /**
     * Restore a backup file. Json files only contain the settings, zip files also the notebook.
     */
    public static void loadBackup(final Context context, final File backupFile) {
        if (backupFile != null && backupFile.getName().toLowerCase().endsWith(".zip")) {
            loadBackupFromZip(context, backupFile);
            return;
        }
        // Restore from a sanitized copy, the original backup file is not modified
        final File sanitized = new File(context.getCacheDir(), "restore-settings.json");
        try (final InputStream in = new FileInputStream(backupFile);
             final OutputStream out = new FileOutputStream(sanitized)) {
            copy(in, out);
        } catch (Exception e) {
            e.printStackTrace();
        }
        sanitizeSettingsJson(context, sanitized);
        GsBackupUtils.loadBackup(context, sanitized);
    }

    /**
     * Older versions stored some preferences with a type that the preference
     * user interface cannot read back (the WebDAV timeout as a number instead
     * of a string). Restoring such a backup crashed the settings with a
     * ClassCastException, so coerce the known keys to their expected type.
     */
    private static void sanitizeSettingsJson(final Context context, final File settingsJson) {
        try {
            final JSONObject json = new JSONObject(GsFileUtils.readTextFileFast(settingsJson).first);
            final String timeoutKey = AppSettings.get(context).rstr(R.string.pref_key__webdav_timeout_seconds);
            boolean changed = false;
            for (final Iterator<String> prefNames = json.keys(); prefNames.hasNext(); ) {
                final JSONObject pref = json.optJSONObject(prefNames.next());
                if (pref == null) {
                    continue;
                }
                final Object value = pref.opt(timeoutKey);
                if (value != null && !(value instanceof String)) {
                    pref.put(timeoutKey, String.valueOf(value));
                    changed = true;
                }
            }
            if (changed) {
                try (final OutputStream out = new FileOutputStream(settingsJson)) {
                    out.write(json.toString().getBytes("UTF-8"));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void loadBackupFromZip(final Context context, final File zipFile) {
        final File extractDir = new File(context.getCacheDir(), "markor-restore-" + System.currentTimeMillis());
        try (final ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                final File target = new File(extractDir, entry.getName());
                if (entry.isDirectory()) {
                    target.mkdirs();
                    continue;
                }
                final File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                try (final OutputStream os = new FileOutputStream(target)) {
                    copy(zis, os);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(context, R.string.failed_to_restore_settings_from_backup, Toast.LENGTH_SHORT).show();
            return;
        }

        // Restore the notebook, keep a snapshot of the current content
        final AppSettings settings = AppSettings.get(context);
        final File notebook = settings.getNotebookDirectory();
        final File snapshot = new File(settings.getAppDirectory(),
                "snapshots/restore-" + net.gsantner.markor.sync.ConflictResolver.timestamp(System.currentTimeMillis()));
        final File extractedNotebook = new File(extractDir, "notebook");
        if (extractedNotebook.isDirectory()) {
            copyDirectory(extractedNotebook, notebook, snapshot);
        }

        final File settingsJson = new File(extractDir, BACKUP_ZIP_SETTINGS);
        if (settingsJson.exists()) {
            sanitizeSettingsJson(context, settingsJson);
            GsBackupUtils.loadBackup(context, settingsJson); // Restores the settings and restarts the app
        } else {
            Toast.makeText(context, R.string.failed_to_restore_settings_from_backup, Toast.LENGTH_SHORT).show();
        }
    }

    private static void copyDirectory(final File source, final File target, final File snapshot) {
        final File[] children = source.listFiles();
        if (children == null) {
            return;
        }
        for (final File child : children) {
            final File targetFile = new File(target, SyncUtil.relativePath(source, child));
            if (child.isDirectory()) {
                targetFile.mkdirs();
                copyDirectory(child, target, snapshot);
            } else if (child.isFile()) {
                final File parent = targetFile.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                if (targetFile.exists()) {
                    final File snapshotFile = new File(snapshot, SyncUtil.relativePath(target, targetFile));
                    final File snapshotParent = snapshotFile.getParentFile();
                    if (snapshotParent != null) {
                        snapshotParent.mkdirs();
                    }
                    try {
                        SyncUtil.writeFile(snapshotFile, SyncUtil.readFile(targetFile));
                    } catch (Exception ignored) {
                    }
                }
                try {
                    SyncUtil.writeFile(targetFile, SyncUtil.readFile(child));
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static boolean isBackupFile(final File file) {
        final String name = file.getName().toLowerCase();
        return name.endsWith(".json") || name.endsWith(".zip");
    }

    private static boolean isBackupName(final String path) {
        final String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase();
        return name.startsWith("backup_") && (name.endsWith(".json") || name.endsWith(".zip"));
    }

    private static void showToast(final Context context, final String message) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }

    private static boolean TextUtils_isEmpty(final String value) {
        return value == null || value.isEmpty();
    }
}
