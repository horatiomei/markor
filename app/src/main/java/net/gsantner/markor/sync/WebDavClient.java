/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import android.util.Base64;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Small WebDAV client (PROPFIND, GET, PUT, DELETE, MKCOL, MOVE) with basic authentication.
 * <p>
 * Implemented on top of {@link HttpURLConnection} to avoid additional dependencies.
 */
public class WebDavClient {
    public static final String TAG = "WebDavClient";
    /** HTTP status code for "method not allowed" (not defined in HttpURLConnection) */
    public static final int HTTP_METHOD_NOT_ALLOWED = 405;

    /**
     * A single resource of the remote storage
     */
    public static class DavItem {
        public final String path;
        public final boolean collection;
        public final long size;
        public final long lastModified;
        public final String etag;

        public DavItem(final String path, final boolean collection, final long size, final long lastModified, final String etag) {
            this.path = path;
            this.collection = collection;
            this.size = size;
            this.lastModified = lastModified;
            this.etag = etag;
        }
    }

    private final String _baseUrl;
    private final String _basePath;
    private final String _authorization;
    private final int _timeoutMs;

    public WebDavClient(final String baseUrl, final String username, final String password, final int timeoutMs) {
        _baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        _basePath = urlPathOf(_baseUrl);
        _authorization = "Basic " + Base64.encodeToString(
                ((username != null ? username : "") + ":" + (password != null ? password : ""))
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        _timeoutMs = timeoutMs > 0 ? timeoutMs : 20000;
    }

    public String getBaseUrl() {
        return _baseUrl;
    }

    /**
     * Check if the server is reachable and the credentials are valid.
     * <p>
     * Some servers require a trailing slash on the collection url, so that variant is
     * tried as well. The error of the last attempt is reported to the user.
     */
    public void testConnection() throws IOException {
        IOException lastError = null;
        for (final String candidate : new String[]{_baseUrl, _baseUrl + "/"}) {
            final HttpURLConnection con = openConnection(candidate, "PROPFIND");
            con.setRequestProperty("Depth", "0");
            con.setDoOutput(true);
            writeBody(con, propfindBody());
            final int code = con.getResponseCode();
            final String challenge = con.getHeaderField("WWW-Authenticate");
            final String body = readBody(con, code >= 400 ? con.getErrorStream() : con.getInputStream());
            con.disconnect();
            if (code < 400) {
                return;
            }
            lastError = describeError(candidate, code, challenge, body);
            if (code != HttpURLConnection.HTTP_NOT_FOUND && code != HttpURLConnection.HTTP_BAD_METHOD
                    && code != HttpURLConnection.HTTP_UNAUTHORIZED && code != 403) {
                break; // No point in trying other variants
            }
        }
        throw lastError != null ? lastError : new IOException("Connection failed");
    }

    /**
     * Build an error message that tells the user what to check
     */
    private IOException describeError(final String url, final int code, final String challenge, final String body) {
        final StringBuilder sb = new StringBuilder();
        sb.append("HTTP ").append(code);
        if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == 403) {
            sb.append(" - authentication failed");
            if (challenge != null && challenge.toLowerCase().contains("digest")) {
                sb.append(" (server requires Digest authentication)");
            }
            sb.append(" [").append(url).append("]");
        } else if (code == HttpURLConnection.HTTP_NOT_FOUND) {
            sb.append(" - address not found [").append(url).append("]");
        } else if (code == HttpURLConnection.HTTP_BAD_METHOD) {
            sb.append(" - server does not allow PROPFIND [").append(url).append("]");
        } else if (body != null && !body.isEmpty()) {
            sb.append(" - ").append(body.length() > 200 ? body.substring(0, 200) : body);
        }
        return new IOException(sb.toString());
    }

