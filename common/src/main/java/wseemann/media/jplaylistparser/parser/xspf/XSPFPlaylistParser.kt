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

package wseemann.media.jplaylistparser.parser.xspf

import com.yuriy.openradio.shared.utils.AppLogger
import wseemann.media.jplaylistparser.mime.MediaType
import wseemann.media.jplaylistparser.parser.AbstractParser
import wseemann.media.jplaylistparser.parser.xml.MiniXml
import wseemann.media.jplaylistparser.playlist.Playlist
import wseemann.media.jplaylistparser.playlist.PlaylistEntry
import java.io.IOException
import java.io.InputStream

class XSPFPlaylistParser(timeout: Int) : AbstractParser(timeout) {
    /**
     * Retrieves the files listed in a .asx file
     *
     * @throws IOException
     */
    @Throws(IOException::class)
    private fun parsePlaylist(stream: InputStream, playlist: Playlist) {
        val xml = MiniXml.read(stream)
        if (xml == null) {
            AppLogger.e("XSPF playlist too large")
            return
        }
        parseXML(xml, playlist)
    }

    private fun parseXML(xml: String, playlist: Playlist) {
        val root = MiniXml.parse(xml)
        if (root == null) {
            AppLogger.e("XSPF playlist can't be read")
            return
        }
        for (trackList in root.childrenNamed(TRACKLIST_ELEMENT)) {
            for (track in trackList.childrenNamed(TRACK_ELEMENT)) {
                buildPlaylistEntry(track.children, playlist)
            }
        }
    }

    private fun buildPlaylistEntry(children: List<MiniXml.Element>, playlist: Playlist) {
        val playlistEntry = PlaylistEntry()
        for (child in children) {
            if (child.name.equals(LOCATION_ELEMENT, ignoreCase = true)) {
                playlistEntry[PlaylistEntry.URI] = child.value.trim()
            } else if (child.name.equals(TITLE_ELEMENT, ignoreCase = true)) {
                playlistEntry[PlaylistEntry.PLAYLIST_METADATA] = child.value
            }
        }
        sNumberOfFiles += 1
        playlistEntry[PlaylistEntry.TRACK] = sNumberOfFiles.toString()
        parseEntry(playlistEntry, playlist)
    }

    override val supportedTypes: Set<MediaType?>
        get() = setOf(MediaType.video("application/xspf+xml"))

    @Throws(IOException::class)
    override fun parse(uri: String, stream: InputStream, playlist: Playlist) {
        parsePlaylist(stream, playlist)
    }

    companion object {
        const val EXTENSION = ".xspf"
        private const val LOCATION_ELEMENT = "LOCATION"
        private const val TITLE_ELEMENT = "TITLE"
        private const val TRACK_ELEMENT = "TRACK"
        private const val TRACKLIST_ELEMENT = "TRACKLIST"
        private var sNumberOfFiles = 0
    }
}