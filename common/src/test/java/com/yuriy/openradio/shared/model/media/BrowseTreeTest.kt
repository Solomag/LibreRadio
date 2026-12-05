package com.yuriy.openradio.shared.model.media

import androidx.media3.common.MediaItem
import com.yuriy.openradio.shared.model.net.SearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowseTreeTest {

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    private fun tree(vararg folders: Pair<String, List<String>>) = BrowseTree().apply {
        for ((folder, ids) in folders) {
            this[folder] = BrowseTree.BrowseData(ids.map { item(it) }.toMutableList(), mutableSetOf())
        }
    }

    @Test
    fun invalidateKeepsStationsOfOtherFolders() {
        val t = tree("fav" to listOf("a", "b", "c"), "recent" to listOf("b", "x"))
        t.invalidate("recent")
        assertEquals("b", t.getMediaItemByMediaId("b")?.mediaId)
        assertNull(t.getMediaItemByMediaId("x"))
        assertEquals("a", t.getMediaItemByMediaId("a")?.mediaId)
    }

    /**
     * The tester's case: three stations above the picked one were played lately (Recent), Recent was dropped,
     * and the tap started a station three rows lower.
     */
    @Test
    fun pickedStationPlaysAfterRecentDropped() {
        val fav = listOf("r0", "r1", "r2", "r3", "r4", "r5", "r6", "r7")
        val t = tree("fav" to fav, "recent" to listOf("r0", "r1", "r3"))
        t.invalidate("recent")
        val (items, start) = t.resolvePlaylist(fav.map { item(it) }, 2) { false }
        assertEquals(fav, items.map { it.mediaId })
        assertEquals("r2", items[start].mediaId)
    }

    @Test
    fun unknownItemsAreDroppedButStartStaysOnPick() {
        val t = tree("fav" to listOf("a", "c", "e"))
        val requested = listOf("a", "b", "c", "d", "e").map { item(it) }
        val (items, start) = t.resolvePlaylist(requested, 4) { false }
        assertEquals(listOf("a", "c", "e"), items.map { it.mediaId })
        assertEquals("e", items[start].mediaId)
    }

    @Test
    fun unknownButPlayableItemsAreKept() {
        val t = tree("fav" to listOf("a"))
        val requested = listOf("a", "b", "c").map { item(it) }
        val (items, start) = t.resolvePlaylist(requested, 2) { true }
        assertEquals(listOf("a", "b", "c"), items.map { it.mediaId })
        assertEquals(2, start)
    }

    @Test
    fun randomSurvivesEncoding() {
        val q = SearchQuery("", "ME", "rock", 0, "123")
        assertEquals(q, SearchQuery.decode(q.encode()))
        val plain = SearchQuery("", null, null, 0, "7")
        assertEquals(plain, SearchQuery.decode(plain.encode()))
        assertEquals("jazz", SearchQuery("jazz").encode())
    }
}