    /**
     * List the direct children of a collection
     */
    public List<DavItem> list(final String path) throws IOException {
        final List<DavItem> items = new ArrayList<>();
        IOException lastError = null;
        // Some servers only accept collections with a trailing slash, others without
        for (final String url : urlVariants(path)) {
            final HttpURLConnection con = openConnection(url, "PROPFIND");
            con.setRequestProperty("Depth", "1");
            con.setDoOutput(true);
            writeBody(con, propfindBody());
            final int code = con.getResponseCode();
            final String body = readBody(con, code >= 400 ? con.getErrorStream() : con.getInputStream());
            con.disconnect();
            if (code < 400) {
                parseMultiStatus(body, items);
                return items;
            }
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == 403) {
                throw new IOException("Authentication failed (HTTP " + code + ")");
            }
            lastError = new IOException("Server error (HTTP " + code + "): " + body);
            if (code != HttpURLConnection.HTTP_NOT_FOUND && code != HttpURLConnection.HTTP_BAD_METHOD) {
                break; // No point in trying the other url variant
            }
        }
        throw lastError != null ? lastError : new IOException("Could not list " + path);
    }

    /**
     * @return the possible urls of a collection, with and without trailing slash
     */
    private List<String> urlVariants(final String path) {
        final List<String> variants = new ArrayList<>();
        final String url = urlOf(path);
        variants.add(url);
        if (!url.endsWith("/")) {
            variants.add(url + "/");
        }
        return variants;
    }

    public byte[] get(final String path) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "GET");
        final int code = con.getResponseCode();
        if (code == HttpURLConnection.HTTP_NOT_FOUND) {
            con.disconnect();
            return null;
        }
        if (code >= 400) {
            final String body = readBody(con, con.getErrorStream());
            con.disconnect();
            throw new IOException("Server error (HTTP " + code + "): " + body);
        }
        final byte[] data = readBytes(con.getInputStream());
        con.disconnect();
        return data;
    }

    public String getEtag(final String path) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "HEAD");
        final int code = con.getResponseCode();
        final String etag = con.getHeaderField("ETag");
        con.disconnect();
        return code >= 400 ? null : etag;
    }

    public void put(final String path, final byte[] data, final String ifMatchEtag) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "PUT");
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "application/octet-stream");
        if (ifMatchEtag != null && !ifMatchEtag.isEmpty()) {
            con.setRequestProperty("If-Match", ifMatchEtag);
        }
        con.setFixedLengthStreamingMode(data.length);
        try (final OutputStream os = con.getOutputStream()) {
            os.write(data);
        }
        final int code = con.getResponseCode();
        if (code >= 400) {
            final String body = readBody(con, con.getErrorStream());
            con.disconnect();
            throw new IOException("Upload failed (HTTP " + code + "): " + body);
        }
        con.disconnect();
    }

    public void delete(final String path) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "DELETE");
        final int code = con.getResponseCode();
        if (code >= 400 && code != HttpURLConnection.HTTP_NOT_FOUND) {
            final String body = readBody(con, con.getErrorStream());
            con.disconnect();
            throw new IOException("Delete failed (HTTP " + code + "): " + body);
        }
        con.disconnect();
    }

    /**
     * Move a resource, used to keep deleted files in a remote trash folder
     */
    public boolean move(final String path, final String destination) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "MOVE");
        con.setRequestProperty("Destination", urlOf(destination));
        final int code = con.getResponseCode();
        con.disconnect();
        return code < 400;
    }

    public void mkcol(final String path) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "MKCOL");
        final int code = con.getResponseCode();
        if (code >= 400 && code != HTTP_METHOD_NOT_ALLOWED
                && code != HttpURLConnection.HTTP_CONFLICT) {
            final String body = readBody(con, con.getErrorStream());
            con.disconnect();
            throw new IOException("Create folder failed (HTTP " + code + "): " + body);
        }
        con.disconnect();
    }

    /**
     * Create all missing folders of a path
     */
    public void mkdirs(final String path) throws IOException {
        if (path == null || path.isEmpty()) {
            return;
        }
        final String[] parts = path.split("/");
        final StringBuilder current = new StringBuilder();
        for (final String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (current.length() > 0) {
                current.append("/");
            }
            current.append(part);
            mkcol(current.toString());
        }
    }

    public boolean exists(final String path) throws IOException {
        final HttpURLConnection con = openConnection(urlOf(path), "HEAD");
        final int code = con.getResponseCode();
        con.disconnect();
        return code < 400;
    }

    // ------------------------------------------------------------------------------------------

    private HttpURLConnection openConnection(final String url, final String method) throws IOException {
        final HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        setRequestMethod(con, method);
        con.setConnectTimeout(_timeoutMs);
        con.setReadTimeout(_timeoutMs);
        con.setRequestProperty("Authorization", _authorization);
        con.setRequestProperty("User-Agent", "Markor-Sync");
        return con;
    }

    /**
     * HttpURLConnection only allows a fixed set of request methods. WebDAV needs
     * PROPFIND, MKCOL and MOVE, so the method field is set directly as a fallback.
     */
    private static void setRequestMethod(final HttpURLConnection con, final String method) throws IOException {
        try {
            con.setRequestMethod(method);
        } catch (final ProtocolException e) {
            try {
                final java.lang.reflect.Field field = HttpURLConnection.class.getDeclaredField("method");
                field.setAccessible(true);
                field.set(con, method);
            } catch (final Exception ignored) {
                throw e;
            }
        }
    }

    private String urlOf(final String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) {
            return _baseUrl;
        }
        final StringBuilder sb = new StringBuilder(_baseUrl);
        for (final String segment : path.split("/")) {
            if (!segment.isEmpty()) {
                sb.append("/").append(encodeSegment(segment));
            }
        }
        return sb.toString();
    }

    private static String encodeSegment(final String segment) {
        try {
            return URLEncoder.encode(segment, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return segment;
        }
    }

    private static String urlPathOf(final String url) {
        try {
            final String path = new URL(url).getPath();
            return path != null && path.endsWith("/") ? path.substring(0, path.length() - 1) : (path != null ? path : "");
        } catch (Exception e) {
            return "";
        }
    }

    private static String propfindBody() {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<D:propfind xmlns:D=\"DAV:\"><D:prop>"
                + "<D:resourcetype/><D:getcontentlength/><D:getlastmodified/><D:getetag/>"
                + "</D:prop></D:propfind>";
    }

    private static void writeBody(final HttpURLConnection con, final String body) throws IOException {
        final byte[] bytes = body.getBytes("UTF-8");
        con.setFixedLengthStreamingMode(bytes.length);
        con.setRequestProperty("Content-Type", "application/xml; charset=utf-8");
        try (final OutputStream os = con.getOutputStream()) {
            os.write(bytes);
        }
    }

    private static String readBody(final HttpURLConnection con, final InputStream is) {
        try {
            return is != null ? new String(readBytes(is), "UTF-8") : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static byte[] readBytes(final InputStream is) throws IOException {
        try (final InputStream stream = is) {
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) > 0) {
                bos.write(buffer, 0, read);
            }
            return bos.toByteArray();
        }
    }

    /**
     * Parse a WebDAV multistatus response into a list of items
     */
    private void parseMultiStatus(final String xml, final List<DavItem> items) {
        try {
            final XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(new InputStreamReader(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")), "UTF-8"));

            String href = null;
            long size = 0;
            long lastModified = 0;
            String etag = null;
            boolean collection = false;
            boolean inResponse = false;
            boolean inProp = false;
            int event = parser.getEventType();

            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    final String name = parser.getName();
                    if ("response".equals(name)) {
                        inResponse = true;
                        href = null;
                        size = 0;
                        lastModified = 0;
                        etag = null;
                        collection = false;
                    } else if (inResponse && "prop".equals(name)) {
                        inProp = true;
                    } else if (inResponse && inProp && "href".equals(name)) {
                        href = parser.nextText();
                    } else if (inResponse && inProp && "getcontentlength".equals(name)) {
                        size = parseLong(parser.nextText());
                    } else if (inResponse && inProp && "getlastmodified".equals(name)) {
                        lastModified = parseDate(parser.nextText());
                    } else if (inResponse && inProp && "getetag".equals(name)) {
                        etag = parser.nextText();
                    } else if (inResponse && inProp && "collection".equals(name)) {
                        collection = true;
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    final String name = parser.getName();
                    if ("response".equals(name) && inResponse) {
                        final String path = relativePathOf(href);
                        if (path != null && !path.isEmpty()) {
                            items.add(new DavItem(path, collection, size, lastModified, etag));
                        }
                        inResponse = false;
                        inProp = false;
                    } else if ("prop".equals(name)) {
                        inProp = false;
                    }
                }
                event = parser.next();
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse WebDAV response", e);
        }
    }

    /**
     * Convert an absolute href of the server into a path relative to the sync root
     */
    private String relativePathOf(final String href) {
        if (href == null) {
            return null;
        }
        String path = href;
        final int schemeIndex = path.indexOf("://");
        if (schemeIndex >= 0) {
            final int pathIndex = path.indexOf('/', schemeIndex + 3);
            path = pathIndex >= 0 ? path.substring(pathIndex) : "/";
        }
        try {
            path = URLDecoder.decode(path, "UTF-8");
        } catch (Exception ignored) {
        }
        if (_basePath != null && !_basePath.isEmpty() && path.startsWith(_basePath)) {
            path = path.substring(_basePath.length());
        }
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static long parseLong(final String value) {
        try {
            return value != null ? Long.parseLong(value.trim()) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static long parseDate(final String value) {
        if (value == null) {
            return 0;
        }
        final String[] formats = {"EEE, dd MMM yyyy HH:mm:ss zzz", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (final String format : formats) {
            try {
                return new SimpleDateFormat(format, Locale.US).parse(value.trim()).getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }
}
