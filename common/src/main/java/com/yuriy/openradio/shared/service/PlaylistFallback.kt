package com.yuriy.openradio.shared.service

/**
 * Choices for the playlist fallback: when the player can't read a stream, its address is taken as a
 * playlist and the stream address is extracted from it.
 */
internal object PlaylistFallback {

    /**
     * The address to read as a playlist: the one of the item that failed. The active station is used only
     * when the item has no address and it is the same station.
     */
    fun playlistUrl(itemMediaId: String, itemUrl: String?, activeId: String, activeUrl: String): String {
        if (!itemUrl.isNullOrEmpty()) {
            return itemUrl
        }
        return if (itemMediaId.isNotEmpty() && itemMediaId == activeId) activeUrl else ""
    }

    /**
     * The first usable stream address of a playlist, or null if there is none.
     */
    fun firstStreamUrl(urls: Array<String>): String? = urls.firstOrNull { it.isNotBlank() }

    /**
     * The extracted address is applied only to the item it was extracted for.
     */
    fun isStillCurrent(requestedMediaId: String, currentMediaId: String?): Boolean {
        return requestedMediaId.isNotEmpty() && requestedMediaId == currentMediaId
    }
}
