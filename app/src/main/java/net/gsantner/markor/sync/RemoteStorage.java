/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.io.IOException;
import java.util.List;

/**
 * Minimal remote storage abstraction (WebDAV implementation).
 * All paths are relative to the sync root and use '/' as separator.
 */
public interface RemoteStorage {
    /**
     * List all files available in the remote storage
     */
    List<SyncEntry> list() throws IOException;

    /**
     * Read the content of a remote file
     */
    byte[] read(final String path) throws IOException;

    /**
     * Create or update a remote file.
     *
     * @param path         relative path of the file
     * @param data         new content
     * @param ifMatchEtag  etag of the known remote version, may be null
     */
    void write(final String path, final byte[] data, final String ifMatchEtag) throws IOException;

    /**
     * Delete a remote file
     */
    void delete(final String path) throws IOException;

    /**
     * Create all missing parent directories of a path
     */
    void mkdirs(final String path) throws IOException;

    /**
     * Release all resources of this storage
     */
    void close();
}
