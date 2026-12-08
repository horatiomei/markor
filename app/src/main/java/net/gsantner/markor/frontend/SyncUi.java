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
import net.gsantner.markor.model.AppSettings;
import net.gsantner.markor.sync.SyncLog;
import net.gsantner.markor.sync.SyncManager;
import net.gsantner.markor.sync.WebDavClient;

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
            final SyncManager.Result result = SyncManager.sync(activity);
            activity.runOnUiThread(() -> {
                try {
                    progress.dismiss();
                } catch (Exception ignored) {
                }
                showResult(activity, result);
            });
        }).start();
    }

    public static void showResult(final Activity activity, final SyncManager.Result result) {
        final StringBuilder message = new StringBuilder();
        message.append(result.summary());
        if (!result.conflictPaths.isEmpty()) {
            message.append("\n\n").append(activity.getString(R.string.sync_conflict_policy)).append(":");
            for (final String path : result.conflictPaths) {
                message.append("\n• ").append(path);
            }
        }
        if (!result.errors.isEmpty()) {
            message.append("\n\n");
            for (final String error : result.errors) {
                message.append("• ").append(error).append("\n");
            }
        }
        if (activity.getString(R.string.sync_disabled).equals(result.message)
                || activity.getString(R.string.sync_not_configured).equals(result.message)) {
            message.append("\n").append(activity.getString(R.string.sync_enable_hint));
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.sync_result_title)
                .setMessage(message.toString())
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /**
     * Show the log of the last synchronization runs
     */
    public static void showLog(final Activity activity) {
        final AppSettings settings = AppSettings.get(activity);
        final List<SyncLog.Entry> entries = new SyncLog(settings.getAppDirectory()).read();
        final StringBuilder text = new StringBuilder();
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
