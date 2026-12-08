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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * Log of the synchronization runs, stored as json in the app directory
 */
public class SyncLog {
    public static final String TAG = "SyncLog";
    public static final String LOG_FILE = "sync/log.json";
    /** Directory of the log inside the internal app storage (always writable) */
    public static final String LOG_DIRECTORY = "markor-sync";
    private static final int MAX_ENTRIES = 500;

    public static class Entry {
        public long time;
        public String type = "";
        public String path = "";
        public String message = "";
    }

    private static final List<Entry> _memory = new ArrayList<>();
    private final File _file;
    private final Gson _gson = new GsonBuilder().setPrettyPrinting().create();

    public SyncLog(final File appDirectory) {
        _file = new File(appDirectory, LOG_FILE);
    }

    /**
     * @return the directory of the log in the internal app storage. It is used instead of the
     * notebook directory so that the log is available even when the notebook is not accessible.
     */
    public static File directoryFor(final Context context) {
        return new File(context.getFilesDir(), LOG_DIRECTORY);
    }

    public File getFile() {
        return _file;
    }

    public void append(final String type, final String path, final String message) {
        final Entry entry = new Entry();
        entry.time = System.currentTimeMillis();
        entry.type = type != null ? type : "";
        entry.path = path != null ? path : "";
        entry.message = message != null ? message : "";
        // Keep the entries in memory as well, so that they are visible even if the
        // log file cannot be written (for example when the storage is not accessible)
        synchronized (_memory) {
            _memory.add(entry);
            while (_memory.size() > 200) {
                _memory.remove(0);
            }
        }
        try {
            final List<Entry> entries = read();
            entries.add(entry);
            while (entries.size() > MAX_ENTRIES) {
                entries.remove(0);
            }
            final File parent = _file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            SyncUtil.writeFile(_file, _gson.toJson(entries).getBytes("UTF-8"));
        } catch (Exception e) {
            Log.w(TAG, "Could not write the synchronization log to " + _file, e);
        }
    }

    public List<Entry> read() {
        final List<Entry> entries = new ArrayList<>();
        try {
            if (_file.exists()) {
                final Type type = new TypeToken<List<Entry>>() {
                }.getType();
                final List<Entry> stored = _gson.fromJson(new String(SyncUtil.readFile(_file), "UTF-8"), type);
                if (stored != null) {
                    entries.addAll(stored);
                }
            }
        } catch (Exception ignored) {
        }
        // Entries that are only in memory (the file could not be written)
        synchronized (_memory) {
            for (final Entry entry : _memory) {
                if (!contains(entries, entry)) {
                    entries.add(entry);
                }
            }
        }
        java.util.Collections.sort(entries, (a, b) -> Long.compare(a.time, b.time));
        return entries;
    }

    private static boolean contains(final List<Entry> entries, final Entry entry) {
        for (final Entry other : entries) {
            if (other.time == entry.time && other.type.equals(entry.type)
                    && other.path.equals(entry.path) && other.message.equals(entry.message)) {
                return true;
            }
        }
        return false;
    }
}
