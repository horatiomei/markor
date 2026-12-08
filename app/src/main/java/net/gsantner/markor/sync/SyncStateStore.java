/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.gsantner.opoc.util.GsFileUtils;

import android.content.Context;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persistent state of the last synchronization, stored as json in the app directory
 */
public class SyncStateStore {
    public static final String STATE_FILE = "sync/state.json";
    /** Directory of the state inside the internal app storage (always writable) */
    public static final String STATE_DIRECTORY = "markor-sync";

    public static class State {
        public int version = 1;
        public String deviceId = "";
        public long lastSyncMillis = 0;
        public Map<String, SyncStateEntry> files = new LinkedHashMap<>();
    }

    private final File _file;
    private final Gson _gson = new GsonBuilder().setPrettyPrinting().create();

    public SyncStateStore(final File appDirectory) {
        _file = new File(appDirectory, STATE_FILE);
    }

    /**
     * @return the directory of the state in the internal app storage. It is used instead of the
     * notebook directory so that the baseline is available even when the notebook is not accessible.
     */
    public static File directoryFor(final Context context) {
        return new File(context.getFilesDir(), STATE_DIRECTORY);
    }

    public State load() {
        try {
            if (_file.exists()) {
                final String json = GsFileUtils.readTextFileFast(_file).first;
                final State state = _gson.fromJson(json, State.class);
                if (state != null) {
                    if (state.files == null) {
                        state.files = new LinkedHashMap<>();
                    }
                    return state;
                }
            }
        } catch (Exception ignored) {
        }
        return new State();
    }

    public void save(final State state) {
        try {
            final File parent = _file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            SyncUtil.writeFile(_file, _gson.toJson(state).getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }
}
