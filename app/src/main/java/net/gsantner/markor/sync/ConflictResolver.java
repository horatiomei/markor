/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Resolves conflicts, i.e. files that were modified on the local and on the remote side.
 * <p>
 * No version is ever thrown away: every version is archived and (depending on the policy)
 * additionally stored as a conflict copy next to the main file.
 */
public class ConflictResolver {

    public static final String CONFLICT_DIR = ".markor/conflicts";
    public static final String SOURCE_LOCAL = "local";
    public static final String SOURCE_REMOTE = "remote";

    /**
     * One version of a conflicting file
     */
    public static class Version {
        public final String source;
        public final byte[] content;
        public final long lastModified;

        public Version(final String source, final byte[] content, final long lastModified) {
            this.source = source;
            this.content = content;
            this.lastModified = lastModified;
        }
    }

    /**
     * A version that has to be stored in the archive folder
     */
    public static class Archive {
        public final String relativePath;
        public final byte[] content;

        public Archive(final String relativePath, final byte[] content) {
            this.relativePath = relativePath;
            this.content = content;
        }
    }

    /**
     * A conflict copy that has to be created next to the main file
     */
    public static class ConflictCopy {
        /** Path relative to the sync root (local file system) */
        public final String localPath;
        /** Path relative to the sync root (remote storage) */
        public final String remotePath;
        public final byte[] content;

        public ConflictCopy(final String localPath, final String remotePath, final byte[] content) {
            this.localPath = localPath;
            this.remotePath = remotePath;
            this.content = content;
        }
    }

    /**
     * The result of a conflict resolution
     */
    public static class Resolution {
        /** Source of the version that becomes the main file, null for MANUAL policy */
        public String winnerSource;
        /** Content of the version that becomes the main file */
        public byte[] winnerContent;
        /** Versions that are stored in the archive folder */
        public final List<Archive> archives = new ArrayList<>();
        /** Copies of the other version(s), stored next to the main file */
        public final List<ConflictCopy> conflictCopies = new ArrayList<>();
        /** true if the user has to decide which version to use */
        public boolean needsUserDecision;
    }

    public Resolution resolve(final String path, final Version local, final Version remote,
                               final long nowMillis, final String deviceId,
                               final SyncOptions.ConflictPolicy policy) {
        final Resolution resolution = new Resolution();
        final String timestamp = timestamp(nowMillis);

        if (policy == SyncOptions.ConflictPolicy.MANUAL) {
            resolution.needsUserDecision = true;
            resolution.archives.add(archive(path, timestamp, SOURCE_LOCAL, deviceId, local));
            resolution.archives.add(archive(path, timestamp, SOURCE_REMOTE, deviceId, remote));
            return resolution;
        }

        if (policy == SyncOptions.ConflictPolicy.NEWEST_WINS) {
            final boolean localIsNewer = local.lastModified >= remote.lastModified;
            final Version winner = localIsNewer ? local : remote;
            final Version loser = localIsNewer ? remote : local;
            resolution.winnerSource = winner.source;
            resolution.winnerContent = winner.content;
            resolution.archives.add(archive(path, timestamp, loser.source, deviceId, loser));
            return resolution;
        }

        // Default: KEEP_BOTH - local version stays the main file, remote version is kept as copy
        resolution.winnerSource = local.source;
        resolution.winnerContent = local.content;
        resolution.archives.add(archive(path, timestamp, SOURCE_REMOTE, deviceId, remote));

        final String copyName = conflictCopyName(path, timestamp, SOURCE_REMOTE);
        resolution.conflictCopies.add(new ConflictCopy(copyName, copyName, remote.content));
        return resolution;
    }

    /**
     * Build the name of a conflict copy, e.g. notes/todo.md -> notes/todo.conflict-20261206-151500-remote.md
     */
    public static String conflictCopyName(final String path, final String timestamp, final String source) {
        final int slash = path.lastIndexOf('/');
        final String dir = slash >= 0 ? path.substring(0, slash + 1) : "";
        final String name = slash >= 0 ? path.substring(slash + 1) : path;
        final int dot = name.lastIndexOf('.');
        final String base = dot > 0 ? name.substring(0, dot) : name;
        final String ext = dot > 0 ? name.substring(dot) : "";
        return dir + base + ".conflict-" + timestamp + "-" + source + ext;
    }

    /**
     * Build the archive path of a version, e.g. notes/todo.md -> .markor/conflicts/notes/todo.md/20261206-151500-remote-phone.md
     */
    public static Archive archive(final String path, final String timestamp, final String source,
                                  final String deviceId, final Version version) {
        final int slash = path.lastIndexOf('/');
        final String name = slash >= 0 ? path.substring(slash + 1) : path;
        final int dot = name.lastIndexOf('.');
        final String base = dot > 0 ? name.substring(0, dot) : name;
        final String ext = dot > 0 ? name.substring(dot) : "";
        final String device = deviceId != null && !deviceId.isEmpty() ? deviceId : "device";
        final String relativePath = CONFLICT_DIR + "/" + path + "/" + timestamp + "-" + source + "-" + device + ext;
        return new Archive(relativePath, version.content);
    }

    public static String timestamp(final long millis) {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(millis));
    }
}
