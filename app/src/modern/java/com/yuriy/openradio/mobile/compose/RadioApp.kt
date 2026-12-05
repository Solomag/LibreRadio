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

@file:OptIn(ExperimentalMaterial3Api::class)

package com.yuriy.openradio.mobile.compose

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import coil.compose.AsyncImage
import com.yuriy.openradio.mobile.R
import com.yuriy.openradio.shared.utils.MediaItemHelper
import kotlinx.coroutines.delay
import java.util.Date

/**
 * Entries of the ⋮ menu that the activity handles.
 */
enum class MenuAction { SETTINGS, UPDATES, ABOUT }

/**
 * The two sections of the bottom navigation.
 */
private enum class Section { LIBRARY, SEARCH }

/**
 * Full-screen pages shown over the sections.
 */
private enum class Page { NONE, ADD_STATION, SETTINGS, ABOUT }

@Composable
fun RadioApp(vm: RadioViewModel, host: SettingsHost, onMenu: (MenuAction) -> Unit, onExit: () -> Unit) {
    var section by rememberSaveable { mutableStateOf(Section.LIBRARY) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(Page.NONE) }
    // Kept here, not in the screens, so a section finds its list where it was left.
    val libraryList = rememberLazyListState()
    val searchList = rememberLazyListState()

    // Back: close a page / the player, then Search goes back to the library; at the start leave the screen.
    BackHandler {
        when {
            page != Page.NONE -> page = Page.NONE
            playerOpen -> playerOpen = false
            section == Section.SEARCH -> section = Section.LIBRARY
            else -> onExit()
        }
    }
    // The library may have changed meanwhile (a heart in the search, a station played).
    LaunchedEffect(section) {
        if (section == Section.LIBRARY) {
            vm.refresh()
        } else {
            vm.syncFavorites()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                RadioTopBar { action ->
                    when (action) {
                        MenuAction.SETTINGS -> page = Page.SETTINGS
                        MenuAction.ABOUT -> page = Page.ABOUT
                        else -> onMenu(action)
                    }
                }
            },
            bottomBar = {
                Column {
                    if (vm.nowPlaying != null) {
                        MiniPlayer(vm) { playerOpen = true }
                    }
                    NavigationBar {
                        NavigationBarItem(
                            selected = section == Section.LIBRARY,
                            onClick = { section = Section.LIBRARY },
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_library)) }
                        )
                        NavigationBarItem(
                            selected = section == Section.SEARCH,
                            onClick = { section = Section.SEARCH },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_search)) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    // The bars sit under the keyboard: count them as part of it, not on top of it.
                    .consumeWindowInsets(padding)
                    .imePadding()
            ) {
                when (section) {
                    Section.LIBRARY -> LibraryScreen(vm, libraryList) { page = Page.ADD_STATION }
                    Section.SEARCH -> SearchScreen(vm, searchList)
                }
            }
        }
        AnimatedVisibility(
            visible = playerOpen && vm.nowPlaying != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            FullPlayer(vm) { playerOpen = false }
        }
        AnimatedVisibility(
            visible = page != Page.NONE,
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it }
        ) {
            // Keep the last page while the exit animation runs.
            var shown by remember { mutableStateOf(page) }
            if (page != Page.NONE) {
                shown = page
            }
            when (shown) {
                Page.ABOUT -> AboutScreen { page = Page.NONE }
                Page.ADD_STATION -> AddStationScreen(
                    onDone = {
                        page = Page.NONE
                        vm.stationsChanged()
                    },
                    onBack = { page = Page.NONE }
                )
                else -> SettingsScreen(vm, host) { page = Page.NONE }
            }
        }
    }
}

/**
 * The app name and the ⋮ menu: settings, check for updates, about.
 */
@Composable
private fun RadioTopBar(onAction: (MenuAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Radio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(com.yuriy.openradio.R.string.app_name),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        actions = {
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.menu_more))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings_title)) },
                        onClick = {
                            open = false
                            onAction(MenuAction.SETTINGS)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.update_check_menu)) },
                        onClick = {
                            open = false
                            onAction(MenuAction.UPDATES)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.about_title)) },
                        onClick = {
                            open = false
                            onAction(MenuAction.ABOUT)
                        }
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}

/**
 * The station on air over the bottom navigation: name, track or connection state, heart, play/pause.
 * A tap on the name opens the full player.
 */
