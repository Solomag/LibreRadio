package com.yuriy.openradio.shared.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFallbackTest {

    @Test
    fun takesTheFailedItemNotThePreviousStation() {
        val url = PlaylistFallback.playlistUrl("new", "http://x/new.asx", "old", "http://x/old.asx")
        assertEquals("http://x/new.asx", url)
    }

    @Test
    fun activeStationOnlyWhenItIsTheSameItem() {
        assertEquals("http://x/a.asx", PlaylistFallback.playlistUrl("a", null, "a", "http://x/a.asx"))
        assertEquals("", PlaylistFallback.playlistUrl("b", null, "a", "http://x/a.asx"))
        assertEquals("", PlaylistFallback.playlistUrl("", "", "", "http://x/a.asx"))
    }

    @Test
    fun failedDownloadGivesNoStream() {
        assertEquals(null, PlaylistFallback.firstStreamUrl(arrayOf("")))
        assertEquals(null, PlaylistFallback.firstStreamUrl(arrayOf()))
        assertEquals("http://x/s", PlaylistFallback.firstStreamUrl(arrayOf(" ", "http://x/s")))
    }

    @Test
    fun extractedUrlGoesOnlyToTheSameItem() {
        assertTrue(PlaylistFallback.isStillCurrent("a", "a"))
        assertFalse(PlaylistFallback.isStillCurrent("a", "b"))
        assertFalse(PlaylistFallback.isStillCurrent("a", null))
        assertFalse(PlaylistFallback.isStillCurrent("", ""))
    }
}
