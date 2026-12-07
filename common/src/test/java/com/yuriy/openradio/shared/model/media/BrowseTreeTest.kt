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

    /**
     * Search answers fill the tree on the executor while playback drops Recent on the main thread:
     * no ConcurrentModificationException, and a station shared with Favorites stays known.
     */
    @Test
    fun concurrentChangesDoNotBreakTheTree() {
        val t = tree("fav" to listOf("shared"), "recent" to listOf("shared"))
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val threads = (0 until 4).map { n ->
            Thread {
                try {
                    repeat(2000) { i ->
                        when (n) {
                            0 -> t["q$i"] = BrowseTree.BrowseData(
                                (0 until 20).map { item("s$n-$i-$it") }.toMutableList(), mutableSetOf()
                            )
                            1 -> {
                                t.invalidate("recent")
                                t["recent"] = BrowseTree.BrowseData(mutableListOf(item("shared")), mutableSetOf())
                            }
                            2 -> t.invalidate("q${i - 1}")
                            else -> {
                                t.getMediaItemsByMediaId("shared")
                                t["fav"]?.forEach { it.mediaId }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    errors.add(e)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(emptyList<Throwable>(), errors.toList())
        assertEquals("shared", t.getMediaItemByMediaId("shared")?.mediaId)
    }
}
