/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

/**
 * A single action of a synchronization plan
 */
public class SyncAction {
    public enum Type {
        UPLOAD,
        DOWNLOAD,
        DELETE_LOCAL,
        DELETE_REMOTE,
        CONFLICT,
        SKIP
    }

    public final Type type;
    public final String path;
    public final String reason;
    public final SyncEntry local;
    public final SyncEntry remote;

    public SyncAction(final Type type, final String path, final String reason,
                      final SyncEntry local, final SyncEntry remote) {
        this.type = type;
        this.path = path;
        this.reason = reason;
        this.local = local;
        this.remote = remote;
    }

    @Override
    public String toString() {
        return type + " " + path + " (" + reason + ")";
    }
}
