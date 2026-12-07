package com.yuriy.openradio.shared.model.storage

import android.content.Context
import com.yuriy.openradio.shared.model.media.MediaId
import com.yuriy.openradio.shared.model.media.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.ref.WeakReference

/**
 * A search result ("search:<id>") is the same station as its favorite: the heart in search results and
 * in the now playing panel. Without a context the storage keeps its answers in memory only.
 */
class FavoritesStorageTest {

    private val storage = FavoritesStorage(WeakReference<Context>(null))

    @Test
    fun searchResultOfFavoriteIsFavorite() {
        storage.add(RadioStation.makeDefaultInstance("abc"))

        assertTrue(storage.isFavorite(RadioStation.makeDefaultInstance(MediaId.makeSearchId("abc"))))
        assertFalse(storage.isFavorite(RadioStation.makeDefaultInstance(MediaId.makeSearchId("other"))))
    }

    @Test
    fun removingSearchResultRemovesFavorite() {
        storage.add(RadioStation.makeDefaultInstance("abc"))
        val searchResult = RadioStation.makeDefaultInstance(MediaId.makeSearchId("abc"))

        storage.remove(searchResult)

        assertFalse(storage.isFavorite(RadioStation.makeDefaultInstance("abc")))
        assertEquals("the caller's station keeps its id", MediaId.makeSearchId("abc"), searchResult.id)
    }
}
