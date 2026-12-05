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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem
import com.yuriy.openradio.mobile.R
import com.yuriy.openradio.shared.service.location.LocationService

/**
 * Search of stations: the name field and the Country and Genre filters stay over the results.
 * The text, the filters and the results live in [RadioViewModel], the scroll position in [state], so
 * a return from the player or the library finds the same screen.
 */
@Composable
fun SearchScreen(vm: RadioViewModel, state: LazyListState) {
    var countries by remember { mutableStateOf(false) }
    var genres by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // A new query or filter starts from the top; coming back to the screen keeps the place.
    LaunchedEffect(vm.searchRun) {
        if (vm.searchRunApplied != vm.searchRun) {
            vm.searchRunApplied = vm.searchRun
            state.scrollToItem(0)
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.search_title), Modifier.padding(horizontal = 20.dp))
        OutlinedTextField(
            value = vm.searchText,
            onValueChange = { vm.onSearchText(it) },
            singleLine = true,
            shape = RoundedCornerShape(percent = 50),
            placeholder = { Text(stringResource(R.string.search_field_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (vm.searchText.isNotEmpty()) {
                    IconButton(onClick = { vm.onSearchText("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                vm.submitSearch()
                focus.clearFocus()
            }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .heightIn(min = 56.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            val countryName = vm.searchCountry?.let { LocationService.displayCountryName(it) }
                ?: stringResource(R.string.search_all_countries)
            FilterBox(
                label = countryName,
                description = stringResource(R.string.filter_country_desc, countryName),
                active = vm.searchCountry != null,
                onClick = { countries = true },
                modifier = Modifier.weight(1f)
            )
            val genreName = vm.searchGenre ?: stringResource(R.string.search_all_genres)
            FilterBox(
                label = genreName,
                description = stringResource(R.string.filter_genre_desc, genreName),
                active = vm.searchGenre != null,
                onClick = { genres = true },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (vm.searchPhase) {
                SearchPhase.IDLE -> SearchHint(vm)
                SearchPhase.LOADING -> SearchLoading(vm.searchRun)
                SearchPhase.EMPTY -> SearchMessage(R.string.search_empty, R.string.search_empty_hint)
                SearchPhase.ERROR -> SearchError(vm)
                SearchPhase.RESULTS -> SearchResults(vm, state)
            }
        }
    }
    if (countries) {
        CountryDialog(
            ownFirst = true,
            allLabel = stringResource(R.string.search_all_countries),
            onDismiss = { countries = false }
        ) { code ->
            countries = false
            vm.pickSearchCountry(code)
        }
    }
    if (genres) {
        GenreDialog(vm, onDismiss = { genres = false }) { genre ->
            genres = false
            vm.pickSearchGenre(genre?.mediaMetadata?.title?.toString()?.trim()?.takeIf { it.isNotEmpty() })
        }
    }
}

/**
 * A filter shown as a box with its current value; a limit in force is marked by the accent colour.
 */
@Composable
private fun FilterBox(
    label: String,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) scheme.primaryContainer else scheme.surface,
        border = BorderStroke(1.dp, if (active) scheme.primary else scheme.outlineVariant),
        modifier = modifier
            .heightIn(min = 56.dp)
            .semantics { contentDescription = description }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Nothing asked yet: a random station to start from, what to do, and popular stations of the phone's country.
 */
@Composable
private fun SearchHint(vm: RadioViewModel) {
    // The phone may have moved to another country, or the first answer failed: ask again when this is shown.
    LaunchedEffect(Unit) { vm.loadRegionStations() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        RandomStationButton(vm)
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.search_prompt),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val region = vm.regionCountry
        if (region != null && vm.regionStations.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.search_popular_in, LocationService.displayCountryName(region)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(4.dp))
            for (item in vm.regionStations) {
                StationRow(
                    item = item,
                    playing = vm.isCurrent(item),
                    favorite = vm.isFavorite(item),
                    onClick = { vm.play(item, vm.regionStations) },
                    onFavorite = { vm.toggleFavorite(item) }
                )
            }
        }
    }
}

/**
 * Plays a random station (within the filters, if any); a spinner while it is fetched, a line if none was found.
 */
@Composable
private fun RandomStationButton(vm: RadioViewModel) {
    FilledTonalButton(
        onClick = { vm.playRandom() },
        enabled = vm.randomLoading.not(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        if (vm.randomLoading) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.search_random))
    }
    if (vm.randomFailed) {
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.search_random_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun SearchLoading(run: Int) {
    val seconds = rememberElapsedSeconds(true, "search$run")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, start = 32.dp, end = 32.dp)
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(if (seconds < SLOW_SEARCH_S) R.string.search_loading else R.string.catalog_loading_slow, seconds),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        if (seconds >= SLOW_SEARCH_S) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.catalog_slow_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

private const val SLOW_SEARCH_S = 8

@Composable
private fun SearchMessage(title: Int, hint: Int) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, start = 32.dp, end = 32.dp)
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * The catalog (radio-browser.info) did not answer: say so, and offer to retry.
 */
@Composable
private fun SearchError(vm: RadioViewModel) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, start = 32.dp, end = 32.dp)
    ) {
        Icon(
            Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.catalog_error),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(
                when {
                    vm.searchCutOff && vm.proxyOn -> R.string.catalog_cut_off_proxy_hint
                    vm.searchCutOff -> R.string.catalog_cut_off_hint
                    else -> R.string.catalog_error_hint
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = { vm.runSearch() }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.catalog_retry))
        }
    }
}

@Composable
private fun SearchResults(vm: RadioViewModel, state: LazyListState) {
    val items = vm.shownSearchItems
    val atEnd by remember {
        derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(atEnd, items.size, vm.searchItems.size, vm.searchMoreFailures) {
        if (atEnd) {
            if (vm.searchMoreFailures > 0) {
                // A page did not come: try again a little later (a few times).
                kotlinx.coroutines.delay(3000)
            }
            vm.loadMoreSearch()
        }
    }
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 8.dp), modifier = Modifier.fillMaxSize()) {
        vm.searchMirrorDate?.let { date ->
            item(key = "mirror") {
                Text(
                    if (date.isEmpty()) {
                        stringResource(R.string.catalog_from_mirror)
                    } else {
                        stringResource(R.string.catalog_from_mirror_date, date)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
        }
        if (items.isEmpty() && vm.searchItems.isNotEmpty()) {
            // Everything found is known not to play and the setting hides such stations.
            item(key = "all-hidden") {
                SearchMessage(R.string.search_all_hidden, R.string.search_all_hidden_hint)
            }
        }
        items(items, key = { it.mediaId }) { item ->
            StationRow(
                item = item,
                playing = vm.isCurrent(item),
                favorite = vm.isFavorite(item),
                failed = vm.isFailed(item),
                cutOff = vm.isCutOff(item),
                onClick = { vm.play(item, items) },
                onFavorite = { vm.toggleFavorite(item) }
            )
        }
        if (vm.searchLoadingMore) {
            item(key = "more") {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
            }
        } else if (vm.searchMoreFailures >= 3) {
            item(key = "more-failed") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text(
                        stringResource(R.string.search_more_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { vm.retryMoreSearch() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.catalog_retry))
                    }
                }
            }
        }
    }
}

/**
 * Genres to pick from, with a filter by name; the first row clears the genre.
 */
@Composable
private fun GenreDialog(vm: RadioViewModel, onDismiss: () -> Unit, onPick: (MediaItem?) -> Unit) {
    var all by remember { mutableStateOf<List<MediaItem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        val loaded = vm.loadGenres()
        all = loaded
        failed = loaded == null
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(all, query) {
        (all ?: emptyList()).filter {
            query.isBlank() || (it.mediaMetadata.title?.toString() ?: "").contains(query.trim(), ignoreCase = true)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxHeight(0.8f)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 24.dp, end = 8.dp, top = 20.dp)
                ) {
                    Text(
                        stringResource(R.string.search_by_genre),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_genre_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
                if (all == null && failed.not()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
                if (failed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(24.dp)
                    ) {
                        Text(
                            stringResource(R.string.catalog_error),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.catalog_retry)) }
                    }
                }
                LazyColumn {
                    if (query.isBlank()) {
                        item(key = "all") {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.search_all_genres)) },
                                colors = ListItemDefaults.colors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                modifier = Modifier.clickable { onPick(null) }
                            )
                        }
                    }
                    items(shown, key = { it.mediaId }) { genre ->
                        ListItem(
                            headlineContent = { Text(genre.mediaMetadata.title?.toString() ?: "") },
                            supportingContent = genre.mediaMetadata.subtitle?.let { { Text(it.toString()) } },
                            colors = ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier.clickable { onPick(genre) }
                        )
                    }
                }
            }
        }
    }
}
