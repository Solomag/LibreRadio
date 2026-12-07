/*
 * Copyright 2014 - 2023 The "Open Radio" Project. Author: Chernyshov Yuriy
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

package com.yuriy.openradio.shared.service

import com.yuriy.openradio.shared.model.net.CatalogStatus
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.annotation.MainThread
import androidx.annotation.UiThread
import androidx.media.utils.MediaConstants
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.yuriy.openradio.R
import com.yuriy.openradio.shared.broadcast.BTConnectionReceiver
import com.yuriy.openradio.shared.broadcast.BecomingNoisyReceiver
import com.yuriy.openradio.shared.dependencies.DependencyRegistryCommon
import com.yuriy.openradio.shared.extentions.isEnded
import com.yuriy.openradio.shared.extentions.isPlayEnabled
import com.yuriy.openradio.shared.model.media.BrowseTree
import com.yuriy.openradio.shared.model.media.MediaId
import com.yuriy.openradio.shared.model.media.RadioStationManagerLayerListener
import com.yuriy.openradio.shared.model.media.RadioStation
import com.yuriy.openradio.shared.model.media.getStreamUrlFixed
import com.yuriy.openradio.shared.model.media.isInvalid
import com.yuriy.openradio.shared.model.media.item.MediaItemCommand
import com.yuriy.openradio.shared.model.media.item.MediaItemCommandDependencies
import com.yuriy.openradio.shared.model.net.NetworkMonitorListener
import com.yuriy.openradio.shared.model.net.UrlLayer
import com.yuriy.openradio.shared.model.storage.AppPreferencesManager
import com.yuriy.openradio.shared.model.timer.SleepTimerListener
import com.yuriy.openradio.shared.service.location.Country
import com.yuriy.openradio.shared.service.player.OpenRadioPlayer
import com.yuriy.openradio.shared.utils.AnalyticsUtils
import com.yuriy.openradio.shared.utils.AppLogger
import com.yuriy.openradio.shared.utils.AppUtils
import com.yuriy.openradio.shared.utils.IntentUtils
import com.yuriy.openradio.shared.utils.MediaItemBuilder
import com.yuriy.openradio.shared.utils.MediaItemHelper
import com.yuriy.openradio.shared.utils.NetUtils
import com.yuriy.openradio.shared.utils.SafeToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.TreeSet
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * Created by Yuriy Chernyshov
 * At Android Studio
 * On 12/13/14
 * E-Mail: chernyshov.yuriy@gmail.com
 */
@UnstableApi
class OpenRadioService : MediaLibraryService() {

    /**
     * Player to play Radio stream.
     */
    private val mPlayer by lazy {
        OpenRadioPlayer(
            applicationContext,
            PlayerListener(),
            mPresenter.getEqualizerLayer(),
            mBrowseTree,
            mPresenter.getCastLayer()
        )
    }

    /**
     * Media Session.
     */
    private lateinit var mSession: MediaLibrarySession
    private var mBrowser: MediaSession.ControllerInfo? = null
    private var mCurrentSearchQuery = AppUtils.EMPTY_STRING
    // The folder of the last "Random station" answer; the one before it is dropped when a new one comes.
    private var mLastRandomQuery: String? = null

    /**
     * Track selected Radio Station.
     */
    private var mActiveRS = RadioStation.INVALID_INSTANCE
    private val mUiScope: CoroutineScope
    private val mScope: CoroutineScope
    private val mCommandScope: CoroutineScope

    private val mBTConnectionReceiver = BTConnectionReceiver(

        object : BTConnectionReceiver.Listener {
            override fun onSameDeviceConnected() {
                handleBTSameDeviceConnected()
            }

            override fun onDisconnected() {
                callPause()
            }
        }
    )
    private var mNoisyAudioStreamReceiver = BecomingNoisyReceiver(

        object : BecomingNoisyReceiver.Listener {
            override fun onAudioBecomingNoisy() {
                callPause()
            }
        }
    )
    private val mNetMonitorListener = NetworkMonitorListenerImpl()

    private val mStartIds: ConcurrentLinkedQueue<Int>
    private var mCurrentParentId = AppUtils.EMPTY_STRING
    private var mIsRestoreState = false
    private lateinit var mPresenter: OpenRadioServicePresenter
    private val mSleepTimerListener = SleepTimerListenerImpl()

    private val mBrowseTree: BrowseTree by lazy {
        BrowseTree()
    }

    private val mExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var mFavoriteCommands: List<CommandButton>

    /**
     * Default constructor.
     */
    init {
        TAG = "ORS[" + hashCode() + "]"
        DependencyRegistryCommon.inject(this)
        mStartIds = ConcurrentLinkedQueue()
        mUiScope = CoroutineScope(Dispatchers.Main)
        mScope = CoroutineScope(Dispatchers.IO)
        mCommandScope = CoroutineScope(Dispatchers.IO)
    }

    interface ResultListener {

        fun onResult(
            items: List<MediaItem> = ArrayList(),
            radioStations: Set<RadioStation> = TreeSet(),
            pageNumber: Int = UrlLayer.FIRST_PAGE_INDEX
        )
    }

    fun configureWith(presenter: OpenRadioServicePresenter) {
        mPresenter = presenter
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mSession
    }

    override fun onCreate() {
        super.onCreate()
        AppLogger.i("$TAG on create")
        if (AppPreferencesManager.lastKnownRadioStationEnabled(applicationContext)) {
            setActiveRS(mPresenter.getLastRadioStation())
        }
        registerReceivers()
        DependencyRegistryCommon.setStationsListener(mStationsListener)
        // Home screen widget and quick settings tile follow the player.
        mPlayer.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                publishNowPlaying()
            }

