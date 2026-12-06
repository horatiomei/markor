/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;

import net.gsantner.markor.model.AppSettings;

/**
 * Schedules the automatic synchronization
 */
public class SyncScheduler {
    private static final int JOB_ID = 0x4D41524B; // "MARK"
    /** Minimum time between two synchronizations triggered by a document save (in milliseconds) */
    public static final long SAVE_SYNC_DEBOUNCE_MS = 60 * 1000L;
    private static volatile long _lastRequestMillis = 0;

    /**
     * (Re)schedule the periodic synchronization job according to the current settings
     */
    public static void schedule(final Context context) {
        final AppSettings settings = AppSettings.get(context);
        final JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) {
            return;
        }
        try {
            scheduler.cancel(JOB_ID);
            if (!settings.isSyncEnabled() || !settings.isSyncAutoEnabled()) {
                return;
            }
            final int minutes = Math.max(15, settings.getSyncIntervalMinutes());
            final JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, SyncJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(false)
                    .setPeriodic(minutes * 60 * 1000L)
                    .build();
            scheduler.schedule(job);
        } catch (Exception ignored) {
        }
    }

    /**
     * Run a synchronization if the last one is older than the configured interval.
     * Used on app start so that changes of other devices are fetched soon.
     */
    public static void requestSyncIfDue(final Context context) {
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            final AppSettings settings = AppSettings.get(appContext);
            if (!settings.isSyncEnabled() || !settings.isSyncAutoEnabled() || !settings.isWebDavConfigured()) {
                return;
            }
            final SyncStateStore.State state = new SyncStateStore(settings.getAppDirectory()).load();
            final long interval = Math.max(15, settings.getSyncIntervalMinutes()) * 60 * 1000L;
            if (System.currentTimeMillis() - state.lastSyncMillis >= interval) {
                SyncManager.sync(appContext);
            }
        }).start();
    }

    /**
     * Request a synchronization after a document was saved. Requests that come in
     * too shortly after the last synchronization are ignored.
     */
    public static void requestSyncAfterSave(final Context context) {
        final Context appContext = context.getApplicationContext();
        final long now = System.currentTimeMillis();
        if (now - _lastRequestMillis < SAVE_SYNC_DEBOUNCE_MS) {
            return;
        }
        _lastRequestMillis = now;
        new Thread(() -> {
            final AppSettings settings = AppSettings.get(appContext);
            if (!settings.isSyncEnabled() || !settings.isSyncAutoEnabled() || !settings.isWebDavConfigured()) {
                return;
            }
            final SyncStateStore.State state = new SyncStateStore(settings.getAppDirectory()).load();
            if (System.currentTimeMillis() - state.lastSyncMillis < SAVE_SYNC_DEBOUNCE_MS) {
                return;
            }
            SyncManager.sync(appContext);
        }).start();
    }
}
