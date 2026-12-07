/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Local version history of the notebook files.
 * <p>
 * Every time the content of a file is replaced, the previous content is stored here.
 * The history is device local and is never synchronized - it is a safety net to be able
 * to get back to an earlier version of a note.
 */
public class SyncHistory {
    public static final String HISTORY_DIR = ".markor/history";
    public static final int DEFAULT_MAX_VERSIONS_PER_FILE = 10;
    /** Separator between the fields of an archived version file name */
    private static final char SEPARATOR = '~';
    /** Files bigger than this are not kept in the history */
    public static final long MAX_ARCHIVE_FILE_SIZE = 2 * 1024 * 1024;
    /** Number of hash characters that are stored in the name of an archived version */
    public static final int HASH_PREFIX_LENGTH = 8;

    /**
     * One archived version of a file
     */
    public static class Version {
        public final File file;
        public final long time;
        public final String device;
        public final String hash;

        public Version(final File file, final long time, final String device, final String hash) {
            this.file = file;
            this.time = time;
            this.device = device;
            this.hash = hash;
        }

        public String getName() {
            return file != null ? file.getName() : "";
        }
    }

    private final File _appDirectory;

    public SyncHistory(final File appDirectory) {
        _appDirectory = appDirectory;
    }

    /**
     * @return the folder that holds the archived versions of a file
     */
    public File getDirectory(final String relativePath) {
        return new File(_appDirectory, HISTORY_DIR + "/" + relativePath);
    }

    /**
     * Store a version of a file. Returns the created file or null on error.
     */
    public File archive(final String relativePath, final byte[] content, final long nowMillis,
                        final String deviceName) {
        try {
            final File dir = getDirectory(relativePath);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return null;
            }
            final String hash = SyncUtil.sha256(content);

            // Do not store the same content twice in a row (e.g. repeated saves).
            // The file name only holds the first characters of the hash, so compare those.
            final List<Version> existing = list(relativePath);
            if (!existing.isEmpty() && hash != null && !hash.isEmpty()) {
                final String prefix = hash.substring(0, Math.min(HASH_PREFIX_LENGTH, hash.length()));
                final Version newest = existing.get(0);
                if (newest.hash != null && newest.hash.equalsIgnoreCase(prefix)) {
                    return newest.file;
                }
            }

            // Fields are separated by '~', the device name may contain '-' itself
            final String name = ConflictResolver.timestamp(nowMillis) + "~" + sanitize(deviceName)
                    + "~" + (hash != null ? hash.substring(0, Math.min(HASH_PREFIX_LENGTH, hash.length())) : "unknown")
                    + extensionOf(relativePath);
            final File target = new File(dir, name);
            SyncUtil.writeFile(target, content);
            return target;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * @return all archived versions of a file, newest first
     */
    public List<Version> list(final String relativePath) {
        final List<Version> versions = new ArrayList<>();
        final File dir = getDirectory(relativePath);
        final File[] files = dir.listFiles();
        if (files == null) {
            return versions;
        }
        for (final File file : files) {
            if (!file.isFile()) {
                continue;
            }
            final String name = file.getName();
            String timePart = "";
            String device = "";
            String hash = "";
            final int sep = name.indexOf(SEPARATOR);
            if (sep > 0) {
                // <yyyyMMdd-HHmmss>~<device>~<hash><ext>
                timePart = name.substring(0, sep);
                final String rest = name.substring(sep + 1);
                final int sep2 = rest.indexOf(SEPARATOR);
                if (sep2 > 0) {
                    device = rest.substring(0, sep2);
                    hash = rest.substring(sep2 + 1);
                } else {
                    device = rest;
                }
            } else {
                // Legacy format: <yyyyMMdd-HHmmss>-<device>-<hash><ext>
                final int dash = name.indexOf('-');
                timePart = dash > 0 ? name.substring(0, dash) : "";
                final String rest = dash > 0 ? name.substring(dash + 1) : "";
                final int dash2 = rest.lastIndexOf('-');
                device = dash2 > 0 ? rest.substring(0, dash2) : "";
                hash = dash2 > 0 ? rest.substring(dash2 + 1) : "";
            }
            final int dot = hash.lastIndexOf('.');
            if (dot > 0) {
                hash = hash.substring(0, dot);
            }
            long time = 0;
            try {
                time = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                        .parse(timePart).getTime();
            } catch (Exception ignored) {
            }
            versions.add(new Version(file, time, device, hash));
        }
        versions.sort(Comparator.comparing((Version v) -> v.time).reversed());
        return versions;
    }

    /**
     * Remove old versions of a file, keeping at most maxVersions (newest ones)
     */
    public void prune(final String relativePath, final int maxVersions) {
        if (maxVersions <= 0) {
            return;
        }
        final List<Version> versions = list(relativePath);
        for (int i = maxVersions; i < versions.size(); i++) {
            final File file = versions.get(i).file;
            if (file != null) {
                file.delete();
            }
        }
    }

    /**
     * Copy an archived version back to the given file
     */
    public boolean restore(final Version version, final File target) {
        try {
            if (version == null || version.file == null || !version.file.exists()) {
                return false;
            }
            SyncUtil.writeFile(target, SyncUtil.readFile(version.file));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String extensionOf(final String relativePath) {
        final int slash = relativePath.lastIndexOf('/');
        final String name = slash >= 0 ? relativePath.substring(slash + 1) : relativePath;
        final int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    private static String sanitize(final String value) {
        if (value == null || value.isEmpty()) {
            return "device";
        }
        return value.replaceAll("[^A-Za-z0-9_.-]", "_");
    }
}
