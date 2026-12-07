package com.yuriy.openradio.shared.model.storage.cache

import com.yuriy.openradio.shared.model.ModelLayerImpl
import com.yuriy.openradio.shared.model.storage.cache.api.PersistentApiCache
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiCachePolicyTest {

    @Test
    fun storedAnswerLivesADay() {
        val now = 1_000_000_000_000L
        assertTrue(PersistentApiCache.isFresh(now - 90_000L, now))
        assertTrue(PersistentApiCache.isFresh(now - 23L * 3600 * 1000, now))
        assertFalse(PersistentApiCache.isFresh(now - 25L * 3600 * 1000, now))
        // A clock that went back must not keep an answer forever.
        assertFalse(PersistentApiCache.isFresh(now + 60_000L, now))
    }

    @Test
    fun randomAnswersAreNotCached() {
        assertFalse(
            ModelLayerImpl.isCacheable(
                "https://de1.api.radio-browser.info/json/stations/search?hidebroken=true&order=random&offset=0&limit=250"
            )
        )
        assertTrue(
            ModelLayerImpl.isCacheable(
                "https://de1.api.radio-browser.info/json/stations/search?hidebroken=true&order=clickcount&reverse=true"
            )
        )
    }
}
