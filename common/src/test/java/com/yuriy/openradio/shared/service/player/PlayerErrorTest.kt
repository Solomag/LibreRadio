package com.yuriy.openradio.shared.service.player

import android.net.Uri
import androidx.media3.common.ParserException
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistTracker
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which player errors go to the playlist fallback; every other one shows "Error" instead of "Buffering".
 */
class PlayerErrorTest {

    private val playlistPage = UnrecognizedInputFormatException("asx", Uri.EMPTY)

    @Test
    fun playlistPageGoesToFallback() {
        assertTrue(OpenRadioPlayer.isPlaylistPage(0, playlistPage))
    }

    @Test
    fun stuckHlsAndBrokenStreamShowTheError() {
        assertFalse(OpenRadioPlayer.isPlaylistPage(0, HlsPlaylistTracker.PlaylistStuckException(Uri.EMPTY)))
        assertFalse(OpenRadioPlayer.isPlaylistPage(0, ParserException.createForMalformedContainer("bad", null)))
        assertFalse(OpenRadioPlayer.isPlaylistPage(0, null))
    }

    @Test
    fun playlistPageThatKeepsFailingShowsTheError() {
        assertFalse(OpenRadioPlayer.isPlaylistPage(100, playlistPage))
    }
}
