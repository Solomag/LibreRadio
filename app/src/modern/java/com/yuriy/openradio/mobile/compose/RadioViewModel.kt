/*
 * Copyright 2026 Libre Radio contributors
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

package com.yuriy.openradio.mobile.compose

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.yuriy.openradio.R
import com.yuriy.openradio.shared.dependencies.DependencyRegistryCommon
import com.yuriy.openradio.shared.model.media.MediaId
import com.yuriy.openradio.shared.model.net.SearchQuery
import com.yuriy.openradio.shared.model.net.StationCheck
import com.yuriy.openradio.shared.model.storage.AppPreferencesManager
import com.yuriy.openradio.shared.model.storage.LocationStorage
import com.yuriy.openradio.shared.service.OpenRadioService
import com.yuriy.openradio.shared.service.location.LocationService
import com.yuriy.openradio.shared.service.OpenRadioStore
import com.yuriy.openradio.shared.utils.AppLogger
import com.yuriy.openradio.shared.utils.MediaItemHelper
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Sections of the library.
 */
enum class LibraryTab(val folderId: String) {
    FAVORITES(MediaId.MEDIA_ID_FAVORITES_LIST),
    RECENT(MediaId.MEDIA_ID_RECENT_LIST),
    MINE(MediaId.MEDIA_ID_LOCAL_RADIO_STATIONS_LIST)
}

/**
 * What the search shows: nothing asked yet, a request in flight, stations, no stations, or a failure.
 */
enum class SearchPhase { IDLE, LOADING, RESULTS, EMPTY, ERROR }

/**
 * State holder of the Compose UI. Talks to [OpenRadioService] through a Media3 [MediaBrowser]:
 * browsing the catalog, search, playback and favorites.
 */