            // The stream's track names arrive here only (OpenRadioPlayer does not raise onEvents for them).
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                publishNowPlaying(mediaMetadata.takeIf {
                    it.title?.toString()?.trim() == mPlayer.currentMediaItem?.mediaMetadata?.title?.toString()?.trim()
                })
            }
        })
        mSession = with(
            MediaLibrarySession.Builder(
                this, mPlayer, ServiceCallback()
            )
        ) {
            setId(packageName)
            packageManager?.getLaunchIntentForPackage(packageName)?.let { sessionIntent ->
                setSessionActivity(
                    PendingIntent.getActivity(
                        this@OpenRadioService,
                        0,
                        sessionIntent,
                        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE
                        else PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            }
            build()
        }

        mFavoriteCommands = listOf(
            CommandButton.Builder()
                .setDisplayName(getString(R.string.favorite))
                .setEnabled(true)
                .setIconResId(R.drawable.ic_favorite_off)
                .setSessionCommand(SessionCommand(CMD_FAVORITE_OFF, Bundle()))
                .build(),
            CommandButton.Builder()
                .setDisplayName(getString(R.string.favorite))
                .setEnabled(true)
                .setIconResId(R.drawable.ic_favorite_on)
                .setSessionCommand(SessionCommand(CMD_FAVORITE_ON, Bundle()))
                .build()
        )

        updateFavoriteState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.i("$TAG on start $intent ${IntentUtils.intentBundleToString(intent)}, id:$startId")
        mStartIds.add(startId)
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.i("$TAG on destroy")
        DependencyRegistryCommon.setStationsListener(null)
        val state = com.yuriy.openradio.shared.widget.NowPlaying.load(applicationContext)
        com.yuriy.openradio.shared.widget.NowPlaying.publish(applicationContext, state.station, state.track, false)
        mUiScope.cancel("Cancel on destroy")
        mScope.cancel("Cancel on destroy")
        unregisterReceivers()
        mPresenter.close()
        mSession.run {
            release()
            if (player.playbackState != Player.STATE_IDLE) {
                player.release()
            }
        }
    }

    private fun maybeNotifyRootChanged() {
        // To force update Favorite menu tab.
        var mediaId = MediaId.MEDIA_ID_ROOT
        if (mCurrentParentId == MediaId.MEDIA_ID_FAVORITES_LIST && mPresenter.getAllFavorites().isNotEmpty()) {
            // To force update Favorites list.
            mediaId = MediaId.MEDIA_ID_FAVORITES_LIST
        }
        notifyChildrenChanged(mediaId)
    }

    /**
     * Station, track and play state for the widget and the tile.
     */
    private fun publishNowPlaying(streamMetadata: androidx.media3.common.MediaMetadata? = null) {
        val item = mPlayer.currentMediaItem
        val station = item?.mediaMetadata?.title?.toString()?.trim()?.ifEmpty { null } ?: mActiveRS.name.trim()
        // The player puts the stream's "Artist - Title" into the subtitle of the current item;
        // before that the subtitle is the station's country.
        val text = (streamMetadata?.subtitle ?: item?.mediaMetadata?.subtitle ?: mPlayer.mediaMetadata.subtitle)
            ?.toString()?.trim() ?: ""
        val ignored = setOf(
            station,
            mActiveRS.country.trim(),
            com.yuriy.openradio.shared.service.location.LocationService.displayCountryName(mActiveRS.countryCode),
            getString(R.string.media_description_default),
            getString(R.string.buffering_infinite)
        )
        val track = if (text in ignored) "" else text
        com.yuriy.openradio.shared.widget.NowPlaying.publish(applicationContext, station, track, mPlayer.isPlaying)
    }

    private fun registerReceivers() {
        mBTConnectionReceiver.register(applicationContext)
        mNoisyAudioStreamReceiver.register(applicationContext)
        mPresenter.startNetworkMonitor(applicationContext, mNetMonitorListener)
        mPresenter.getSleepTimerModel().addSleepTimerListener(mSleepTimerListener)
    }

    private fun unregisterReceivers() {
        mBTConnectionReceiver.unregister(applicationContext)
        mNoisyAudioStreamReceiver.unregister(applicationContext)
        mPresenter.stopNetworkMonitor(applicationContext)
        mPresenter.getSleepTimerModel().removeSleepTimerListener(mSleepTimerListener)
    }

    private fun updateFavoriteState() {
        if (mActiveRS != RadioStation.INVALID_INSTANCE) {
            val command =
                if (mPresenter.isRadioStationFavorite(mActiveRS)) mFavoriteCommands[1] else mFavoriteCommands[0]
            mSession.setCustomLayout(listOf(command))
        }
    }

    /**
     * Own stations changed from any UI (legacy, TV, Auto, modern): drop every cached folder that may hold one,
     * or a deleted station stays in the index and playable from Recent.
     */
    private val mStationsListener = object : RadioStationManagerLayerListener {

        override fun notifyChildrenChangedBundle(parentId: String) {
            mUiScope.launch { notifyChildrenChanged(parentId) }
        }

        override fun removeByMediaIdBundle(mediaId: String) {
            mUiScope.launch {
                for (folder in FOLDERS_WITH_OWN_STATIONS) {
                    mBrowseTree.invalidate(folder)
                    notifyChildrenChanged(folder)
                }
            }
        }
    }

    private fun notifyChildrenChanged(mediaId: String) {
        mBrowser?.let {
            mBrowseTree.invalidate(mediaId)
            mSession.notifyChildrenChanged(it, mediaId, 250, null)
        }
    }

    /**
     * @param exception
     */
    private fun onHandledError(exception: PlaybackException) {
        AppLogger.e("$TAG player handled exception", exception)
        val throwable = exception.cause
        if (throwable is UnrecognizedInputFormatException) {
            handleUnrecognizedInputFormatException()
        }
    }

    /**
     * Handles exception related to unrecognized url. Try to parse url deeply to extract actual stream one from
     * playlist.
     */
    private fun handleUnrecognizedInputFormatException() {
        // The item that failed, not mActiveRS: that one changes only once a station plays,
        // so for a freshly tapped playlist station it is still the previous station.
        val item = mPlayer.currentMediaItem
        val mediaId = item?.mediaId.orEmpty()
        val playlistUrl = PlaylistFallback.playlistUrl(
            mediaId, item?.localConfiguration?.uri?.toString(), mActiveRS.id, mActiveRS.getStreamUrlFixed()
        )
        AnalyticsUtils.logMessage("UnrecognizedInputFormat:$playlistUrl")
        handleStopRequest()
        if (playlistUrl.isEmpty()) {
            AppLogger.e("HandleUnrecognizedInputFormatException with empty URL")
            return
        }
        mScope.launch(Dispatchers.IO) {
            val urls = withTimeoutOrNull(API_CALL_TIMEOUT_MS) {
                NetUtils.extractUrlsFromPlaylist(applicationContext, playlistUrl)
            }
            if (urls == null) {
                AppLogger.e("$TAG playlist $playlistUrl not loaded in $API_CALL_TIMEOUT_MS ms")
            }
            mUiScope.launch {
                // Silently clear last references and try to restart:
                handlePlayListUrlsExtracted(mediaId, urls ?: emptyArray())
            }
        }
    }

    @UiThread
    private fun handlePlayListUrlsExtracted(mediaId: String, urls: Array<String>) {
        val item = mPlayer.currentMediaItem
        if (!PlaylistFallback.isStillCurrent(mediaId, item?.mediaId)) {
            // Another station was chosen while the playlist was loading: leave it alone.
            AppLogger.i("$TAG playlist of $mediaId extracted, but ${item?.mediaId} is current now")
            return
        }
        // A failed download gives [""], not an empty array.
        val streamUrl = PlaylistFallback.firstStreamUrl(urls)
        if (streamUrl == null || item == null) {
            handleStopRequest()
            return
        }
        val newItem = item.buildUpon().setUri(streamUrl).build()
        val index = mPlayer.currentMediaItemIndex
        mPlayer.replaceMediaItem(index, newItem)
        // A stopped player replaces by remove + add and its position slides to another item
        // (seen on a phone: the previous station played instead of the new one).
        if (mPlayer.currentMediaItemIndex != index) {
            mPlayer.seekToDefaultPosition(index)
        }
        AppLogger.i("$TAG playlist of $mediaId -> $streamUrl, now ${mPlayer.currentMediaItem?.mediaId}")
        handlePlayRequestUiThread()
    }

    /**
     * Return Radio Station object by provided Media Id.
     *
     * @param mediaId Media Id of the station.
     *
     * @return [RadioStation] or `null`.
     */
    private fun getRadioStationByMediaId(mediaId: String?): RadioStation {
        if (mediaId.isNullOrEmpty()) {
            AppLogger.e("$TAG get rs by invalid id")
            return RadioStation.INVALID_INSTANCE
        }
        return mBrowseTree.getRadioStationByMediaId(mediaId)
    }

    /**
     * Handle a request to play Radio Station.
     */
    private fun handlePlayRequest() {
        mUiScope.launch {
            handlePlayRequestUiThread()
        }
    }

    private fun handlePlayRequestUiThread() {
        if (mPresenter.isMobileNetwork() &&
            mPresenter.getUseMobile().not()
        ) {
            SafeToast.showAnyThread(
                applicationContext,
                getString(R.string.mobile_network_disabled)
            )
            return
        }
        mPlayer.prepare()
        mPlayer.play()
    }

    private fun handleClearCache(context: Context) {
        mScope.launch {
            mPresenter.clear()
            SafeToast.showAnyThread(context, getString(R.string.clear_completed))
        }
    }

    private fun handleMasterVolumeChanged(context: Context, masterVolume: Int) {
        AppPreferencesManager.setMasterVolume(context, masterVolume)
        mUiScope.launch {
            mPlayer.volume = masterVolume / 100.0f
        }
    }

    /**
     * Handle a request to pause radio stream with reason provided.
     */
    private fun handlePauseRequest() {
        mUiScope.launch { mPlayer.pause() }
    }

    private fun closeService() {
        handleStopRequest()
        stopSelfResultInt()
        // TODO: There is on start command received after stop command ... need to find out the reason.
        //       Also, when swipe the UI, progress indicator still on for the current media.
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    /**
     * Handle a request to stop music.
     */
    private fun handleStopRequest() {
        mUiScope.launch { mPlayer.stop() }
    }

    private fun togglePlayableItem() {
        when {
            mPlayer.isPlaying -> mPlayer.pause()
            mPlayer.isPlayEnabled -> mPlayer.play()
            mPlayer.isEnded -> mPlayer.seekTo(C.TIME_UNSET)
            // Stopped by an error: start the current station again.
            mPlayer.mediaItemCount > 0 -> {
                mPlayer.prepare()
                mPlayer.play()
            }
            // Nothing loaded (widget / tile / headset right after start): the last station.
            mPlayer.mediaItemCount == 0 && startLastStation() -> Unit
            else -> {
                AppLogger.e(
                    "$TAG unhandled toggle case " +
                            "playing:${mPlayer.isPlaying} " +
                            "play enabled:${mPlayer.isPlayEnabled} " +
                            "play ended:${mPlayer.isEnded} "
                )
            }
        }
    }

    /**
     * Loads and plays the last played station.
     *
     * @return False if there is none.
     */
    private fun startLastStation(): Boolean {
        val rs = if (mActiveRS.isInvalid()) mPresenter.getLastRadioStation() else mActiveRS
        if (rs.isInvalid()) {
            return false
        }
        setActiveRS(rs)
        mPlayer.setMediaItem(MediaItemBuilder.buildPlayable(rs, mPresenter.isRadioStationFavorite(rs)))
        mPlayer.prepare()
        mPlayer.play()
        return true
    }

    private fun stopSelfResultInt() {
        AppLogger.i("$TAG stop self with size of ${mStartIds.size}")
        while (mStartIds.isEmpty().not()) {
            val id = mStartIds.poll() ?: continue
            val result = stopSelfResult(id)
            AppLogger.i("$TAG service " + (if (result) "stopped" else "not stopped") + " for $id")
        }
    }

    /**
     * Handles event when Bluetooth connected to same device within application lifetime.
     */
    private fun handleBTSameDeviceConnected() {
        val autoPlay = AppPreferencesManager.isBtAutoPlay(applicationContext)
        if (autoPlay.not()) {
            return
        }
        handlePlayRequest()
    }

    private fun callPause() {
        handlePauseRequest()
    }

    private fun callPlayFromNetworkConnected() {
        if (mPlayer.isStoppedByNetwork().not()) {
            return
        }
        // One attempt per network error.
        mPlayer.clearStoppedByNetwork()
        // Never start over another app that is playing now (e.g. an audiobook).
        val audio = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager
        if (audio?.isMusicActive == true) {
            AppLogger.i("$TAG network back, but other audio is playing: no resume")
            return
        }
        handlePlayRequest()
    }

    private fun setActiveRS(value: RadioStation) {
        if (value.isInvalid()) {
            AppLogger.w("$TAG cant set invalid ars")
            return
        }
        mActiveRS = value
        AppLogger.i("$TAG set ars $mActiveRS")
    }

    @MainThread
    private fun maybeCreateInitialPlaylist() {
        val rs = mActiveRS
        if (rs == RadioStation.INVALID_INSTANCE) {
            return
        }
        val mediaItemCount = mPlayer.mediaItemCount
        if (mediaItemCount != 0) {
            return
        }
        // The restored station keeps its heart in the now playing views.
        val rsPlayable = MediaItemBuilder.buildPlayable(rs, mPresenter.isRadioStationFavorite(rs))
        val list = mutableListOf<MediaItem>()
        val radioStations = TreeSet<RadioStation>()
        // Create a NPL:
        mScope.launch {
            AppLogger.d("$TAG create init npl")
            var radios = mPresenter.getAllFavorites()
            if (radios.isEmpty().not()) {
                AppLogger.d("$TAG create init npl fill with fav")
                radioStations.addAll(radios)
            } else {
                AppLogger.d("$TAG create init npl fill with new stations")
                radios = mPresenter.getNewStations()
                radioStations.addAll(radios)
            }
            AppLogger.d("$TAG create init npl with ${radioStations.size}")
            var isActiveStationFound = false
            for (item in radioStations) {
                val playable = MediaItemBuilder.buildPlayable(item, mPresenter.isRadioStationFavorite(item))
                if (item.id == rs.id) {
                    isActiveStationFound = true
                }
                list.add(playable)
            }
            if (isActiveStationFound.not()) {
                list.add(0, rsPlayable)
            }
        }.invokeOnCompletion {
            mUiScope.launch {
                // This is needed for Media Browser when framework will require media item by id and the view will contain
                // Browsables only:
                mBrowseTree[rs.id] = BrowseTree.BrowseData(list, radioStations)
                val pos = list.indexOf(rsPlayable)
                mPlayer.setMediaItems(list, pos, C.TIME_UNSET)
                handlePlayRequestUiThread()
            }
        }
    }


    /**
     * Listener for Exo Player events.
     */
    private inner class PlayerListener : OpenRadioPlayer.Listener {

        override fun onHandledError(error: PlaybackException) {
            this@OpenRadioService.onHandledError(error)
        }

        override fun onPlaybackStateChanged(mediaItem: MediaItem) {
            mScope.launch {
                // A station started without browsing (the last one on start, widget, tile) is not in the
                // browse tree; it is the active station then.
                val fromTree = mBrowseTree.getRadioStationByMediaId(mediaItem.mediaId)
                val active = mActiveRS
                val station = if (fromTree == RadioStation.INVALID_INSTANCE &&
                    active.isInvalid().not() &&
                    MediaId.normalizeFromSearchId(active.id) == MediaId.normalizeFromSearchId(mediaItem.mediaId)
                ) {
                    active
                } else {
                    fromTree
                }
                station.let {
                    if (mediaItem.mediaMetadata.isPlayable == false) {
                        return@let
                    }
                    // TODO: Investigate why metadata with valid fields has empty media id.
                    if (it == RadioStation.INVALID_INSTANCE) {
                        AppLogger.w("$TAG playable has empty media id $it")
                        return@let
                    }
                    setActiveRS(it)
                    mPresenter.setLastRadioStation(it)
                    val recentChanged = mPresenter.pushRecent(it)
                    mUiScope.launch {
                        // Update custom commands:
                        updateFavoriteState()
                        if (recentChanged) {
                            // The root shows "Recent" once something was played.
                            mBrowseTree.invalidate(MediaId.MEDIA_ID_RECENT_LIST)
                            mBrowseTree.invalidate(MediaId.MEDIA_ID_ROOT)
                        }
                    }
                }
            }
        }
    }

    private inner class NetworkMonitorListenerImpl : NetworkMonitorListener {

        override fun onConnectivityChange(isConnected: Boolean) {
            if (isConnected.not()) {
                return
            }
            if (mPresenter.isMobileNetwork() &&
                mPresenter.getUseMobile().not()
            ) {
                SafeToast.showAnyThread(
                    applicationContext,
                    getString(R.string.mobile_network_disabled)
                )
                callPause()
                return
            }
            callPlayFromNetworkConnected()
        }
    }

    private inner class SleepTimerListenerImpl : SleepTimerListener {

        override fun onComplete() {
            AppLogger.i("$TAG on sleep timer completed")
            mUiScope.launch {
                closeService()
            }
        }
    }

    private inner class ServiceCallback : MediaLibrarySession.Callback {

        private val mSessionCmdSuccess = Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        private val mSessionCmdNotSupported =
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            AppLogger.d("$TAG [$controller] Playback Resumption")
            mBrowser = controller
            val mediaItemCount = mPlayer.mediaItemCount
            if (mediaItemCount != 0) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
                )
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    mPlayer.getPlaylist(), mPlayer.currentMediaItemIndex, 0
                )
            )
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            AppLogger.d("$TAG [$controllerInfo] Media Button Event $intent")
            mBrowser = controllerInfo
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }

        override fun onSubscribe(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            AppLogger.d("$TAG [$browser] Subscribe to $parentId")
            mBrowser = browser
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onUnsubscribe(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String
        ): ListenableFuture<LibraryResult<Void>> {
            AppLogger.d("$TAG [$browser] Unsubscribe from $parentId")
            mBrowser = browser
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        @UnstableApi
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            AnalyticsUtils.logMessage(
                "$TAG [$browser] GetLibraryRoot for clientPkgName=${browser.packageName}, clientUid=${browser.uid}"
            )
            mBrowser = browser
            val rootExtras = Bundle().apply {
                putBoolean(
                    MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED,
                    true
                )
            }
            //mIsRestoreState = OpenRadioStore.getRestoreState(rootHints)
            val libraryParams = LibraryParams.Builder().setExtras(rootExtras).build()
            return Futures.immediateFuture(
                LibraryResult.ofItem(MediaItemBuilder.buildRootMediaItem(), libraryParams)
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            AppLogger.d("$TAG [$browser] GetChildren for $parentId page $page pageSize $pageSize")
            mBrowser = browser
            val requestedAt = CatalogStatus.now()
            return callWhenSourceReady(parentId, page, pageSize) {
                val list = mBrowseTree[parentId] ?: ImmutableList.of()
                // Media3 rejects results larger than the requested page size (crash), so never exceed it.
                val sublist = pageOf(list, it, pageSize)
                AppLogger.d("$TAG GetChildren for $parentId page $page return ${sublist.size}|${list.size} from pos:$it")
                // Nothing because the catalog did not answer: tell the UI, so it does not show an empty folder.
                if (sublist.isEmpty() && CatalogStatus.failedSince(requestedAt)) {
                    return@callWhenSourceReady LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO)
                }
                LibraryResult.ofItemList(
                    sublist,
                    LibraryParams.Builder().build()
                )
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            AppLogger.d("$TAG [$browser] GetItem for $mediaId")
            mBrowser = browser
            val item = mBrowseTree.getMediaItemByMediaId(mediaId)
                ?: return Futures.immediateFuture(
                    LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                )
            return Futures.immediateFuture(LibraryResult.ofItem(item, LibraryParams.Builder().build()))
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            AppLogger.d("$TAG [$browser] Search for '$query'")
            mBrowser = browser
            mCurrentSearchQuery = query
            return callWhenSearchReady(query) {
                mSession.notifySearchResultChanged(browser, query, it, params)
                LibraryResult.ofVoid()
            }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            mBrowser = browser
            // This happens when search item clicked, browser provides no clue as to the query the item belongs to.
            // Maybe redesign is needed?
            val queryStr = if (query == AppUtils.USE_CUR_SEARCH_QUERY) {
                mCurrentSearchQuery
            } else {
                mCurrentSearchQuery = query
                query
            }
            val list = mBrowseTree[queryStr] ?: mutableListOf()
            // TODO:
            //val fromIndex = max(page * pageSize, list.size - 1)
            //val toIndex = max(fromIndex + pageSize, list.size)
            AppLogger.d("$TAG [$browser] GetSearchResult for '$queryStr'")
            // This happens when Search involved from non Automotive UI (onSearch is skipped currently).
            // Maybe need to redesign?
            if (list.isEmpty()) {
                val requestedAt = CatalogStatus.now()
                return callWhenSearchReady(queryStr) {
                    val found = pageOf(mBrowseTree[queryStr] ?: mutableListOf(), page * pageSize, pageSize)
                    if (found.isEmpty() && CatalogStatus.failedSince(requestedAt)) {
                        LibraryResult.ofError(LibraryResult.RESULT_ERROR_IO)
                    } else {
                        LibraryResult.ofItemList(found, LibraryParams.Builder().build())
                    }
                }
            }
            return Futures.immediateFuture(
                LibraryResult.ofItemList(
                    pageOf(list, page * pageSize, pageSize),
                    LibraryParams.Builder().build()
                )
            )
        }

        /**
         * Items [from, from + pageSize) of [list], clamped to its bounds.
         */
        private fun pageOf(list: List<MediaItem>, from: Int, pageSize: Int): List<MediaItem> {
            val start = from.coerceIn(0, list.size)
            val end = if (pageSize > 0) minOf(list.size, start + pageSize) else list.size
            return list.subList(start, end)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            AppLogger.d("$TAG AddMediaItems ${mediaItems.size}")
            if (mediaItems.size != 1) {
                return Futures.immediateFuture(
                    mediaItems.mapNotNull {
                        mBrowseTree.getMediaItemByMediaId(it.mediaId)
                    }.toMutableList()
                )
            }
            return Futures.immediateFuture(
                mBrowseTree.getMediaItemsByMediaId(mediaItems[0].mediaId)
            )
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            AppLogger.d("$TAG Connect $controller")
            if (
                session.isMediaNotificationController(controller)
                || session.isAutomotiveController(controller)
                || session.isAutoCompanionController(controller)
            ) {
                AppLogger.w("$TAG session is not notif, not automotive, not auto")
            }
            val sessionCommands =
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                    .buildUpon()
                    // Add custom commands
                    .add(SessionCommand(CMD_FAVORITE_ON, Bundle()))
                    .add(SessionCommand(CMD_FAVORITE_OFF, Bundle()))
                    .add(SessionCommand(CMD_NET_CHANGED, Bundle()))
                    .add(SessionCommand(CMD_CLEAR_CACHE, Bundle()))
                    .add(SessionCommand(CMD_MASTER_VOLUME_CHANGED, Bundle()))
                    .add(SessionCommand(CMD_STOP_SERVICE, Bundle()))
                    .add(SessionCommand(CMD_TOGGLE_LAST_PLAYED_ITEM, Bundle()))
                    .add(SessionCommand(CMD_UPDATE_SORT_IDS, Bundle()))
                    .add(SessionCommand(CMD_SET_ORDER, Bundle()))
                    .add(SessionCommand(CMD_UPDATE_TREE, Bundle()))
                    .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            AppLogger.d("$TAG SetMediaItems ${mediaItems.size} $startIndex")

            // TODO: It is weird that selection from the list of playable result in items of size 1, unless
            //       there is additional configuration somewhere to specify to load a whole playlist.

            if (mediaItems.size != 1) {
                // Not super: its onAddMediaItems drops stations the tree forgot and keeps the index,
                // so a tap played a station a few rows lower.
                val (items, pos) = mBrowseTree.resolvePlaylist(mediaItems, startIndex) {
                    it.localConfiguration != null
                }
                if (items.isNotEmpty()) {
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(items, pos, startPositionMs)
                    )
                }
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            val mediaId = mediaItems[0].mediaId
            var items = mBrowseTree.getMediaItemsByMediaId(mediaId)

            // This is a case when Google Assistant ask to play music but nothing selected.
            if (items.isEmpty()) {
                val newItems = mutableListOf<MediaItem>()
                for (item in mBrowseTree.getMediaItemsByMediaId(mCurrentParentId)) {
                    // Firebase reported many instances with invalid configuration
                    if (item.localConfiguration == null) {
                        val msg = try {
                            "${item.mediaId}-${IntentUtils.bundleToString(item.mediaMetadata.toBundle())}"
                        } catch (exception: Exception) {
                            "Can't create a message: ${exception.message}"
                        }
                        AnalyticsUtils.logEmptyLocalConfig(msg)
                        continue
                    }
                    newItems.add(item)
                }
                // Still empty list? Add something to listen.
                if (newItems.isEmpty()) {
                    newItems.add(MediaItemBuilder.buildDefaultPlayable())
                }
                items = newItems

                val radioStations = TreeSet<RadioStation>()
                // TODO: Do we need Radio Stations as well?
//                for (i in items) {
//                    radioStations.add(***)
//                }
                mBrowseTree[items[0].mediaId] = BrowseTree.BrowseData(items, radioStations)
                mPlayer.setMediaItems(items, 0, C.TIME_UNSET)
            }

            var pos = 0
            for ((idx, i) in items.withIndex()) {
                if (i.mediaId == mediaId) {
                    pos = idx
                    break
                }
            }
            return super.onSetMediaItems(mediaSession, controller, items, pos, C.TIME_UNSET)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            AppLogger.d("$TAG CustomCommand ${customCommand.customAction}")
            return when (customCommand.customAction) {
                CMD_NET_CHANGED -> {
                    if (mPresenter.isMobileNetwork() &&
                        mPresenter.getUseMobile().not()
                    ) {
                        SafeToast.showAnyThread(
                            applicationContext,
                            getString(R.string.mobile_network_disabled)
                        )
                        handlePauseRequest()
                    }
                    return mSessionCmdSuccess
                }

                CMD_FAVORITE_OFF -> {
                    // Transition station to Favorite ON
                    session.setCustomLayout(listOf(mFavoriteCommands[1]))
                    if (handleFavorite(args, true).not()) {
                        return mSessionCmdNotSupported
                    }
                    return mSessionCmdSuccess
                }

                CMD_FAVORITE_ON -> {
                    // Transition station to Favorite OFF
                    session.setCustomLayout(listOf(mFavoriteCommands[0]))
                    if (handleFavorite(args, false).not()) {
                        return mSessionCmdNotSupported
                    }
                    return mSessionCmdSuccess
                }

                CMD_STOP_SERVICE -> {
                    closeService()
                    return mSessionCmdSuccess
                }

                CMD_TOGGLE_LAST_PLAYED_ITEM -> {
                    togglePlayableItem()
                    return mSessionCmdSuccess
                }

                CMD_UPDATE_SORT_IDS -> {
                    val mediaId = args.getString(OpenRadioStore.EXTRA_KEY_MEDIA_IDS)
                    val sortId = args.getInt(OpenRadioStore.EXTRA_KEY_SORT_IDS, 0)
                    val categoryMediaId =
                        args.getString(OpenRadioStore.EXTRA_KEY_MEDIA_ID) ?: MediaId.MEDIA_ID_ROOT
                    if (mediaId.isNullOrEmpty()) {
                        return mSessionCmdNotSupported
                    }
                    mPresenter.updateSortIds(
                        mediaId, sortId, categoryMediaId,
                    )
                    notifyChildrenChanged(categoryMediaId)
                    return mSessionCmdSuccess
                }

                CMD_SET_ORDER -> {
                    val ids = args.getStringArrayList(OpenRadioStore.EXTRA_KEY_ORDER)
                    val categoryMediaId = args.getString(OpenRadioStore.EXTRA_KEY_MEDIA_ID)
                    if (ids.isNullOrEmpty() || categoryMediaId.isNullOrEmpty()) {
                        return mSessionCmdNotSupported
                    }
                    mPresenter.setOrder(ids, categoryMediaId)
                    notifyChildrenChanged(categoryMediaId)
                    return mSessionCmdSuccess
                }

                CMD_CLEAR_CACHE -> {
                    handleClearCache(applicationContext)
                    return mSessionCmdSuccess
                }

                CMD_MASTER_VOLUME_CHANGED -> {
                    handleMasterVolumeChanged(
                        applicationContext,
                        args.getInt(OpenRadioStore.EXTRA_KEY_MASTER_VOLUME, MASTER_VOLUME_DEFAULT)
                    )
                    return mSessionCmdSuccess
                }

                CMD_UPDATE_TREE -> {
                    // Optionally: folders whose cached children are stale (own station added / removed).
                    val stale = args.getStringArrayList(OpenRadioStore.EXTRA_KEY_STALE_IDS)
                    if (stale.isNullOrEmpty()) {
                        notifyChildrenChanged(mCurrentParentId)
                    } else {
                        stale.forEach { mBrowseTree.invalidate(it) }
                    }
                    return mSessionCmdSuccess
                }

                else -> {
                    mSessionCmdNotSupported
                }
            }
        }

        private fun <T> callWhenSourceReady(
            parentId: String,
            page: Int,
            pageSize: Int,
            action: (position: Int) -> T
        ): ListenableFuture<T> {
            val isSameCatalogue = AppUtils.isSameCatalogue(parentId, mCurrentParentId)
            mCurrentParentId = parentId
            var position = 0
            if (page == 0
                && mBrowseTree[parentId] != null
                //  Do not cache these categories, always fetch fresh data.
                && parentId != MediaId.MEDIA_ID_FAVORITES_LIST
                && parentId != MediaId.MEDIA_ID_LOCAL_RADIO_STATIONS_LIST
            ) {
                return Futures.immediateFuture(action(position))
            }
            val id = MediaId.getId(parentId, AppUtils.EMPTY_STRING)
            val command = mPresenter.getMediaItemCommand(id)
            AppLogger.d("$TAG get source for $id by $command")
            val defaultCountryCode = mPresenter.getCountryCode()
            // If Parent Id contains Country Code - use it in the API.
            val countryCode = MediaId.getCountryCode(parentId, defaultCountryCode)
            // Use this feature object to return response of the async nature in order it issued via this method.
            val future = SettableFuture.create<T>()
            val dependencies = MediaItemCommandDependencies(
                applicationContext, mPresenter, countryCode, parentId,
                isSameCatalogue, mIsRestoreState, Bundle(), mCommandScope,
                object : ResultListener {

                    override fun onResult(items: List<MediaItem>, radioStations: Set<RadioStation>, pageNumber: Int) {

                        if (items.isEmpty()) {
                            future.set(action(mBrowseTree.sizeOf(parentId)))
                            return
                        }

                        mExecutorService.submit {
                            // submit() swallows exceptions: always complete the future, or the caller waits forever.
                            try {
                                AppLogger.d("$TAG loaded [$pageNumber:${items.size}] for $parentId")
                                if (pageNumber == 0) {
                                    mBrowseTree[parentId] =
                                        BrowseTree.BrowseData(ArrayList(items), radioStations.toMutableSet())
                                    mUiScope.launch { maybeCreateInitialPlaylist() }
                                } else {
                                    position = mBrowseTree.sizeOf(parentId)
                                    mBrowseTree.append(
                                        parentId,
                                        BrowseTree.BrowseData(ArrayList(items), radioStations.toMutableSet())
                                    )
                                }
                                future.set(action(position))
                            } catch (e: Exception) {
                                AppLogger.e("$TAG can't handle children of $parentId", e)
                                future.setException(e)
                            }
                        }
                    }
                }
            )
            if (command != null) {
                command.execute(
                    MediaItemCommand.IUpdatePlaybackState { error ->
                        AppLogger.e("$TAG update playback state error $error")
                    },
                    dependencies
                )
            } else {
                AppLogger.w("$TAG skipping unmatched parentId: $parentId")
            }
            return future
        }

        private fun <T> callWhenSearchReady(
            query: String,
            action: (size: Int) -> T
        ): ListenableFuture<T> {
            val id = MediaId.MEDIA_ID_SEARCH_FROM_SERVICE
            val command = mPresenter.getMediaItemCommand(id)
            val future = SettableFuture.create<T>()
            val dependencies = MediaItemCommandDependencies(
                applicationContext, mPresenter, Country.COUNTRY_CODE_DEFAULT, id,
                false, mIsRestoreState, AppUtils.makeSearchQueryBundle(query), mCommandScope,

                object : ResultListener {

                    override fun onResult(items: List<MediaItem>, radioStations: Set<RadioStation>, pageNumber: Int) {

                        mExecutorService.submit {
                            // submit() swallows exceptions: always complete the future, or the caller waits forever.
                            try {
                                mBrowseTree[query] =
                                    BrowseTree.BrowseData(ArrayList(items), radioStations.toMutableSet())
                                // Each random pick is its own query: keep only the latest batch, not one per tap.
                                // A failed request (nothing came) keeps the previous batch: its station may be on air.
                                if (items.isNotEmpty() &&
                                    com.yuriy.openradio.shared.model.net.SearchQuery.decode(query).random != null
                                ) {
                                    mLastRandomQuery?.takeIf { it != query }?.let { mBrowseTree.invalidate(it) }
                                    mLastRandomQuery = query
                                }
                                future.set(action(radioStations.size))
                            } catch (e: Exception) {
                                AppLogger.e("$TAG can't handle search result for $query", e)
                                future.setException(e)
                            }
                        }
                    }
                }
            )
            if (command != null) {
                command.execute(
                    MediaItemCommand.IUpdatePlaybackState { error ->
                        AppLogger.e("$TAG update playback state error $error")
                    },
                    dependencies
                )
            } else {
                AppLogger.w("$TAG skipping unmatched parentId: $id")
            }
            return future
        }

        private fun handleFavorite(args: Bundle, isFavorite: Boolean): Boolean {
            var mediaId = OpenRadioStore.extractMediaId(args)
            var rs = getRadioStationByMediaId(mediaId)
            // This can happen when Favorite changed from automotive UI.
            // The assumption is this event can be delivered from the now playing item only.
            if (rs.isInvalid()) {
                if (mActiveRS.id == mediaId) {
                    rs = RadioStation.makeCopyInstance(mActiveRS)
                }
                // Lastly, get the current playing station.
                if (rs.isInvalid()) {
                    rs = RadioStation.makeCopyInstance(mActiveRS)
                    mediaId = rs.id
                }
                // We failed both cases, something went wrong ...
                if (rs.isInvalid()) {
                    return false
                }
            }
            // Update Favorites Radio station: whether add it or remove it from the storage
            mPresenter.updateRadioStationFavorite(rs, isFavorite)
            val mediaItem = mBrowseTree.getMediaItemByMediaId(mediaId)
            if (mediaItem == null) {
                AppLogger.e("Can't handle fav. for $mediaId $rs")
                return false
            }
            MediaItemHelper.updateFavoriteField(mediaItem.mediaMetadata, isFavorite)
            val currentMediaItem = mPlayer.currentMediaItem
            if (currentMediaItem?.mediaId == mediaId) {
                MediaItemHelper.updateFavoriteField(currentMediaItem.mediaMetadata, isFavorite)
            }
            mPlayer.invalidateMetaData()
            maybeNotifyRootChanged()
            return true
        }
    }

    companion object {

        const val CMD_FAVORITE_ON = "com.yuriy.openradio.COMMAND.FAVORITE_ON"
        const val CMD_FAVORITE_OFF = "com.yuriy.openradio.COMMAND.FAVORITE_OFF"
        const val CMD_NET_CHANGED = "com.yuriy.openradio.COMMAND.NET_CHANGED"
        const val CMD_STOP_SERVICE = "com.yuriy.openradio.COMMAND.STOP_SERVICE"
        const val CMD_SET_ORDER = "com.yuriy.openradio.COMMAND.SET_ORDER"
        const val CMD_TOGGLE_LAST_PLAYED_ITEM = "com.yuriy.openradio.COMMAND.TOGGLE_LAST_PLAYED_ITEM"
        const val CMD_UPDATE_SORT_IDS = "com.yuriy.openradio.COMMAND.UPDATE_SORT_IDS"
        const val CMD_CLEAR_CACHE = "com.yuriy.openradio.COMMAND.CLEAR_CACHE"
        const val CMD_MASTER_VOLUME_CHANGED = "com.yuriy.openradio.COMMAND.MASTER_VOLUME_CHANGED"
        private val FOLDERS_WITH_OWN_STATIONS = listOf(
            MediaId.MEDIA_ID_LOCAL_RADIO_STATIONS_LIST,
            MediaId.MEDIA_ID_RECENT_LIST,
            MediaId.MEDIA_ID_FAVORITES_LIST,
            MediaId.MEDIA_ID_ROOT
        )
        const val CMD_UPDATE_TREE = "com.yuriy.openradio.COMMAND.UPDATE_TREE"

        private lateinit var TAG: String

        private const val API_CALL_TIMEOUT_MS = 3_000L

        const val MASTER_VOLUME_DEFAULT = 100
    }
}
