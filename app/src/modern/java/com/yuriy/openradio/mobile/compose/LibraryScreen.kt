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

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.yuriy.openradio.mobile.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.yuriy.openradio.mobile.R

/**
 * Library: Favorites, Recent and own stations, switched by a three-part control.
 */
@Composable
fun LibraryScreen(vm: RadioViewModel, state: LazyListState, onAddStation: () -> Unit) {
    var toDelete by remember { mutableStateOf<MediaItem?>(null) }
    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            text = {
                Text(
                    stringResource(
                        com.yuriy.openradio.shared.R.string.remove_station_dialog_main_text,
                        item.mediaMetadata.title?.toString() ?: ""
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteStation(item)
                    toDelete = null
                }) { Text(stringResource(com.yuriy.openradio.shared.R.string.remove_station_dialog_button_label)) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.settings_cancel)) }
            }
        )
    }
    // Another section starts from its top.
    // Not when the screen is entered again: the list keeps the place it was left at.
    val firstShown = remember { booleanArrayOf(true) }
    LaunchedEffect(vm.libraryTab) {
        if (firstShown[0]) {
            firstShown[0] = false
        } else {
            state.scrollToItem(0)
        }
    }
    // Drag state of the reorder mode: the dragged item and its offset from its slot.
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 8.dp)
        ) {
            ScreenTitle(stringResource(R.string.lib_title), Modifier.weight(1f))
            if (vm.canReorder && vm.items.size > 1) {
                IconButton(onClick = { vm.reordering = vm.reordering.not() }) {
                    Icon(
                        if (vm.reordering) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                        contentDescription = stringResource(
                            if (vm.reordering) R.string.settings_ok else R.string.compose_reorder
                        )
                    )
                }
            }
        }
        LibrarySwitch(
            vm.libraryTab,
            onSelect = { vm.selectLibraryTab(it) },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
        if (vm.libraryTab == LibraryTab.MINE) {
            FilledTonalButton(
                onClick = onAddStation,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.lib_add_by_url))
            }
        }
        val items = vm.shownItems
        if (items.isEmpty()) {
            if (vm.loading) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else if (vm.libraryError) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(32.dp)
                ) {
                    Text(
                        stringResource(R.string.catalog_error),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(onClick = { vm.refresh() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.catalog_retry))
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                    Text(
                        stringResource(
                            when (vm.libraryTab) {
                                LibraryTab.FAVORITES -> R.string.lib_empty_favorites
                                LibraryTab.RECENT -> R.string.lib_empty_recent
                                LibraryTab.MINE -> R.string.lib_empty_mine
                            }
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            return@Column
        }
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 8.dp), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(items, key = { _, it -> it.mediaId }) { index, item ->
                val dragging = draggedId == item.mediaId
                StationRow(
                    item = item,
                    playing = vm.isCurrent(item),
                    favorite = vm.isFavorite(item),
                    failed = vm.isFailed(item),
                    cutOff = vm.isCutOff(item),
                    onClick = { vm.play(item, items) },
                    onFavorite = { vm.toggleFavorite(item) },
                    dragHandle = if (vm.reordering) {
                        Modifier.pointerInput(item.mediaId) {
                            detectDragGestures(
                                onDragStart = {
                                    draggedId = item.mediaId
                                    dragOffset = 0f
                                },
                                onDragEnd = {
                                    draggedId = null
                                    dragOffset = 0f
                                    vm.saveOrder()
                                },
                                onDragCancel = {
                                    draggedId = null
                                    dragOffset = 0f
                                    vm.saveOrder()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    // Swap with the neighbour once the row passes half of its height.
                                    val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.mediaId }
                                    val size = (info?.size ?: 200).toFloat()
                                    if (dragOffset > size / 2 && vm.moveLocal(item.mediaId, 1)) {
                                        dragOffset -= size
                                    } else if (dragOffset < -size / 2 && vm.moveLocal(item.mediaId, -1)) {
                                        dragOffset += size
                                    }
                                }
                            )
                        }
                    } else {
                        null
                    },
                    onLongClick = if (vm.canDelete) ({ toDelete = item }) else null,
                    onMoveUp = if (vm.canReorder && index > 0) ({ vm.move(item, -1) }) else null,
                    onMoveDown = if (vm.canReorder && index < items.lastIndex) ({ vm.move(item, 1) }) else null,
                    modifier = if (dragging) {
                        Modifier
                            .zIndex(1f)
                            .graphicsLayer { translationY = dragOffset }
                    } else {
                        Modifier.animateItem()
                    }
                )
            }
        }
    }
}