@Composable
private fun MiniPlayer(vm: RadioViewModel, onExpand: () -> Unit) {
    val md = vm.nowPlaying ?: return
    val name = md.title?.toString()?.trim() ?: ""
    val openLabel = stringResource(R.string.open_player, name)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Column {
            if (vm.isBuffering) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onExpand)
                        .semantics(mergeDescendants = true) { contentDescription = openLabel }
                ) {
                    Artwork(md, Modifier.size(44.dp), RoundedCornerShape(12.dp), iconSize = 24.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        playerStatus(vm, md)?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (vm.isErrorText(it)) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    }
                }
                HeartButton(vm.isNowPlayingFavorite(), name) { vm.toggleNowPlayingFavorite() }
                FilledIconButton(onClick = { vm.togglePlay() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (vm.isPlaying) R.string.pause else R.string.play)
                    )
                }
            }
        }
    }
}

@Composable
private fun FullPlayer(vm: RadioViewModel, onClose: () -> Unit) {
    val md = vm.nowPlaying ?: return
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surface, contentColor = scheme.onSurface, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(scheme.background)
                .clickable(enabled = false) {}
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val landscape = maxWidth > maxHeight
            Column(Modifier.fillMaxSize()) {
                PlayerHeader(vm, onClose)
                if (landscape) {
                    // Artwork on the left, title and controls on the right.
                    Row(
                        Modifier
                            .fillMaxSize()
                            .padding(start = 28.dp, end = 28.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(
                            md,
                            Modifier
                                .fillMaxHeight()
                                .aspectRatio(1f),
                            RoundedCornerShape(16.dp),
                            iconSize = 96.dp
                        )
                        Spacer(Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            PlayerTexts(vm, md)
                            Spacer(Modifier.height(24.dp))
                            PlayerControls(vm)
                            Spacer(Modifier.height(8.dp))
                            VolumeRow(vm)
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.weight(0.6f))
                        Artwork(
                            md,
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            RoundedCornerShape(16.dp),
                            iconSize = 120.dp
                        )
                        Spacer(Modifier.height(32.dp))
                        PlayerTexts(vm, md)
                        Spacer(Modifier.weight(0.4f))
                        PlayerControls(vm)
                        Spacer(Modifier.height(16.dp))
                        VolumeRow(vm)
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerHeader(vm: RadioViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    // One state for the header and the dialog, so the header shows a timer set in the dialog.
    val timerState = rememberSleepTimerEnd()
    val timerEnd = timerState.value
    var timerOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.player_close))
        }
        Spacer(Modifier.size(48.dp))
        Spacer(Modifier.weight(1f))
        val end = timerEnd
        Text(
            if (end == null) {
                stringResource(R.string.compose_now_playing)
            } else {
                stringResource(R.string.player_timer_active, DateFormat.getTimeFormat(context).format(Date(end)))
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (end == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { timerOpen = true }) {
            Icon(
                Icons.Rounded.Bedtime,
                contentDescription = stringResource(R.string.settings_section_timer),
                tint = if (end == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = { historyOpen = true }) {
            Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.history_title))
        }
    }
    if (timerOpen) {
        SleepTimerDialog(timerState) { timerOpen = false }
    }
    if (historyOpen) {
        TrackHistoryDialog(vm) { historyOpen = false }
    }
}

@Composable
private fun PlayerTexts(vm: RadioViewModel, md: MediaMetadata) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            md.title?.toString()?.trim() ?: "",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        val status = playerStatus(vm, md)
        Text(
            status ?: " ",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = if (vm.isErrorText(status)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.basicMarquee()
        )
        if (vm.isBuffering) {
            // What buffering is, so a long one is not a mystery.
            Text(
                stringResource(R.string.player_buffering_explained),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        val track = vm.trackOf(md)
        var menu by remember { mutableStateOf(false) }
        Box(Modifier.height(48.dp)) {
            if (track != null) {
                TextButton(onClick = { menu = true }, contentPadding = PaddingValues(0.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.song_find))
                }
                FindSongMenu(track, menu) { menu = false }
            }
        }
    }
}

@Composable
private fun PlayerControls(vm: RadioViewModel) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth()
    ) {
        HeartButton(vm.isNowPlayingFavorite(), vm.nowPlaying?.title?.toString()?.trim() ?: "") {
            vm.toggleNowPlayingFavorite()
        }
        IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.player_prev),
                modifier = Modifier.size(36.dp)
            )
        }
        FilledIconButton(
            onClick = { vm.togglePlay() },
            modifier = Modifier.size(84.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = scheme.primary)
        ) {
            if (vm.isBuffering) {
                CircularProgressIndicator(color = scheme.onPrimary, modifier = Modifier.size(36.dp))
            } else {
                Icon(
                    if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (vm.isPlaying) R.string.pause else R.string.play),
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        IconButton(onClick = { vm.next() }, modifier = Modifier.size(56.dp)) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                modifier = Modifier.size(36.dp)
            )
        }
        IconButton(onClick = { vm.stopService() }) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = stringResource(R.string.player_stop))
        }
    }
}

