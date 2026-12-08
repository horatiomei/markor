/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;

import java.io.ByteArrayInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the multistatus response of a WebDAV PROPFIND request.
 * <p>
 * Pure java without any Android dependency, so that it can be unit tested with
 * real world responses. The parser is tolerant about namespaces and about the
 * order of the properties inside a response.
 */
public class DavXmlParser {

    /**
     * A single resource of the remote storage
     */
    public static class Item {
        public String href = "";
        public boolean collection;
        public long size;
        public long lastModified;
        public String etag;

        @Override
        public String toString() {
            return href + (collection ? " [dir]" : " [" + size + " bytes]");
        }
    }

    /**
     * @param xml the body of the multistatus response
     * @return all resources that are contained in the response
     */
    public List<Item> parse(final String xml) throws Exception {
        final List<Item> items = new ArrayList<>();
        if (xml == null || xml.trim().isEmpty()) {
            return items;
        }
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
        }
        final Document document = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes("UTF-8")));
        collect(document.getDocumentElement(), items);
        return items;
    }

    private void collect(final Node node, final List<Item> items) {
        final NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            final Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            if ("response".equals(localName(child))) {
                items.add(toItem((Element) child));
            } else {
                collect(child, items);
            }
        }
    }

    private Item toItem(final Element response) {
        final Item item = new Item();
        item.href = text(response, "href");
        item.size = parseLong(text(response, "getcontentlength"));
        item.lastModified = parseDate(text(response, "getlastmodified"));
        item.etag = text(response, "getetag");
        item.collection = hasElement(response, "collection");
        return item;
    }

    /**
     * @return the local name of a node, without namespace prefix
     */
    public static String localName(final Node node) {
        final String name = node.getLocalName();
        if (name != null) {
            return name.toLowerCase(Locale.ROOT);
        }
        final String tag = node.getNodeName();
        final int colon = tag != null ? tag.indexOf(':') : -1;
        return (colon >= 0 ? tag.substring(colon + 1) : tag != null ? tag : "").toLowerCase(Locale.ROOT);
    }

    /**
     * @return the text of the first child element with the given local name
     */
    public static String text(final Element parent, final String name) {
        final Element element = find(parent, name);
        return element != null ? element.getTextContent().trim() : null;
    }

    /**
     * @return true if a child element with the given local name exists
     */
    public static boolean hasElement(final Element parent, final String name) {
        return find(parent, name) != null;
    }

    private static Element find(final Element parent, final String name) {
        final NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            final Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            if (name.equals(localName(child))) {
                return (Element) child;
            }
            final Element nested = find((Element) child, name);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    public static long parseLong(final String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * Parse a http date, for example "Tue, 08 Dec 2026 10:15:30 GMT"
     */
    public static long parseDate(final String value) {
        if (value == null || value.trim().isEmpty()) {
            return 0;
        }
        final String[] formats = {"EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (final String format : formats) {
            try {
                final SimpleDateFormat parser = new SimpleDateFormat(format, Locale.US);
                parser.setTimeZone(java.util.TimeZone.getTimeZone("GMT"));
                return parser.parse(value.trim()).getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }
}
