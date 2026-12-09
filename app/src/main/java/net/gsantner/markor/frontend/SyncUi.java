/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.frontend;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextUtils;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import net.gsantner.markor.R;
import net.gsantner.markor.activity.MainActivity;
import net.gsantner.markor.model.AppSettings;
import net.gsantner.markor.sync.SyncLog;
import net.gsantner.markor.sync.SyncManager;
import net.gsantner.markor.sync.SyncUtil;
import net.gsantner.markor.sync.WebDavClient;
import net.gsantner.markor.util.CrashCapture;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * User interface helpers for the synchronization
 */
public class SyncUi {

    /**
     * Run a synchronization and show the result
     */
    public static void runSync(final Activity activity) {
        final AlertDialog progress = new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.sync_running))
                .setCancelable(false)
                .show();
        new Thread(() -> {
            SyncManager.Result result;
            try {
                result = SyncManager.sync(activity, message -> activity.runOnUiThread(() -> {
                    try {
                        progress.setMessage(message);
                    } catch (Exception ignored) {
                    }
                }));
            } catch (Throwable e) {
                // Never leave the user without a result
                result = new SyncManager.Result();
                result.success = false;
                result.message = e.getMessage() != null ? e.getMessage() : e.toString();
                result.errors.add(result.message);
            }
            final SyncManager.Result syncResult = result;
            activity.runOnUiThread(() -> {
                try {
                    progress.dismiss();
                } catch (Exception ignored) {
                }
                // Show the files that were just downloaded right away
                refreshNotebook(activity);
                showResult(activity, syncResult);
            });
        }).start();
    }

    /**
     * Show a short summary of the run. The full details are in the synchronization log.
     */
    public static void showResult(final Activity activity, final SyncManager.Result result) {
        final StringBuilder message = new StringBuilder();
        message.append("↑").append(result.uploaded)
                .append(" ↓").append(result.downloaded)
                .append(" ✕").append(result.deletedLocal + result.deletedRemote)
                .append(" ⚠").append(result.conflicts);
        if (!result.errors.isEmpty()) {
            message.append("  ").append(activity.getString(R.string.sync_errors, result.errors.size()));
            final String first = result.errors.get(0);
            if (first != null && !first.isEmpty()) {
                message.append(": ").append(first.length() > 40 ? first.substring(0, 40) + "…" : first);
            }
        } else if (activity.getString(R.string.sync_disabled).equals(result.message)
                || activity.getString(R.string.sync_not_configured).equals(result.message)) {
            message.append("  ").append(result.message);
            message.append("\n").append(activity.getString(R.string.sync_enable_hint));
        } else if (!result.success && result.message != null && !result.message.isEmpty()) {
            message.append("  ").append(result.message);
        }
        Toast.makeText(activity, message.toString(), Toast.LENGTH_SHORT).show();
    }

    /**
     * Reload the file list of the notebook tab after a synchronization
     */
    private static void refreshNotebook(final Activity activity) {
        try {
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).reloadNotebook();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Show the log of the last synchronization runs
     */
    public static void showLog(final Activity activity) {
        final SyncLog log = new SyncLog(SyncLog.directoryFor(activity));
        final List<SyncLog.Entry> entries = log.read();
        final StringBuilder text = new StringBuilder();
        text.append(activity.getString(R.string.sync_log_location, log.getFile().getAbsolutePath()))
                .append("\n")
                .append(activity.getString(R.string.sync_log_entries, entries.size()))
                .append("\n\n");
        if (entries.isEmpty()) {
            text.append(activity.getString(R.string.sync_log_empty));
        } else {
            final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            for (int i = entries.size() - 1; i >= 0 && i > entries.size() - 101; i--) {
                final SyncLog.Entry entry = entries.get(i);
                text.append(format.format(new Date(entry.time)))
                        .append("  ").append(entry.type);
                if (!TextUtils.isEmpty(entry.path)) {
                    text.append("  ").append(entry.path);
                }
                if (!TextUtils.isEmpty(entry.message)) {
                    text.append("  (").append(entry.message).append(")");
                }
                text.append("\n");
            }
        }

        // Show the stack trace of the last crash, if there was one
        final java.io.File crashFile = CrashCapture.crashFile(activity);
        if (crashFile != null) {
            try {
                final String crash = new String(SyncUtil.readFile(crashFile), "UTF-8");
                if (!crash.trim().isEmpty()) {
                    text.append("\n").append(activity.getString(R.string.sync_crash_header)).append("\n");
                    text.append(crash.length() > 6000 ? crash.substring(crash.length() - 6000) : crash);
                }
            } catch (Exception ignored) {
            }
        }
        final TextView view = new TextView(activity);
        view.setPadding(32, 32, 32, 32);
        view.setText(text.toString());
        view.setTextIsSelectable(true);
        final ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(view);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.sync_log)
                .setView(scrollView)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /**
     * Test if the configured WebDAV server is reachable
     */
    public static void testWebDavConnection(final Activity activity) {
        final AppSettings settings = AppSettings.get(activity);
        if (!settings.isWebDavConfigured()) {
            Toast.makeText(activity, R.string.webdav_connection_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        final Toast toast = Toast.makeText(activity, R.string.webdav_testing_connection, Toast.LENGTH_SHORT);
        toast.show();
        new Thread(() -> {
            String message = "";
            boolean success = false;
            try {
                // Test the address as it was entered - the notebook folder on the server
                // may not exist yet and is created on the first synchronization.
                final WebDavClient client = new WebDavClient(
                        settings.getWebDavUrl(),
                        settings.getWebDavUsername(),
                        settings.getWebDavPassword(),
                        settings.getWebDavTimeoutSeconds() * 1000);
                client.testConnection();
                success = true;
            } catch (Exception e) {
                message = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final boolean ok = success;
            final String error = message;
            final String text = ok
                    ? activity.getString(R.string.webdav_connection_success)
                    : activity.getString(R.string.webdav_connection_failed)
                    + (TextUtils.isEmpty(error) ? "" : ": " + error)
                    + (error != null && error.toLowerCase().contains("digest")
                    ? "\n" + activity.getString(R.string.webdav_digest_not_supported) : "");
            activity.runOnUiThread(() -> Toast.makeText(activity, text, Toast.LENGTH_LONG).show());
        }).start();
    }
}
