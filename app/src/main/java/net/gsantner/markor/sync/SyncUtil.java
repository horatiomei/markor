/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

/**
 * Small helpers shared by the sync implementation
 */
public class SyncUtil {
    /** Paths (relative to the notebook directory) that are never synchronized */
    public static final List<String> EXCLUDED_PATHS = Arrays.asList(
            ".markor/sync/",
            ".markor/snapshots/",
            ".markor/trash/",
            ".markor/history/",
            ".markor/meta/"
    );

    /**
     * Parse a value that may be stored as string or as number into seconds.
     * The WebDAV timeout is edited in a text preference which stores strings,
     * but restored backups or older versions may have written a number.
     *
     * @return the parsed value or the fallback if it cannot be parsed
     */
    public static int parseTimeoutSeconds(final Object value, final int fallback) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    public static String sha256(final byte[] data) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return toHex(digest.digest(data));
        } catch (Exception e) {
            return null;
        }
    }

    public static String sha256(final File file) {
        try (final InputStream is = new FileInputStream(file)) {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] buffer = new byte[16384];
            int read;
            while ((read = is.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return toHex(digest.digest());
        } catch (Exception e) {
            return null;
        }
    }

    private static String toHex(final byte[] bytes) {
        final StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (final byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /**
     * @return path of a file relative to the root, always with '/' as separator
     */
    public static String relativePath(final File root, final File file) {
        final String rootPath = root.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        if (filePath.startsWith(rootPath)) {
            filePath = filePath.substring(rootPath.length());
        }
        while (filePath.startsWith(File.separator)) {
            filePath = filePath.substring(1);
        }
        return filePath.replace(File.separatorChar, '/');
    }

    /**
     * @return true if the given relative path is excluded from synchronization
     */
    public static boolean isExcluded(final String relativePath) {
        if (relativePath == null) {
            return true;
        }
        for (final String excluded : EXCLUDED_PATHS) {
            if (relativePath.startsWith(excluded)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return true if the file or folder is hidden (name starts with a dot)
     */
    public static boolean isHidden(final String name) {
        return name.startsWith(".");
    }

    public static void writeFile(final File file, final byte[] data) throws IOException {
        final File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        try (final java.io.FileOutputStream fos = new java.io.FileOutputStream(file)) {
            fos.write(data);
        }
    }

    public static byte[] readFile(final File file) throws IOException {
        try (final InputStream is = new FileInputStream(file)) {
            final java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            final byte[] buffer = new byte[16384];
            int read;
            while ((read = is.read(buffer)) > 0) {
                bos.write(buffer, 0, read);
            }
            return bos.toByteArray();
        }
    }
}
