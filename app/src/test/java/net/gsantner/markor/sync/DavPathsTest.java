/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class DavPathsTest {

    @Test
    public void stripsTheBasePath() {
        assertThat(DavPaths.relativeTo("/dav/markor/notes/a.md", "/dav/markor")).isEqualTo("notes/a.md");
        assertThat(DavPaths.relativeTo("/dav/markor/notes/", "/dav/markor")).isEqualTo("notes");
        assertThat(DavPaths.relativeTo("/dav/markor/", "/dav/markor")).isEmpty();
        assertThat(DavPaths.relativeTo("/dav/markor", "/dav/markor")).isEmpty();
    }

    @Test
    public void keepsPathsOutsideOfTheBasePath() {
        assertThat(DavPaths.relativeTo("/other/a.md", "/dav/markor")).isEqualTo("other/a.md");
        assertThat(DavPaths.relativeTo("/dav/markor2/a.md", "/dav/markor")).isEqualTo("dav/markor2/a.md");
    }

    @Test
    public void handlesAbsoluteUrls() {
        assertThat(DavPaths.relativeTo("https://cloud.example.com/dav/markor/a.md", "/dav/markor"))
                .isEqualTo("a.md");
        assertThat(DavPaths.relativeTo("http://host/dav/markor/notes/b.md", "/dav/markor"))
                .isEqualTo("notes/b.md");
    }

    @Test
    public void decodesPercentEncodedNames() {
        assertThat(DavPaths.relativeTo("/dav/markor/my%20notes/a%20b.md", "/dav/markor"))
                .isEqualTo("my notes/a b.md");
        assertThat(DavPaths.relativeTo("/dav/markor/%E4%B8%AD%E6%96%87.md", "/dav/markor"))
                .isEqualTo("中文.md");
    }

    @Test
    public void keepsPlusSignsInFileNames() {
        // URLDecoder would turn a plus into a space, which breaks the download
        assertThat(DavPaths.relativeTo("/dav/markor/a+b.md", "/dav/markor")).isEqualTo("a+b.md");
        assertThat(DavPaths.relativeTo("/dav/markor/c%2Bd.md", "/dav/markor")).isEqualTo("c+d.md");
    }

    @Test
    public void removesQueryAndFragment() {
        assertThat(DavPaths.relativeTo("/dav/markor/a.md?token=1", "/dav/markor")).isEqualTo("a.md");
        assertThat(DavPaths.relativeTo("/dav/markor/a.md#top", "/dav/markor")).isEqualTo("a.md");
    }

    @Test
    public void worksWithoutBasePath() {
        assertThat(DavPaths.relativeTo("/dav/markor/a.md", "")).isEqualTo("dav/markor/a.md");
        assertThat(DavPaths.relativeTo("/dav/markor/a.md", null)).isEqualTo("dav/markor/a.md");
    }
}
