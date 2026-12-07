package wseemann.media.jplaylistparser.parser.xml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import wseemann.media.jplaylistparser.parser.asx.ASXPlaylistParser
import wseemann.media.jplaylistparser.parser.xspf.XSPFPlaylistParser
import wseemann.media.jplaylistparser.playlist.Playlist
import wseemann.media.jplaylistparser.playlist.PlaylistEntry

class MiniXmlTest {

    // Unreachable at once: the parsers try each entry as a nested playlist, fail, and keep it as a stream.
    private val s1 = "http://127.0.0.1:1/one"
    private val s2 = "http://127.0.0.1:1/two?a=1&b=2"

    @Test
    fun readsWellFormedXml() {
        val root = MiniXml.parse("<?xml version=\"1.0\"?><a x='1'><b>hi &amp; <c>there</c></b><d/></a>")!!
        assertEquals("a", root.name)
        assertEquals("1", root.attribute("X"))
        assertEquals(listOf("b", "d"), root.children.map { it.name })
        assertEquals("hi & there", root.children[0].value)
    }

    @Test
    fun doctypeAndEntitiesAreNotExpanded() {
        val xxe = """<?xml version="1.0"?>
            <!DOCTYPE asx [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> <!ENTITY a "aaaaaaaaaa"> ]>
            <asx><entry><title>&xxe;&a;</title></entry></asx>"""
        val root = MiniXml.parse(xxe)!!
        assertEquals("asx", root.name)
        assertEquals("&xxe;&a;", root.childrenNamed("entry")[0].childrenNamed("title")[0].value)
    }

    @Test
    fun forgivesBrokenAsx() {
        // Mixed case end tags, a bare "&", an unclosed element, a stray end tag.
        val root = MiniXml.parse("<ASX><Entry><REF HREF=\"$s2\"></ref><Title>Rock & Roll</TITLE></entry></foo>")!!
        val entry = root.childrenNamed("entry")[0]
        assertEquals(s2, entry.childrenNamed("ref")[0].attribute("href"))
        assertEquals("Rock & Roll", entry.childrenNamed("title")[0].value)
    }

    @Test
    fun numericReferencesAndCdata() {
        assertEquals("Aé😀", MiniXml.decode("&#65;&#xE9;&#x1F600;"))
        assertEquals("&#xD800;", MiniXml.decode("&#xD800;"))
        val root = MiniXml.parse("<a><![CDATA[<b>&amp;</b>]]></a>")!!
        assertEquals("<b>&amp;</b>", root.value)
    }

    @Test
    fun limitsAreKept() {
        assertNull(MiniXml.parse("<a>" + "x".repeat(MiniXml.MAX_CHARS) + "</a>"))
        assertNull(MiniXml.parse("<a>".repeat(MiniXml.MAX_DEPTH + 2)))
        assertNull(MiniXml.parse("<a>" + "<b/>".repeat(MiniXml.MAX_ELEMENTS + 1) + "</a>"))
        assertNull(MiniXml.read(("x".repeat(MiniXml.MAX_CHARS + 1)).byteInputStream()))
        assertNull(MiniXml.parse("no tags at all"))
    }

    @Test
    fun asxPlaylist() {
        val asx = """<asx version="3.0">
            <entry><title>One</title><ref href="$s1"/></entry>
            <ENTRY><REF HREF="${s2.replace("&", "&amp;")}"/></ENTRY>
            </asx>"""
        val playlist = Playlist()
        ASXPlaylistParser(1000).parse("http://x/p.asx", asx.byteInputStream(), playlist)
        assertEquals(listOf(s1, s2), playlist.playlistEntries.map { it[PlaylistEntry.URI] })
        assertEquals("One", playlist.playlistEntries[0][PlaylistEntry.PLAYLIST_METADATA])
    }

    @Test
    fun xspfPlaylist() {
        val xspf = """<?xml version="1.0" encoding="UTF-8"?>
            <playlist version="1" xmlns="http://xspf.org/ns/0/">
              <trackList>
                <track><location> $s1 </location><title>One</title></track>
                <track><location>$s2</location></track>
              </trackList>
            </playlist>"""
        val playlist = Playlist()
        XSPFPlaylistParser(1000).parse("http://x/p.xspf", xspf.byteInputStream(), playlist)
        assertEquals(listOf(s1, s2), playlist.playlistEntries.map { it[PlaylistEntry.URI] })
        assertFalse(playlist.playlistEntries[0][PlaylistEntry.PLAYLIST_METADATA].isNullOrEmpty())
    }
}
