/*
 * Copyright 2014 William Seemann
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package wseemann.media.jplaylistparser.parser.asx

import com.yuriy.openradio.shared.utils.AppLogger
import com.yuriy.openradio.shared.utils.AppUtils
import com.yuriy.openradio.shared.utils.NetUtils
import wseemann.media.jplaylistparser.mime.MediaType
import wseemann.media.jplaylistparser.mime.MediaType.Companion.video
import wseemann.media.jplaylistparser.parser.AbstractParser
import wseemann.media.jplaylistparser.parser.AutoDetectParser
import wseemann.media.jplaylistparser.parser.xml.MiniXml
import wseemann.media.jplaylistparser.playlist.Playlist
import wseemann.media.jplaylistparser.playlist.PlaylistEntry
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class ASXPlaylistParser(timeout: Int) : AbstractParser(timeout) {

    /**
     * Retrieves the files listed in a .asx file
     *
     * @throws IOException
     */
    @Throws(IOException::class)
    private fun parsePlaylist(stream: InputStream, playlist: Playlist) {
        val xml = MiniXml.read(stream)
        if (xml == null) {
            AppLogger.e("ASX playlist too large")
            return
        }
        parseXML(xml, playlist)
    }

    private fun parseXML(xml: String, playlist: Playlist) {
        val root = MiniXml.parse(xml)
        if (root == null) {
            AppLogger.e("ASX playlist can't be read")
            return
        }
        for (child in root.children) {
            if (child.name.equals(ENTRY_ELEMENT, ignoreCase = true)) {
                buildPlaylistEntry(child.children, playlist)
            } else if (child.name.equals(ENTRYREF_ELEMENT, ignoreCase = true)) {
                val depth = sEntryRefDepth.get() ?: 0
                if (depth >= MAX_ENTRYREF_DEPTH) {
                    // A playlist that refers to itself (or a long chain) would fetch forever.
                    AppLogger.w("ASX ENTRYREF deeper than $MAX_ENTRYREF_DEPTH, skipped")
                    continue
                }
                var conn: HttpURLConnection? = null
                var inputStream: InputStream? = null
                sEntryRefDepth.set(depth + 1)
                try {
                    val href = child.attribute(HREF_ATTRIBUTE) ?: child.value
                    val url = URL(href.trim())
                    conn = url.openConnection() as HttpURLConnection
                    conn.connectTimeout = AppUtils.TIME_OUT
                    conn.readTimeout = AppUtils.TIME_OUT
                    conn.requestMethod = NetUtils.HTTP_METHOD_GET
                    val contentType = conn.contentType
                    inputStream = conn.inputStream
                    val parser = AutoDetectParser(AppUtils.TIME_OUT)
                    parser.parse(url.toString(), contentType, inputStream, playlist)
                } catch (e: Exception) {
                    AppLogger.e("ASX parse exception", e)
                } finally {
                    sEntryRefDepth.set(depth)
                    conn?.disconnect()
                    try {
                        inputStream?.close()
                    } catch (e: IOException) {
                        /* Ignore */
                    }
                }
            }
        }
    }

    private fun buildPlaylistEntry(children: List<MiniXml.Element>, playlist: Playlist) {
        val playlistEntry = PlaylistEntry()
        for (child in children) {
            when (val name = child.name.uppercase(Locale.ROOT)) {
                REF_ELEMENT -> {
                    val href = child.attribute(HREF_ATTRIBUTE) ?: child.value
                    playlistEntry[PlaylistEntry.URI] = href.trim()
                }
                TITLE_ELEMENT -> {
                    playlistEntry[PlaylistEntry.PLAYLIST_METADATA] = child.value
                }
                else -> {
                    AppLogger.w("ASX build playlist entry with unhandled element '$name'")
                }
            }
        }
        sNumberOfFiles += 1
        playlistEntry[PlaylistEntry.TRACK] = sNumberOfFiles.toString()
        parseEntry(playlistEntry, playlist)
    }

    override val supportedTypes: Set<MediaType?>
        get() = setOf(video("x-ms-asf"))

    @Throws(IOException::class)
    override fun parse(uri: String, stream: InputStream, playlist: Playlist) {
        parsePlaylist(stream, playlist)
    }

    companion object {
        const val EXTENSION = ".asx"

        /**
         * How many ENTRYREF playlists may nest; the parse of a referenced playlist runs on the same thread.
         */
        const val MAX_ENTRYREF_DEPTH = 4
        private val sEntryRefDepth = ThreadLocal<Int>()
        private const val ENTRY_ELEMENT = "ENTRY"
        private const val ENTRYREF_ELEMENT = "ENTRYREF"
        private const val REF_ELEMENT = "REF"
        private const val TITLE_ELEMENT = "TITLE"
        private var sNumberOfFiles = 0
        private const val HREF_ATTRIBUTE = "href"
    }
}