/**
 * Big title of a screen.
 */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .padding(top = 8.dp)
            .semantics { heading() }
    )
}

/**
 * The three-part switch of the library: Favorites / Recent / My stations.
 */
@Composable
private fun LibrarySwitch(selected: LibraryTab, onSelect: (LibraryTab) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(percent = 50)
    val scheme = MaterialTheme.colorScheme
    // With a large system font the three parts no longer fit one line each: the switch scrolls then,
    // instead of breaking words.
    val large = LocalDensity.current.fontScale > 1.15f
    val scroll = rememberScrollState()
    // The selected tab must be in view when the switch scrolls.
    LaunchedEffect(selected, large, scroll.maxValue) {
        if (large) {
            scroll.scrollTo(scroll.maxValue * selected.ordinal / (LibraryTab.entries.size - 1))
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 52.dp)
            .clip(shape)
            .border(BorderStroke(1.dp, scheme.outlineVariant), shape)
            .selectableGroup()
            .then(if (large) Modifier.horizontalScroll(scroll) else Modifier)
    ) {
        for (tab in LibraryTab.entries) {
            val on = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = (if (large) Modifier.padding(horizontal = 10.dp) else Modifier.weight(1f))
                    .fillMaxHeight()
                    .clip(shape)
                    .background(if (on) scheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Text(
                    stringResource(
                        when (tab) {
                            LibraryTab.FAVORITES -> R.string.lib_tab_favorites
                            LibraryTab.RECENT -> R.string.lib_tab_recent
                            LibraryTab.MINE -> R.string.lib_tab_mine
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = if (on) scheme.onPrimaryContainer else scheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = if (large) 1 else 2,
                    softWrap = !large,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * "Country · genre" of a station, whichever of them the catalog tells.
 */
private fun stationDetails(md: MediaMetadata): String? {
    val country = md.subtitle?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    val genre = md.description?.toString()?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        ?.take(2)?.joinToString(", ")?.takeIf { it.isNotEmpty() }
    return listOfNotNull(country, genre).joinToString(" · ").ifEmpty { null }
}

/**
 * A station: name, country and genre, a heart for Favorites (without switching the air). A tap on the
 * row plays the station.
 */
@Composable
internal fun StationRow(
    item: MediaItem,
    playing: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    failed: Boolean = false,
    cutOff: Boolean = false,
    dragHandle: Modifier? = null,
    onLongClick: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val md = item.mediaMetadata
    val moveUpLabel = stringResource(R.string.compose_move_up)
    val moveDownLabel = stringResource(R.string.compose_move_down)
    val title = md.title?.toString()?.trim() ?: ""
    val colors = if (playing) {
        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    } else {
        ListItemDefaults.colors()
    }
    val deleteLabel = stringResource(R.string.lib_delete_station, title)
    ListItem(
        headlineContent = {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal
            )
        },
        supportingContent = if (failed) {
            {
                Text(
                    stringResource(if (cutOff) R.string.check_cut_off else R.string.check_not_working),
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            stationDetails(md)?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        },
        leadingContent = {
            Box(Modifier.graphicsLayer { alpha = if (failed) 0.45f else 1f }) {
                Artwork(md, Modifier.size(56.dp), RoundedCornerShape(14.dp))
                if (playing) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(2.dp)
                    )
                }
            }
        },
        trailingContent = {
            if (dragHandle != null) {
                Icon(
                    Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.compose_drag),
                    modifier = dragHandle
                        .size(48.dp)
                        .padding(12.dp)
                )
                return@ListItem
            }
            HeartButton(favorite, title, onFavorite)
        },
        colors = colors,
        modifier = modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics {
                // Reordering without a drag, for TalkBack and switch access.
                val actions = mutableListOf<CustomAccessibilityAction>()
                if (onMoveUp != null) {
                    actions += CustomAccessibilityAction(moveUpLabel) {
                        onMoveUp()
                        true
                    }
                }
                if (onMoveDown != null) {
                    actions += CustomAccessibilityAction(moveDownLabel) {
                        onMoveDown()
                        true
                    }
                }
                if (onLongClick != null) {
                    actions += CustomAccessibilityAction(deleteLabel) {
                        onLongClick()
                        true
                    }
                }
                if (actions.isNotEmpty()) {
                    customActions = actions
                }
            }
    )
}

/**
 * The heart of a station: adds it to Favorites or takes it out. The same look in every list and the player.
 */
@Composable
internal fun HeartButton(favorite: Boolean, stationName: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (favorite) R.string.fav_remove else R.string.fav_add, stationName),
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
