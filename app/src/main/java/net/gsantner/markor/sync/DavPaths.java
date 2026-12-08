/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;

/**
 * Converts the href of a WebDAV resource into a path relative to the sync root.
 * Pure java so that it can be unit tested.
 */
public class DavPaths {

    /**
     * @param href     href of the resource, absolute or relative, possibly percent encoded
     * @param basePath path of the sync root on the server, for example "/dav/markor"
     * @return the path relative to the sync root, without leading or trailing slash
     */
    public static String relativeTo(final String href, final String basePath) {
        if (href == null) {
            return null;
        }
        String path = href.trim();
        if (path.isEmpty()) {
            return "";
        }

        // Remove scheme and host
        final int schemeIndex = path.indexOf("://");
        if (schemeIndex >= 0) {
            final int pathIndex = path.indexOf('/', schemeIndex + 3);
            path = pathIndex >= 0 ? path.substring(pathIndex) : "/";
        }

        // Remove query and fragment
        final int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        final int fragment = path.indexOf('#');
        if (fragment >= 0) {
            path = path.substring(0, fragment);
        }

        path = decode(path);

        // Remove the sync root from the beginning
        if (basePath != null && !basePath.isEmpty()) {
            final String base = normalize(basePath);
            if (path.equals(base)) {
                path = "";
            } else if (path.startsWith(base + "/")) {
                path = path.substring(base.length() + 1);
            }
        }

        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String normalize(final String path) {
        String result = path.trim();
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return "/" + result;
    }

    /**
     * Decode percent encoded characters. In contrast to {@link URLDecoder} a plus sign
     * stays a plus sign, because it is a valid character inside a file name.
     */
    public static String decode(final String path) {
        if (path == null || path.indexOf('%') < 0) {
            return path;
        }
        try {
            final StringBuilder sb = new StringBuilder();
            final byte[] buffer = new byte[path.length()];
            int length = 0;
            for (int i = 0; i < path.length(); i++) {
                final char c = path.charAt(i);
                if (c == '%' && i + 2 < path.length()) {
                    final int high = Character.digit(path.charAt(i + 1), 16);
                    final int low = Character.digit(path.charAt(i + 2), 16);
                    if (high >= 0 && low >= 0) {
                        buffer[length++] = (byte) ((high << 4) + low);
                        i += 2;
                        continue;
                    }
                }
                if (length > 0) {
                    sb.append(new String(buffer, 0, length, "UTF-8"));
                    length = 0;
                }
                sb.append(c);
            }
            if (length > 0) {
                sb.append(new String(buffer, 0, length, "UTF-8"));
            }
            return sb.toString();
        } catch (UnsupportedEncodingException | OutOfMemoryError e) {
            return path;
        }
    }
}