/**
 * Station logo (artwork URI) with a radio icon on a tinted tile as fallback.
 */
@Composable
internal fun Artwork(
    md: MediaMetadata,
    modifier: Modifier,
    shape: RoundedCornerShape,
    iconSize: androidx.compose.ui.unit.Dp = 28.dp
) {
    // The catalog logo, then the station site's own icons (no third-party icon service).
    val candidates = remember(md.artworkUri, md.extras) { artworkCandidates(md) }
    var index by remember(candidates) { mutableIntStateOf(0) }
    val uri = candidates.getOrNull(index)
    Box(
        modifier
            .clip(shape)
            .background(CoverPlaceholder),
        contentAlignment = Alignment.Center
    ) {
        if (uri == null) {
            Icon(
                Icons.Rounded.Radio,
                contentDescription = null,
                tint = Amber.copy(alpha = 0.5f),
                modifier = Modifier.size(iconSize)
            )
        } else {
            // A site icon is small: show it centred instead of stretched over the artwork.
            val siteIcon = index > 0 || (md.artworkUri == null && candidates.isNotEmpty())
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = if (siteIcon) ContentScale.Fit else ContentScale.Crop,
                onError = { index++ },
                modifier = if (siteIcon) Modifier.fillMaxSize(0.5f) else Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Logo sources of a station: the catalog image, then the touch icon and favicon of its web site.
 */
private fun artworkCandidates(md: MediaMetadata): List<Any> {
    val list = ArrayList<Any>()
    md.artworkUri?.let { list.add(it) }
    val site = MediaItemHelper.getHomePage(md.extras)
    val host = runCatching { android.net.Uri.parse(site).host }.getOrNull()
    if (!host.isNullOrEmpty() && (site.startsWith("http://") || site.startsWith("https://"))) {
        list.add("https://$host/apple-touch-icon.png")
        list.add("https://$host/favicon.ico")
    }
    return list
}

/**
 * Current track ("Artist - Title") from the stream, if any.
 */
private fun trackText(md: MediaMetadata): String? {
    val text = (md.subtitle ?: md.artist)?.toString()?.trim()
    if (text.isNullOrEmpty() || text == md.title?.toString()?.trim()) {
        return null
    }
    return text
}

/**
 * What the player line shows: while buffering what is going on and for how long, otherwise the track or an error.
 */
@Composable
internal fun playerStatus(vm: RadioViewModel, md: MediaMetadata): String? {
    val seconds = rememberElapsedSeconds(vm.isBuffering, vm.currentMediaId)
    if (vm.isBuffering) {
        return if (vm.hasPlayedCurrent) {
            stringResource(R.string.player_rebuffering, seconds)
        } else {
            stringResource(R.string.player_connecting, seconds)
        }
    }
    return trackText(md)
}

/**
 * Seconds since [active] became true (0 while false); restarts when [key] changes.
 */
@Composable
internal fun rememberElapsedSeconds(active: Boolean, key: Any?): Int {
    var seconds by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(active, key) {
        seconds = 0
        while (active) {
            delay(1000)
            seconds++
        }
    }
    return seconds
}

/**
 * The phone's media volume.
 */
@Composable
private fun VolumeRow(vm: RadioViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = { vm.changeVolume(vm.volume - 0.1f) }) {
            Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = stringResource(R.string.volume_down))
        }
        Slider(
            value = vm.volume,
            onValueChange = { vm.changeVolume(it) },
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = { vm.changeVolume(vm.volume + 0.1f) }) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = stringResource(R.string.volume_up))
        }
    }
}

