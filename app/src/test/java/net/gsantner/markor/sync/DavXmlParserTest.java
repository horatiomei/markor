/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class DavXmlParserTest {

    private final DavXmlParser _parser = new DavXmlParser();

    private static DavXmlParser.Item find(final List<DavXmlParser.Item> items, final String href) {
        for (final DavXmlParser.Item item : items) {
            if (item.href.endsWith(href)) {
                return item;
            }
        }
        return null;
    }

    @Test
    public void parsesNextcloudStyleResponse() throws Exception {
        final String xml = "<?xml version=\"1.0\"?>\n"
                + "<d:multistatus xmlns:d=\"DAV:\" xmlns:oc=\"http://owncloud.org/ns\">\n"
                + "  <d:response>\n"
                + "    <d:href>/remote.php/dav/files/user/markor/</d:href>\n"
                + "    <d:propstat>\n"
                + "      <d:prop>\n"
                + "        <d:resourcetype><d:collection/></d:resourcetype>\n"
                + "        <d:getlastmodified>Tue, 08 Dec 2026 10:15:30 GMT</d:getlastmodified>\n"
                + "        <d:getetag>\"68a1b2c3\"</d:getetag>\n"
                + "      </d:prop>\n"
                + "      <d:status>HTTP/1.1 200 OK</d:status>\n"
                + "    </d:propstat>\n"
                + "  </d:response>\n"
                + "  <d:response>\n"
                + "    <d:href>/remote.php/dav/files/user/markor/notes/</d:href>\n"
                + "    <d:propstat>\n"
                + "      <d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop>\n"
                + "      <d:status>HTTP/1.1 200 OK</d:status>\n"
                + "    </d:propstat>\n"
                + "  </d:response>\n"
                + "  <d:response>\n"
                + "    <d:href>/remote.php/dav/files/user/markor/notes/a.md</d:href>\n"
                + "    <d:propstat>\n"
                + "      <d:prop>\n"
                + "        <d:resourcetype/>\n"
                + "        <d:getcontentlength>123</d:getcontentlength>\n"
                + "        <d:getlastmodified>Tue, 08 Dec 2026 10:15:30 GMT</d:getlastmodified>\n"
                + "        <d:getetag>\"abcdef\"</d:getetag>\n"
                + "      </d:prop>\n"
                + "      <d:status>HTTP/1.1 200 OK</d:status>\n"
                + "    </d:propstat>\n"
                + "  </d:response>\n"
                + "</d:multistatus>";

        final List<DavXmlParser.Item> items = _parser.parse(xml);
        assertThat(items).hasSize(3);

        final DavXmlParser.Item root = find(items, "/markor/");
        assertThat(root).isNotNull();
        assertThat(root.collection).isTrue();

        final DavXmlParser.Item dir = find(items, "/notes/");
        assertThat(dir).isNotNull();
        assertThat(dir.collection).isTrue();

        final DavXmlParser.Item file = find(items, "/notes/a.md");
        assertThat(file).isNotNull();
        assertThat(file.collection).isFalse();
        assertThat(file.size).isEqualTo(123);
        assertThat(file.etag).isEqualTo("\"abcdef\"");
        assertThat(file.lastModified).isGreaterThan(0L);
    }

    @Test
    public void parsesResponseWithoutNamespacePrefix() throws Exception {
        final String xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "  <D:response>\n"
                + "    <D:href>/markor/</D:href>\n"
                + "    <D:propstat>\n"
                + "      <D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop>\n"
                + "      <D:status>HTTP/1.1 200 OK</D:status>\n"
                + "    </D:propstat>\n"
                + "  </D:response>\n"
                + "  <D:response>\n"
                + "    <D:href>/markor/todo.md</D:href>\n"
                + "    <D:propstat>\n"
                + "      <D:prop>\n"
                + "        <D:getcontentlength>42</D:getcontentlength>\n"
                + "        <D:resourcetype/>\n"
                + "      </D:prop>\n"
                + "      <D:status>HTTP/1.1 200 OK</D:status>\n"
                + "    </D:propstat>\n"
                + "  </D:response>\n"
                + "</D:multistatus>";

        final List<DavXmlParser.Item> items = _parser.parse(xml);
        assertThat(items).hasSize(2);
        assertThat(find(items, "/markor/").collection).isTrue();
        assertThat(find(items, "/todo.md").size).isEqualTo(42);
        assertThat(find(items, "/todo.md").collection).isFalse();
    }

    @Test
    public void parsesResponseWithoutAnyNamespace() throws Exception {
        final String xml = "<?xml version=\"1.0\"?>\n"
                + "<multistatus>\n"
                + "  <response>\n"
                + "    <href>/markor/</href>\n"
                + "    <propstat><prop><resourcetype><collection/></resourcetype></prop></propstat>\n"
                + "  </response>\n"
                + "  <response>\n"
                + "    <href>/markor/a.md</href>\n"
                + "    <propstat><prop><getcontentlength>7</getcontentlength></prop></propstat>\n"
                + "  </response>\n"
                + "</multistatus>";

        final List<DavXmlParser.Item> items = _parser.parse(xml);
        assertThat(items).hasSize(2);
        assertThat(find(items, "/markor/").collection).isTrue();
        assertThat(find(items, "/a.md").size).isEqualTo(7);
    }

    @Test
    public void ignoresPropertiesWithErrorStatus() throws Exception {
        final String xml = "<?xml version=\"1.0\"?>\n"
                + "<d:multistatus xmlns:d=\"DAV:\">\n"
                + "  <d:response>\n"
                + "    <d:href>/markor/a.md</d:href>\n"
                + "    <d:propstat>\n"
                + "      <d:prop><d:getetag/></d:prop>\n"
                + "      <d:status>HTTP/1.1 404 Not Found</d:status>\n"
                + "    </d:propstat>\n"
                + "    <d:propstat>\n"
                + "      <d:prop><d:getcontentlength>9</d:getcontentlength></d:prop>\n"
                + "      <d:status>HTTP/1.1 200 OK</d:status>\n"
                + "    </d:propstat>\n"
                + "  </d:response>\n"
                + "</d:multistatus>";

        final List<DavXmlParser.Item> items = _parser.parse(xml);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).size).isEqualTo(9);
    }

    @Test
    public void emptyResponseGivesNoItems() throws Exception {
        assertThat(_parser.parse("")).isEmpty();
        assertThat(_parser.parse("<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"/>")).isEmpty();
    }
}
