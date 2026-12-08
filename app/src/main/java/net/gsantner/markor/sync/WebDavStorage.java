/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import android.util.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remote storage implementation on top of a WebDAV server
 */
public class WebDavStorage implements RemoteStorage {
    public static final String TAG = "WebDavStorage";
    private final WebDavClient _client;

    public WebDavStorage(final WebDavClient client) {
        _client = client;
    }

    public WebDavClient getClient() {
        return _client;
    }

    @Override
    public List<SyncEntry> list() throws IOException {
        final Map<String, SyncEntry> entries = new LinkedHashMap<>();
        // One request for the whole tree is much faster than one request per folder,
        // but not every server supports it. Fall back to the recursive listing then.
        try {
            for (final WebDavClient.DavItem item : _client.list("", "infinity")) {
                addEntry(item, entries);
            }
            return new ArrayList<>(entries.values());
        } catch (IOException e) {
            Log.w(TAG, "Depth infinity is not supported, listing folder by folder: " + e.getMessage());
        }
        collect("", entries);
        return new ArrayList<>(entries.values());
    }

    private void addEntry(final WebDavClient.DavItem item, final Map<String, SyncEntry> entries) {
        if (item.path.isEmpty() || item.collection || SyncUtil.isExcluded(item.path)) {
            return;
        }
        entries.put(item.path, new SyncEntry(item.path, item.size, item.lastModified, null, item.etag));
    }

    private void collect(final String path, final Map<String, SyncEntry> entries) throws IOException {
        for (final WebDavClient.DavItem item : _client.list(path)) {
            if (item.path.isEmpty() || SyncUtil.isExcluded(item.path)) {
                continue;
            }
            if (item.collection) {
                try {
                    collect(item.path, entries);
                } catch (IOException e) {
                    // A single folder that cannot be listed must not abort the whole sync
                    Log.w(TAG, "Could not list " + item.path + ": " + e.getMessage());
                }
            } else {
                addEntry(item, entries);
            }
        }
    }

    @Override
    public byte[] read(final String path) throws IOException {
        return _client.get(path);
    }

    @Override
    public void write(final String path, final byte[] data, final String ifMatchEtag) throws IOException {
        mkdirs(parentOf(path));
        _client.put(path, data, ifMatchEtag);
    }

    @Override
    public void delete(final String path) throws IOException {
        _client.delete(path);
    }

    @Override
    public void mkdirs(final String path) throws IOException {
        _client.mkdirs(path);
    }

    @Override
    public void close() {
    }

    /**
     * @return the entity tag of a remote file or null if the server does not provide one
     */
    public String getEtag(final String path) throws IOException {
        return _client.getEtag(path);
    }

    /**
     * Move a file into a remote trash folder, so that deleted files can be restored
     */
    public boolean moveToTrash(final String path) throws IOException {
        return _client.move(path, ".markor/trash/" + path);
    }

    private static String parentOf(final String path) {
        final int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : "";
    }
}