class RadioViewModel(app: Application, private val saved: androidx.lifecycle.SavedStateHandle) :
    AndroidViewModel(app) {

    /**
     * The library list (Favorites, Recent or My stations, see [libraryTab]).
     */
    var libraryTab by mutableStateOf(
        saved.get<String>(KEY_TAB)?.let { name -> LibraryTab.entries.firstOrNull { it.name == name } }
            ?: LibraryTab.FAVORITES
    )
        private set
    var items by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set

    // region Search state

    // The query and the filters survive the system killing the process; the results are asked for again.
    var searchText by mutableStateOf(saved.get<String>(KEY_QUERY) ?: "")
        private set

    /**
     * Country code the search is limited to, null for all countries.
     */
    var searchCountry by mutableStateOf<String?>(saved.get<String>(KEY_COUNTRY))
        private set

    /**
     * Genre (catalog tag) the search is limited to, null for all genres.
     */
    var searchGenre by mutableStateOf<String?>(saved.get<String>(KEY_GENRE))
        private set
    var searchPhase by mutableStateOf(
        if (searchText.isNotBlank() || searchCountry != null || searchGenre != null) {
            SearchPhase.LOADING
        } else {
            SearchPhase.IDLE
        }
    )
        private set
    var searchItems by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var searchLoadingMore by mutableStateOf(false)
        private set

    /**
     * Stations most listened to in the user's region (country of the phone), shown in Search while nothing is
     * asked. [regionCountry] is the country code they belong to.
     */
    var regionStations by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var regionCountry by mutableStateOf<String?>(null)
        private set
    private var regionJob: kotlinx.coroutines.Job? = null
    private var regionJobCountry: String? = null
    private var regionAsked: String? = null
    private var regionEmpty = false

    /**
     * "Random station": a request is on its way / the last one found nothing to play.
     */
    var randomLoading by mutableStateOf(false)
        private set
    var randomFailed by mutableStateOf(false)
        private set
    // Random stations fetched with one request, played one per tap; [randomScope] is the filters they obey.
    private val randomQueue = ArrayDeque<MediaItem>()
    private var randomScope: kotlin.Pair<String?, String?>? = null
    private var randomJob: kotlinx.coroutines.Job? = null

    /**
     * Number of the current search request (grows with each new query or filter); the screen starts from the
     * top when it changes. [searchRunApplied] is the number the screen has already reacted to.
     */
    var searchRun by mutableStateOf(0)
        private set
    var searchRunApplied = 0

    /**
     * Next-page requests that failed in a row; the list asks again a few times.
     */
    var searchMoreFailures by mutableStateOf(0)
        private set

    /**
     * The last library load failed: the old list stays, and the screen offers to try again.
     */
    var libraryError by mutableStateOf(false)
        private set

    /**
     * The catalog's answer started and was cut: the network cuts connections to its server.
     */
    var searchCutOff by mutableStateOf(false)
        private set

    /**
     * The catalog did not answer and its copy did (see CatalogMirror): the date of the copy, else null.
     */
    var searchMirrorDate by mutableStateOf<String?>(null)
        private set

    // endregion

    /**
     * The current station has played since it was started: later buffering is a reload, not connecting.
     */
    var hasPlayedCurrent by mutableStateOf(false)
        private set

    /**
     * Media volume of the phone, 0..1.
     */
    var volume by mutableStateOf(0f)
        private set

    /**
     * Grows when station check results change, so the lists are filtered again.
     */
    var checkVersion by mutableStateOf(0)
        private set

    /**
     * Stations being checked right now in the current folder.
     */
    var checking by mutableStateOf(0)
        private set

    private val checkListener: () -> Unit = {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) { checkVersion++ }
    }

    private var checkJob: kotlinx.coroutines.Job? = null
    var connected by mutableStateOf(false)
        private set

    var nowPlaying by mutableStateOf<MediaMetadata?>(null)
        private set
    var currentMediaId by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set

    /**
     * Favorites / own stations are shown with up and down buttons to change their order.
     */
    var reordering by mutableStateOf(false)

    /**
     * A track heard on the radio.
     */
    data class TrackEntry(val time: Long, val station: String, val track: String)

    private var stationSubtitle: String? = null

    /**
     * Tracks heard, newest first (kept between launches).
     */
    val history = mutableStateListOf<TrackEntry>()

    private val prefs = app.getSharedPreferences("compose_track_history", android.content.Context.MODE_PRIVATE)

    /**
     * Texts the service puts in place of a track: "Live stream", "Buffering…", errors.
     */
    private val errorTexts: Set<String> = setOf(
        app.getString(com.yuriy.openradio.R.string.media_stream_error),
        app.getString(com.yuriy.openradio.R.string.media_stream_network_failed),
        app.getString(com.yuriy.openradio.R.string.media_stream_http_403),
        app.getString(com.yuriy.openradio.R.string.media_stream_http_404),
        app.getString(com.yuriy.openradio.R.string.media_stream_no_internet),
        app.getString(com.yuriy.openradio.R.string.media_stream_no_answer),
        app.getString(com.yuriy.openradio.R.string.media_stream_dns),
        app.getString(com.yuriy.openradio.R.string.media_stream_tls),
        app.getString(com.yuriy.openradio.R.string.media_stream_cert_expired),
        app.getString(com.yuriy.openradio.R.string.media_stream_cert_untrusted),
        app.getString(com.yuriy.openradio.R.string.media_stream_connection_lost),
        app.getString(com.yuriy.openradio.R.string.media_stream_format),
        app.getString(com.yuriy.openradio.R.string.media_stream_cut_off),
        app.getString(com.yuriy.openradio.R.string.media_stream_cut_off_proxy),
        app.getString(com.yuriy.openradio.R.string.media_stream_proxy_failed),
    )

    private val notTracks: Set<String> = setOf(
        app.getString(com.yuriy.openradio.R.string.media_description_default),
        app.getString(com.yuriy.openradio.R.string.buffering_infinite),
    ) + errorTexts

    /**
     * "Station server error (HTTP %d)" up to the number, to recognise it whatever the code.
     */
    private val httpErrorPrefix =
        app.getString(com.yuriy.openradio.R.string.media_stream_http_code, 0).substringBefore("0")

    private val uiPrefs = app.getSharedPreferences("compose_ui", android.content.Context.MODE_PRIVATE)

    private val audioManager =
        app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager

    /**
     * Follows volume changes made with the phone's buttons.
     */
    private val volumeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            readVolume()
        }
    }

    /**
     * An error the player shows in place of a track (why the station does not play).
     */
    fun isErrorText(text: String?): Boolean {
        text ?: return false
        return text in errorTexts || (httpErrorPrefix.isNotEmpty() && text.startsWith(httpErrorPrefix))
    }

    /**
     * Favorite state changed in this session, by media id (the catalog is not re-fetched on every toggle).
     */
    private val favoriteOverrides = mutableStateMapOf<String, Boolean>()

    /**
     * Ids of the stations in Favorites as the service has them (search results do not always tell).
     */
    private var favoriteIds by mutableStateOf<Set<String>>(emptySet())

    /**
     * Whether [favoriteIds] came from the service. Until then the flag written into an item decides; after it
     * only the service does (the flag of an old result would bring a removed heart back).
     */
    private var favoriteIdsKnown by mutableStateOf(false)

    private var browser: MediaBrowser? = null
    private var libraryGen = 0
    private var searchGen = 0
    private var favoritesGen = 0

    /**
     * Connecting to the service failed: searches end in the error state instead of waiting for it.
     */
    private var connectFailed = false

    /**
     * Favorite commands sent and not yet done; the answer of a refresh is trusted only when there are none.
     */
    private var favoriteCommands = 0
    private var searchPage = 0
    private var searchEnd = false
    private var searchRepeatPages = 0
    private var searchJob: kotlinx.coroutines.Job? = null
    private var typingJob: kotlinx.coroutines.Job? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncPlayer(player)
        }
    }

    init {
        loadHistory()
        StationCheck.init(app)
        StationCheck.addListener(checkListener)
        readVolume()
        androidx.core.content.ContextCompat.registerReceiver(
            app, volumeReceiver, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        viewModelScope.launch {
            try {
                val token = SessionToken(app, ComponentName(app, OpenRadioService::class.java))
                val b = MediaBrowser.Builder(app, token).buildAsync().await()
                browser = b
                b.addListener(playerListener)
                syncPlayer(b)
                b.getLibraryRoot(null).await()
                connected = true
                resetPlayerVolume()
                load()
                refreshFavoriteIds()
                loadRegionStations()
                if (hasSearchCriteria()) {
                    runSearch()
                }
            } catch (e: Exception) {
                AppLogger.e("RVM connect", e)
                loading = false
                connectFailed = true
                libraryError = true
                if (searchPhase == SearchPhase.LOADING) {
                    searchPhase = SearchPhase.ERROR
                }
            }
        }
    }

    fun isFavorite(item: MediaItem): Boolean {
        val id = stationId(item)
        return favoriteOverrides[id] ?: isFavoriteId(id) { MediaItemHelper.isFavoriteField(item.mediaMetadata) }
    }

    private inline fun isFavoriteId(id: String, flag: () -> Boolean): Boolean {
        return if (favoriteIdsKnown) id in favoriteIds else (id in favoriteIds || flag())
    }

    fun isNowPlayingFavorite(): Boolean {
        val id = currentMediaId?.let { MediaId.normalizeFromSearchId(it) } ?: return false
        return favoriteOverrides[id] ?: isFavoriteId(id) { MediaItemHelper.isFavoriteField(nowPlaying) }
    }

    /**
     * Whether the item is the station on air (a search result and a favorite of one station are the same).
     */
    fun isCurrent(item: MediaItem): Boolean {
        val id = currentMediaId ?: return false
        return MediaId.normalizeFromSearchId(id) == stationId(item)
    }

    /**
     * Shows the list of a library section.
     */
    fun selectLibraryTab(tab: LibraryTab) {
        if (tab == libraryTab) {
            return
        }
        libraryTab = tab
        saved[KEY_TAB] = tab.name
        items = emptyList()
        load()
    }

    // region Search

    fun hasSearchCriteria(): Boolean = searchText.isNotBlank() || searchCountry != null || searchGenre != null

    /**
     * The text of the search field changed: searches after a short pause of typing.
     */
    fun onSearchText(text: String) {
        cancelRandom()
        searchText = text
        saved[KEY_QUERY] = text
        typingJob?.cancel()
        if (hasSearchCriteria().not()) {
            runSearch()
            return
        }
        typingJob = viewModelScope.launch {
            kotlinx.coroutines.delay(SEARCH_PAUSE_MS)
            runSearch()
        }
    }

    /**
     * The search button of the keyboard: searches at once.
     */
    fun submitSearch() {
        runSearch()
    }

    fun pickSearchCountry(code: String?) {
        cancelRandom()
        searchCountry = code
        saved[KEY_COUNTRY] = code
        runSearch()
    }

    fun pickSearchGenre(genre: String?) {
        cancelRandom()
        searchGenre = genre
        saved[KEY_GENRE] = genre
        runSearch()
    }

    private fun searchQuery(page: Int): String {
        return SearchQuery(
            searchText.trim(), searchCountry, searchGenre, page * DependencyRegistryCommon.PAGE_SIZE
        ).encode()
    }

    /**
     * Asks the catalog for the first page of the current text, country and genre. A late answer of an older
     * request is dropped ([searchGen]).
     */
    fun runSearch() {
        typingJob?.cancel()
        searchJob?.cancel()
        val gen = ++searchGen
        searchRun++
        searchMoreFailures = 0
        searchPage = 0
        searchEnd = false
        searchRepeatPages = 0
        searchLoadingMore = false
        searchItems = emptyList()
        if (hasSearchCriteria().not()) {
            searchPhase = SearchPhase.IDLE
            return
        }
        val b = browser
        if (b == null) {
            // Not connected (yet): init runs the search again once it is; if it failed, show the error.
            searchPhase = if (connectFailed) SearchPhase.ERROR else SearchPhase.LOADING
            return
        }
        searchPhase = SearchPhase.LOADING
        searchCutOff = false
        searchMirrorDate = null
        val startedAt = com.yuriy.openradio.shared.model.net.CatalogStatus.now()
        searchJob = viewModelScope.launch {
            val result = try {
                b.getSearchResult(searchQuery(0), 0, DependencyRegistryCommon.UI_PAGE_SIZE, null).await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM search", e)
                null
            }
            if (gen != searchGen) {
                return@launch
            }
            val list = result?.value?.distinctBy { it.mediaId } ?: emptyList()
            val failed = list.isEmpty() &&
                    (result == null || result.resultCode != androidx.media3.session.LibraryResult.RESULT_SUCCESS)
            searchItems = list
            // The end is found when a page comes back empty: a page that is short after merging (duplicates, other
            // catalogs, country filter) does not mean the catalog has no more.
            searchEnd = list.isEmpty()
            searchCutOff = failed && com.yuriy.openradio.shared.model.net.CatalogStatus.cutOffSince(startedAt)
            searchMirrorDate = mirrorDateSince(startedAt)
            searchPhase = when {
                failed -> SearchPhase.ERROR
                list.isEmpty() -> SearchPhase.EMPTY
                else -> SearchPhase.RESULTS
            }
            checkStations(list, restart = true)
        }
    }

    /**
     * Asks the catalog for the most clicked stations of the phone's country (a search by country alone, the
     * catalog orders by clicks). Does nothing when they are loaded already or a request is on its way.
     */
    fun loadRegionStations() {
        val b = browser ?: return
        val code = com.yuriy.openradio.shared.model.storage.LocationStorage(
            java.lang.ref.WeakReference(getApplication<Application>())
        ).getCountryCode().uppercase(java.util.Locale.ROOT)
        if (code.length != 2 || regionAsked == code && (regionStations.isNotEmpty() || regionEmpty)) {
            return
        }
        if (regionJob?.isActive == true) {
            if (regionJobCountry == code) {
                return
            }
            // The phone is in another country than the request on its way was made for.
            regionJob?.cancel()
        }
        regionJobCountry = code
        regionJob = viewModelScope.launch {
            val list = try {
                val query = SearchQuery("", code, null, 0).encode()
                b.getSearchResult(query, 0, DependencyRegistryCommon.UI_PAGE_SIZE, null).await().value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM region", e)
                null
            }
            if (regionCountry != null && regionCountry != code) {
                // Stations of the old country must not stay under the new one.
                regionStations = emptyList()
                regionCountry = null
            }
            if (list == null) {
                // A failed answer: asked again the next time Search is shown.
                return@launch
            }
            regionAsked = code
            regionEmpty = list.isEmpty()
            if (list.isEmpty()) {
                return@launch
            }
            val names = HashSet<String>()
            regionStations = list.filter { names.add(sameStationKey(it)) }.take(REGION_COUNT)
            regionCountry = code
        }
    }

    /**
     * Plays a random station of the catalog, within the chosen country and genre if any. One request brings
     * a handful of them; the next taps take the next ones, and the player's "next" goes on with the rest.
     */
    fun playRandom() {
        val b = browser ?: return
        if (randomJob?.isActive == true) {
            return
        }
        randomFailed = false
        val scope = searchCountry to searchGenre
        if (randomScope != scope) {
            randomQueue.clear()
            randomScope = scope
        }
        if (playNextRandom()) {
            return
        }
        randomLoading = true
        randomJob = viewModelScope.launch {
            val list = try {
                val query = SearchQuery("", scope.first, scope.second, 0, System.nanoTime().toString()).encode()
                b.getSearchResult(query, 0, DependencyRegistryCommon.UI_PAGE_SIZE, null).await().value
            } catch (e: kotlinx.coroutines.CancellationException) {
                randomLoading = false
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM random", e)
                null
            }
            randomLoading = false
            val names = HashSet<String>()
            randomQueue.addAll(pickRandomCandidates(list.orEmpty()).filter { names.add(sameStationKey(it)) })
            if (playNextRandom().not()) {
                randomFailed = true
            }
        }
    }

    /**
     * The search changed while a random pick was loading: its station is not what is asked for now.
     */
    private fun cancelRandom() {
        if (randomJob?.isActive == true) {
            randomJob?.cancel()
            randomLoading = false
        }
    }

    /**
     * Stations of a random answer worth offering: playable, not the one on air, not known broken when such
     * stations are hidden.
     */
    private fun pickRandomCandidates(list: List<MediaItem>): List<MediaItem> {
        val hide = StationCheck.isHideEnabled(getApplication<Application>())
        return list.filter {
            it.mediaMetadata.isPlayable == true && isCurrent(it).not() && (hide.not() || isFailed(it).not())
        }
    }

    private fun playNextRandom(): Boolean {
        // The player may have gone on to queued ones with "next": a tap must bring a new station, not pause it.
        var item = randomQueue.removeFirstOrNull() ?: return false
        while (isCurrent(item)) {
            item = randomQueue.removeFirstOrNull() ?: return false
        }
        play(item, listOf(item) + randomQueue)
        return true
    }

    /**
     * "Retry" under the list after the next page failed several times.
     */
    fun retryMoreSearch() {
        searchMoreFailures = 0
        loadMoreSearch()
    }

    /**
     * Loads the next page of the search when the list is scrolled to its end.
     */
    fun loadMoreSearch() {
        val b = browser ?: return
        if (searchPhase != SearchPhase.RESULTS || searchLoadingMore || searchEnd || searchMoreFailures >= 3) {
            return
        }
        val gen = searchGen
        val page = searchPage + 1
        searchLoadingMore = true
        viewModelScope.launch {
            val next = try {
                b.getSearchResult(searchQuery(page), 0, DependencyRegistryCommon.UI_PAGE_SIZE, null).await().value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM search more", e)
                null
            }
            if (gen != searchGen) {
                return@launch
            }
            val known = searchItems.mapTo(HashSet()) { it.mediaId }
            val knownNames = searchItems.mapTo(HashSet()) { sameStationKey(it) }
            val fresh = next?.filter {
                known.contains(it.mediaId).not() && knownNames.add(sameStationKey(it))
            } ?: emptyList()
            var again = false
            if (next == null) {
                searchMoreFailures++
            } else if (next.isEmpty()) {
                searchEnd = true
            } else {
                searchMoreFailures = 0
                searchPage = page
                if (fresh.isEmpty()) {
                    // Only stations already shown: look further, but not forever.
                    searchRepeatPages++
                    if (searchRepeatPages >= MAX_REPEAT_PAGES) {
                        searchEnd = true
                    } else {
                        again = true
                    }
                } else {
                    searchRepeatPages = 0
                    searchItems = searchItems + fresh
                    checkStations(fresh, restart = false)
                }
            }
            searchLoadingMore = false
            if (again) {
                loadMoreSearch()
            }
        }
    }

    // endregion

    /**
     * Own stations can be deleted (long press).
     */
    val canDelete: Boolean
        get() = libraryTab == LibraryTab.MINE

    fun deleteStation(item: MediaItem) {
        com.yuriy.openradio.shared.dependencies.DependencyRegistryCommonUi.removeStationPresenter()
            .removeRadioStation(item.mediaId)
        // A deleted own station should not stay behind in Favorites.
        if (isFavorite(item)) {
            setFavorite(item.mediaId, false)
        }
        items = items.filter { it.mediaId != item.mediaId }
        stationsChanged()
    }

    /**
     * Own stations or Favorites changed outside the catalog: drop the service's cached folders,
     * then reload the root if it is shown.
     */
    fun stationsChanged() {
        val b = browser ?: return
        val stale = listOf(
            MediaId.MEDIA_ID_ROOT,
            MediaId.MEDIA_ID_LOCAL_RADIO_STATIONS_LIST,
            MediaId.MEDIA_ID_FAVORITES_LIST,
            // A station is known while any cached folder holds it: Recent too, or a deleted one would still play.
            MediaId.MEDIA_ID_RECENT_LIST
        )
        viewModelScope.launch {
            runCatching {
                b.sendCustomCommand(
                    SessionCommand(OpenRadioService.CMD_UPDATE_TREE, Bundle()),
                    OpenRadioStore.makeStaleIdsBundle(stale)
                ).await()
            }
            refresh()
        }
    }

    val canReorder: Boolean
        get() = libraryTab != LibraryTab.RECENT

    /**
     * Moves a station one place while it is dragged; [saveOrder] stores the order afterwards.
     *
     * @return False at the ends of the list.
     */
    fun moveLocal(mediaId: String, delta: Int): Boolean {
        val list = items.toMutableList()
        val from = list.indexOfFirst { it.mediaId == mediaId }
        val to = from + delta
        if (from < 0 || to !in list.indices) {
            return false
        }
        java.util.Collections.swap(list, from, to)
        items = list
        // A reload already on its way was asked before this move: its old order must not come back.
        libraryGen++
        return true
    }

    fun saveOrder() {
        if (canReorder.not()) {
            return
        }
        sendCommand(
            OpenRadioService.CMD_SET_ORDER,
            OpenRadioStore.makeSetOrderBundle(items.map { it.mediaId }, libraryTab.folderId)
        )
    }

    /**
     * Moves a station of Favorites / own stations up (-1) or down (+1) and stores the new order.
     */
    fun move(item: MediaItem, delta: Int) {
        val list = items.toMutableList()
        val from = list.indexOfFirst { it.mediaId == item.mediaId }
        val to = from + delta
        if (from < 0 || to !in list.indices) {
            return
        }
        java.util.Collections.swap(list, from, to)
        items = list
        // A reload already on its way was asked before this move: its old order must not come back.
        libraryGen++
        sendCommand(
            OpenRadioService.CMD_SET_ORDER,
            OpenRadioStore.makeSetOrderBundle(list.map { it.mediaId }, libraryTab.folderId)
        )
    }

    /**
     * Reloads the library list (and the set of favorites) from the service.
     */
    fun refresh() {
        load()
        refreshFavoriteIds()
    }

    private fun mirrorDateSince(since: Long): String? {
        val mirror = com.yuriy.openradio.shared.model.net.CatalogMirror
        if (!mirror.answeredSince(since)) {
            return null
        }
        val made = mirror.madeAt(getApplication<Application>())
        return if (made == 0L) "" else
            java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(made))
    }

    private fun load() {
        val b = browser ?: return
        val tab = libraryTab
        val gen = ++libraryGen
        loading = items.isEmpty()
        libraryError = false
        reordering = false
        viewModelScope.launch {
            val result = try {
                b.getChildren(tab.folderId, 0, DependencyRegistryCommon.UI_PAGE_SIZE, null).await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM load ${tab.folderId}", e)
                null
            }
            // Ignore late results of a section the user already left, or of an older request.
            if (gen == libraryGen) {
                val ok = result != null && result.resultCode == androidx.media3.session.LibraryResult.RESULT_SUCCESS
                loading = false
                libraryError = ok.not()
                if (ok.not()) {
                    // Keep what is shown: a failed reload must not look like an empty library.
                    return@launch
                }
                val list = result?.value?.toList() ?: emptyList()
                items = list
                if (tab == LibraryTab.FAVORITES) {
                    favoriteIds = list.mapTo(HashSet()) { stationId(it) }
                    favoriteIdsKnown = true
                }
                // Not a restart: entering the library must not cancel the check of search results.
                checkStations(list, restart = false)
            }
        }
    }

    /**
     * Which stations are in Favorites, to draw hearts of search results right.
     */
    private fun refreshFavoriteIds() {
        val b = browser ?: return
        val gen = ++favoritesGen
        viewModelScope.launch {
            val list = try {
                b.getChildren(MediaId.MEDIA_ID_FAVORITES_LIST, 0, DependencyRegistryCommon.UI_PAGE_SIZE, null)
                    .await().value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM favorites", e)
                null
            } ?: return@launch
            // An older answer, or one that started before the user's last tap, must not undo it.
            // A command still on its way: the refresh after it will bring the right answer.
            if (gen != favoritesGen || favoriteCommands > 0) {
                return@launch
            }
            favoriteIds = list.mapTo(HashSet()) { stationId(it) }
            favoriteIdsKnown = true
            // The service is the truth: a favorite changed elsewhere (notification, Android Auto) shows up too.
            favoriteOverrides.clear()
        }
    }

    /**
     * Search shown again: favorites may have changed outside the app's screens.
     */
    fun syncFavorites() {
        refreshFavoriteIds()
    }

    private fun readVolume() {
        val max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        volume = if (max <= 0) {
            0f
        } else {
            audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
        }
    }

    /**
     * Sets the phone's media volume (the same one as its volume buttons).
     */
    fun changeVolume(value: Float) {
        val v = value.coerceIn(0f, 1f)
        val max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        runCatching {
            audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(v * max), 0)
        }
        volume = v
    }

    /**
     * The app's own player volume used to be a setting; it is gone, so a lowered one is put back to full.
     */
    private fun resetPlayerVolume() {
        val app = getApplication<Application>()
        val full = OpenRadioService.MASTER_VOLUME_DEFAULT
        if (AppPreferencesManager.getMasterVolume(app, full) >= full) {
            return
        }
        AppPreferencesManager.setMasterVolume(app, full)
        sendCommand(OpenRadioService.CMD_MASTER_VOLUME_CHANGED, OpenRadioStore.makeMasterVolumeChangedBundle(full))
    }

    /**
     * Name (letters and digits) and country of a station, to spot the same station listed twice.
     */
    private fun sameStationKey(item: MediaItem): String {
        val md = item.mediaMetadata
        return (md.title?.toString() ?: "").lowercase().filter { it.isLetterOrDigit() } + "|" + (md.subtitle ?: "")
    }

    // region Genre and country as search options

    /**
     * Genres for the search filter, most stations first (each item's subtitle tells how many). Null when they
     * could not be loaded.
     */
    suspend fun loadGenres(): List<MediaItem>? {
        val b = browser ?: return null
        return try {
            val result = b.getChildren(MediaId.MEDIA_ID_ALL_CATEGORIES, 0, DependencyRegistryCommon.UI_PAGE_SIZE, null)
                .await()
            if (result.resultCode != androidx.media3.session.LibraryResult.RESULT_SUCCESS) {
                null
            } else {
                // The catalog always has genres: an empty list is a failed load.
                result.value?.toList()?.takeIf { it.isNotEmpty() }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("RVM genres", e)
            null
        }
    }

    // endregion

    // region Station check

    private fun stationId(item: MediaItem): String = MediaId.normalizeFromSearchId(item.mediaId)

    /**
     * Known not to play here with the current settings.
     */
    fun isFailed(item: MediaItem): Boolean {
        @Suppress("UNUSED_VARIABLE") val v = checkVersion
        return item.mediaMetadata.isPlayable == true && StationCheck.isBad(StationCheck.status(stationId(item)))
    }

    /**
     * Starts and then stops after the first seconds: the network cuts the connection to its server.
     */
    fun isCutOff(item: MediaItem): Boolean {
        @Suppress("UNUSED_VARIABLE") val v = checkVersion
        return item.mediaMetadata.isPlayable == true && StationCheck.status(stationId(item)) == StationCheck.Status.CUT_OFF
    }

    /**
     * All connections go through the user's proxy (saving it restarts the check, so [checkVersion] follows it).
     */
    val proxyOn: Boolean
        get() {
            @Suppress("UNUSED_VARIABLE") val v = checkVersion
            return com.yuriy.openradio.shared.model.net.NetProxy.isOn()
        }

    /**
     * What the library section shows.
     */
    val shownItems: List<MediaItem>
        get() = items

    /**
     * Search results; stations known not to play are left out when the setting "hide stations that do not play"
     * is on (the library lists show everything: the user put those stations there).
     */
    val shownSearchItems: List<MediaItem>
        get() {
            if (StationCheck.isHideEnabled(getApplication<Application>()).not()) {
                return searchItems
            }
            return searchItems.filter { isFailed(it).not() }
        }

    /**
     * Checks the stations of a list that have no fresh result, a few at a time, in the background.
     */
    private fun checkStations(list: List<MediaItem>, restart: Boolean) {
        val app = getApplication<Application>()
        val todo = list.filter {
            it.mediaMetadata.isPlayable == true && StationCheck.status(stationId(it)) == null &&
                    MediaItemHelper.getStreamUrl(it.mediaMetadata.extras).isNotEmpty()
        }
        if (restart) {
            checkJob?.cancel()
            checking = 0
        }
        if (todo.isEmpty()) {
            return
        }
        val previous = if (restart) null else checkJob
        checkJob = viewModelScope.launch {
            previous?.join()
            checking += todo.size
            val gate = kotlinx.coroutines.sync.Semaphore(CHECK_PARALLEL)
            try {
                kotlinx.coroutines.coroutineScope {
                    for (item in todo) {
                        launch(kotlinx.coroutines.Dispatchers.IO) {
                            gate.acquire()
                            try {
                                StationCheck.probe(app, stationId(item), MediaItemHelper.getStreamUrl(item.mediaMetadata.extras))
                            } catch (e: Exception) {
                                AppLogger.e("RVM check ${item.mediaId}", e)
                            } finally {
                                gate.release()
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { checking-- }
                            }
                        }
                    }
                }
            } finally {
                checking = 0
            }
        }
    }

    /**
     * Settings changed what can play, or the user asked to check again.
     */
    fun recheckStations() {
        checkStations(items + searchItems, restart = true)
    }

    // endregion

    /**
     * Plays [item]; [source] is the list it was picked from, the player goes on with the next stations of it.
     */
    fun play(item: MediaItem, source: List<MediaItem>) {
        val b = browser ?: return
        if (isCurrent(item) && b.playbackState != Player.STATE_IDLE) {
            togglePlay()
            return
        }
        val playlist = source.filter { it.mediaMetadata.isPlayable == true }.ifEmpty { listOf(item) }
        val index = playlist.indexOfFirst { it.mediaId == item.mediaId }.coerceAtLeast(0)
        b.setMediaItems(playlist, index, C.TIME_UNSET)
        b.prepare()
        b.play()
    }

    fun togglePlay() {
        val b = browser ?: return
        if (b.isPlaying) {
            b.pause()
        } else {
            if (b.playbackState == Player.STATE_IDLE) {
                b.prepare()
            }
            b.play()
        }
    }

    fun next() {
        browser?.seekToNextMediaItem()
    }

    fun previous() {
        browser?.seekToPreviousMediaItem()
    }

    fun toggleFavorite(item: MediaItem) {
        setFavorite(item.mediaId, isFavorite(item).not())
    }

    fun toggleNowPlayingFavorite() {
        val id = currentMediaId ?: return
        setFavorite(id, isNowPlayingFavorite().not())
    }

    private fun setFavorite(mediaId: String, favorite: Boolean) {
        val b = browser ?: return
        favoriteOverrides[MediaId.normalizeFromSearchId(mediaId)] = favorite
        // Refreshes already in flight were asked before this tap: drop their answers.
        favoritesGen++
        favoriteCommands++
        val args = OpenRadioStore.makeUpdateIsFavoriteBundle(mediaId)
        // The service names the command after the current state: "FAVORITE_OFF" turns it on.
        val command = if (favorite) OpenRadioService.CMD_FAVORITE_OFF else OpenRadioService.CMD_FAVORITE_ON
        viewModelScope.launch {
            var failed = false
            try {
                b.sendCustomCommand(SessionCommand(command, Bundle()), args).await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                favoriteCommands--
                throw e
            } catch (e: Exception) {
                AppLogger.e("RVM favorite", e)
                failed = true
            }
            favoriteCommands--
            if (failed.not() && libraryTab == LibraryTab.FAVORITES) {
                load()
            }
            // After a failure this shows what the service really has.
            refreshFavoriteIds()
        }
    }

    /**
     * Stops playback and the service (the app's "close").
     */
    fun stopService() {
        sendCommand(OpenRadioService.CMD_STOP_SERVICE)
    }

    /**
     * Sends a custom command of [OpenRadioService] (settings changes, cache, stop).
     */
    fun sendCommand(command: String, args: Bundle = Bundle()) {
        val b = browser ?: return
        viewModelScope.launch {
            runCatching {
                b.sendCustomCommand(SessionCommand(command, Bundle()), args).await()
            }.onFailure { AppLogger.e("RVM command $command", it) }
        }
    }

    private fun syncPlayer(player: Player) {
        val previousId = currentMediaId
        // The station's own subtitle (its country) is shown until the stream names a track; the player
        // later writes the track into the item's subtitle, so remember it only when the station changes.
        if (player.currentMediaItem?.mediaId != previousId) {
            stationSubtitle = player.currentMediaItem?.mediaMetadata?.subtitle?.toString()?.trim()
            hasPlayedCurrent = false
            // Heard already (the player went on with "next"): the "Random station" button must not bring it again.
            player.currentMediaItem?.let { now -> randomQueue.removeAll { it.mediaId == now.mediaId } }
        }
        if (player.isPlaying) {
            hasPlayedCurrent = true
        }
        nowPlaying = if (player.currentMediaItem != null) player.mediaMetadata else null
        currentMediaId = player.currentMediaItem?.mediaId
        nowPlaying?.let { recordTrack(it) }
        isPlaying = player.isPlaying
        isBuffering = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
    }

    /**
     * The current track ("Artist - Title"), or null for station texts like "Live stream".
     */
    fun trackOf(md: MediaMetadata?): String? {
        md ?: return null
        val text = (md.subtitle ?: md.artist)?.toString()?.trim()
        if (text.isNullOrEmpty() || text == md.title?.toString()?.trim() || text in notTracks || isErrorText(text) ||
            text == stationSubtitle
        ) {
            return null
        }
        return text
    }

    private fun recordTrack(md: MediaMetadata) {
        val track = trackOf(md) ?: return
        if (history.firstOrNull()?.track == track) {
            return
        }
        history.add(0, TrackEntry(System.currentTimeMillis(), md.title?.toString()?.trim() ?: "", track))
        while (history.size > MAX_HISTORY) {
            history.removeAt(history.lastIndex)
        }
        saveHistory()
    }

    fun clearHistory() {
        history.clear()
        saveHistory()
    }

    private fun saveHistory() {
        val array = org.json.JSONArray()
        history.forEach {
            array.put(org.json.JSONObject().put("t", it.time).put("s", it.station).put("k", it.track))
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    private fun loadHistory() {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return
        runCatching {
            val array = org.json.JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                history.add(TrackEntry(o.getLong("t"), o.getString("s"), o.getString("k")))
            }
        }
    }

    override fun onCleared() {
        StationCheck.removeListener(checkListener)
        runCatching { getApplication<Application>().unregisterReceiver(volumeReceiver) }
        browser?.let {
            it.removeListener(playerListener)
            it.release()
        }
        browser = null
        super.onCleared()
    }

    companion object {
        private const val MAX_HISTORY = 100
        private const val KEY_HISTORY = "history"
        private const val SEARCH_PAUSE_MS = 450L
        private const val CHECK_PARALLEL = 4
        private const val MAX_REPEAT_PAGES = 3
        private const val REGION_COUNT = 4
        private const val KEY_TAB = "libraryTab"
        private const val KEY_QUERY = "searchText"
        private const val KEY_COUNTRY = "searchCountry"
        private const val KEY_GENRE = "searchGenre"
    }
}
