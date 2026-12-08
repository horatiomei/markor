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
import java.io.FileOutputStream;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Log of the synchronization runs.
 * <p>
 * The log is stored in the private storage of the app (always writable). Every entry is
 * one json object on its own line and is appended to the file, so that writing an entry
 * never rewrites the whole file. Only when the file grows too big it is compacted, which
 * keeps the last entries and enforces the maximum number of entries.
 */
public class SyncLog {
    public static final String TAG = "SyncLog";
    /** Log file, one json object per line */
    public static final String LOG_FILE = "sync/log.txt";
    /** Log file of older versions, a json array. It is migrated automatically */
    public static final String LEGACY_LOG_FILE = "sync/log.json";
    /** Directory of the log inside the internal app storage (always writable) */
    public static final String LOG_DIRECTORY = "markor-sync";
    /** Maximum number of entries that are kept */
    private static final int MAX_ENTRIES = 500;
    /** Maximum size of the log file before it is compacted */
    private static final long MAX_SIZE = 256 * 1024;
    /** Number of entries that are kept in memory as a fallback */
    private static final int MEMORY_ENTRIES = 200;
    /** Serializes the writes to the log files of this process */
    private static final Object LOCK = new Object();
    private static final List<Entry> _memory = new ArrayList<>();

    public static class Entry {
        public long time;
        public String type = "";
        public String path = "";
        public String message = "";
    }

    private final File _file;
    private final Gson _gson = new GsonBuilder().create();
    private int _lineCount = 0;

    /**
     * @param appDirectory application data directory inside the notebook directory
     */
    public SyncLog(final File appDirectory) {
        _file = new File(appDirectory, LOG_FILE);
        synchronized (LOCK) {
            migrateLegacy();
            _lineCount = countLines(_file);
        }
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

    /**
     * Append an entry to the log
     */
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
            while (_memory.size() > MEMORY_ENTRIES) {
                _memory.remove(0);
            }
        }

        synchronized (LOCK) {
            try {
                final File parent = _file.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                final String line = _gson.toJson(entry) + "\n";
                try (final FileOutputStream fos = new FileOutputStream(_file, true)) {
                    fos.write(line.getBytes("UTF-8"));
                }
                _lineCount++;
                if (_lineCount > MAX_ENTRIES || _file.length() > MAX_SIZE) {
                    compact();
                }
            } catch (Exception e) {
                Log.w(TAG, "Could not write the synchronization log to " + _file, e);
            }
        }
    }

    /**
     * Rewrite the log file with the last entries only
     */
    private void compact() {
        try {
            final List<Entry> entries = readFile(_file);
            while (entries.size() > MAX_ENTRIES) {
                entries.remove(0);
            }
            final StringBuilder sb = new StringBuilder();
            for (final Entry entry : entries) {
                sb.append(_gson.toJson(entry)).append("\n");
            }
            SyncUtil.writeFile(_file, sb.toString().getBytes("UTF-8"));
            _lineCount = entries.size();
        } catch (Exception e) {
            Log.w(TAG, "Could not compact the synchronization log " + _file, e);
        }
    }

    /**
     * @return all entries of the log, newest last
     */
    public List<Entry> read() {
        final List<Entry> entries = new ArrayList<>();
        synchronized (LOCK) {
            entries.addAll(readFile(_file));
            final File parent = _file.getParentFile();
            if (parent != null) {
                entries.addAll(readLegacy(new File(parent, LEGACY_LOG_FILE)));
            }
        }
        // Entries that are only in memory (the file could not be written)
        synchronized (_memory) {
            for (final Entry entry : _memory) {
                if (!contains(entries, entry)) {
                    entries.add(entry);
                }
            }
        }
        Collections.sort(entries, (a, b) -> Long.compare(a.time, b.time));
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(0);
        }
        return entries;
    }

    /**
     * Read the log file, one json object per line
     */
    private List<Entry> readFile(final File file) {
        final List<Entry> entries = new ArrayList<>();
        try {
            if (!file.exists()) {
                return entries;
            }
            for (final String line : new String(SyncUtil.readFile(file), "UTF-8").split("\n")) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    final Entry entry = _gson.fromJson(line, Entry.class);
                    if (entry != null) {
                        entries.add(entry);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return entries;
    }

    /**
     * Read the log file of older versions (a json array)
     */
    private List<Entry> readLegacy(final File file) {
        try {
            if (!file.exists()) {
                return new ArrayList<>();
            }
            final Type type = new TypeToken<List<Entry>>() {
            }.getType();
            final List<Entry> entries = _gson.fromJson(new String(SyncUtil.readFile(file), "UTF-8"), type);
            return entries != null ? entries : new ArrayList<>();
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    /**
     * Move the log of older versions into the new format
     */
    private void migrateLegacy() {
        try {
            final File parent = _file.getParentFile();
            if (parent == null) {
                return;
            }
            final File legacy = new File(parent, LEGACY_LOG_FILE);
            if (!legacy.exists() || (_file.exists() && _file.length() > 0)) {
                return;
            }
            final List<Entry> entries = readLegacy(legacy);
            if (entries.isEmpty()) {
                legacy.delete();
                return;
            }
            final StringBuilder sb = new StringBuilder();
            for (final Entry entry : entries) {
                sb.append(_gson.toJson(entry)).append("\n");
            }
            SyncUtil.writeFile(_file, sb.toString().getBytes("UTF-8"));
            legacy.delete();
        } catch (Exception ignored) {
        }
    }

    private static int countLines(final File file) {
        try {
            if (!file.exists()) {
                return 0;
            }
            int count = 0;
            for (final String line : new String(SyncUtil.readFile(file), "UTF-8").split("\n")) {
                if (!line.trim().isEmpty()) {
                    count++;
                }
            }
            return count;
        } catch (Exception ignored) {
            return 0;
        }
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
