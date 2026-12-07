/*
 * Copyright 2023 The "Open Radio" Project. Author: Chernyshov Yuriy
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.yuriy.openradio.shared.model.media

import androidx.media3.common.MediaItem

/**
 * Folders and stations the service knows. Search answers fill it on the service's executor, playback and
 * "notify children changed" change it on the main thread, so every method holds the tree's lock and
 * lists leave it as copies.
 */
class BrowseTree {

    private val mMediaIdToChildren = mutableMapOf<String, MutableList<MediaItem>>()
    private val mMediaIdToChildrenRadioStations = mutableMapOf<String, MutableSet<RadioStation>>()
    private val mMediaIdToMediaItem = mutableMapOf<String, MediaItem>()
    private val mMediaIdToRadioStation = mutableMapOf<String, RadioStation>()

    /**
     * A copy of the children of [mediaId], or null when the folder is not loaded.
     */
    @Synchronized
    operator fun get(mediaId: String): List<MediaItem>? = mMediaIdToChildren[mediaId]?.let { ArrayList(it) }

    @Synchronized
    fun sizeOf(mediaId: String): Int = mMediaIdToChildren[mediaId]?.size ?: 0

    @Synchronized
    operator fun set(mediaId: String, browseData: BrowseData) {
        mMediaIdToChildren[mediaId] = browseData.children
        mMediaIdToChildrenRadioStations[mediaId] = browseData.radioStations
        index(browseData)
    }

    @Synchronized
    fun append(mediaId: String, browseData: BrowseData) {
        mMediaIdToChildren[mediaId]?.plusAssign(browseData.children)
        mMediaIdToChildrenRadioStations[mediaId]?.plusAssign(browseData.radioStations)
        index(browseData)
    }

    private fun index(browseData: BrowseData) {
        browseData.children.forEach { mMediaIdToMediaItem[it.mediaId] = it }
        browseData.radioStations.forEach { mMediaIdToRadioStation[it.id] = it }
    }

    /**
     * A copy of the folder [mediaId], or of the folder holding a station with this id; empty if none.
     */
    @Synchronized
    fun getMediaItemsByMediaId(mediaId: String): MutableList<MediaItem> {
        mMediaIdToChildren[mediaId]?.let { return ArrayList(it) }
        for (children in mMediaIdToChildren.values) {
            if (children.any { it.mediaId == mediaId }) {
                return ArrayList(children)
            }
        }
        return mutableListOf()
    }

    @Synchronized
    fun getMediaItemByMediaId(mediaId: String): MediaItem? {
        return mMediaIdToMediaItem[mediaId]
    }

    @Synchronized
    fun getRadioStationByMediaId(mediaId: String) = mMediaIdToRadioStation[mediaId] ?: RadioStation.INVALID_INSTANCE

    /**
     * Forgets the children of [mediaId]. A station that is also a child of another folder stays known:
     * Recent and Favorites share stations, and dropping Recent must not make Favorites unplayable.
     */
    @Synchronized
    fun invalidate(mediaId: String) {
        val items = mMediaIdToChildren.remove(mediaId)
        if (!items.isNullOrEmpty()) {
            val kept = HashSet<String>()
            mMediaIdToChildren.values.forEach { list -> list.forEach { kept.add(it.mediaId) } }
            items.forEach { if (it.mediaId !in kept) mMediaIdToMediaItem.remove(it.mediaId) }
        }
        val stations = mMediaIdToChildrenRadioStations.remove(mediaId)
        if (!stations.isNullOrEmpty()) {
            val kept = HashSet<String>()
            mMediaIdToChildrenRadioStations.values.forEach { set -> set.forEach { kept.add(it.id) } }
            stations.forEach { if (it.id !in kept) mMediaIdToRadioStation.remove(it.id) }
        }
    }

    /**
     * The service's own items for [requested] (a playlist the UI sent) and where [startIndex] now points.
     * An item the tree does not know is kept as sent when it can play ([canPlay]), dropped otherwise;
     * the start stays on the station that was picked, not on whatever slid into its place.
     */
    @Synchronized
    fun resolvePlaylist(
        requested: List<MediaItem>,
        startIndex: Int,
        canPlay: (MediaItem) -> Boolean
    ): Pair<MutableList<MediaItem>, Int> {
        val result = mutableListOf<MediaItem>()
        var start = 0
        for ((idx, item) in requested.withIndex()) {
            val resolved = mMediaIdToMediaItem[item.mediaId] ?: item.takeIf(canPlay) ?: continue
            if (idx <= startIndex) {
                // The picked one, or the nearest kept item before it if the picked one is gone.
                start = result.size
            }
            result.add(resolved)
        }
        return result to start
    }

    class BrowseData(val children: MutableList<MediaItem>, val radioStations: MutableSet<RadioStation>)
}
