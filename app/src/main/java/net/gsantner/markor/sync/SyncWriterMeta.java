/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import com.google.gson.Gson;

/**
 * Metadata about the author of a file version.
 * <p>
 * The information is stored next to the file on the remote storage (as a small sidecar
 * file), so that other devices can tell who has changed a file last.
 */
public class SyncWriterMeta {
    /** Folder on the remote storage that holds the metadata files */
    public static final String META_DIR = ".markor/meta";

    /** Content hash of the version the metadata belongs to */
    public String hash;
    /** Id of the device that wrote the version */
    public String device;
    /** Readable name of the device that wrote the version */
    public String name;
    /** Time the version was written */
    public long time;

    public SyncWriterMeta() {
    }

    public SyncWriterMeta(final String hash, final String device, final String name, final long time) {
        this.hash = hash;
        this.device = device;
        this.name = name;
        this.time = time;
    }

    /**
     * @return path of the sidecar file of a content file, relative to the sync root
     */
    public static String metaPathFor(final String relativePath) {
        return META_DIR + "/" + relativePath + ".json";
    }

    public String toJson() {
        return new Gson().toJson(this);
    }

    public static SyncWriterMeta fromJson(final String json) {
        try {
            return new Gson().fromJson(json, SyncWriterMeta.class);
        } catch (Exception e) {
            return null;
        }
    }
}
