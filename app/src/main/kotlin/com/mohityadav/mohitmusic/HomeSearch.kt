package com.mohityadav.mohitmusic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.core.SearchFilter
import com.mohityadav.mohitmusic.core.SearchItem
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.ui.ListRow
import com.mohityadav.mohitmusic.ui.Loading
import com.mohityadav.mohitmusic.ui.Message
import com.mohityadav.mohitmusic.ui.SectionTitle
import com.mohityadav.mohitmusic.ui.TrackCard

@Composable
private fun Shelf(title: String, tracks: List<Track>, onPlay: (Int) -> Unit) {
    if (tracks.isEmpty()) return
    SectionTitle(title)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(tracks.size) { i -> TrackCard(tracks[i]) { onPlay(i) } }
    }
}

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onSearch: () -> Unit,
    onPlaylist: (Long) -> Unit,
    onRecentSearch: (String) -> Unit,
) {
    val recent by viewModel.library.recentlyPlayed.collectAsStateWithLifecycle(emptyList())
    val saved by viewModel.library.saved.collectAsStateWithLifecycle(emptyList())
    val playlists by viewModel.library.playlists.collectAsStateWithLifecycle(emptyList())
    val searches by viewModel.library.searches.collectAsStateWithLifecycle(emptyList())
    val player by viewModel.engine.state.collectAsStateWithLifecycle()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedButton(onClick = onSearch, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Icon(Icons.Filled.Search, null)
                Text("  Search songs, channels, playlists")
            }
        }
        player.current?.let { current ->
            item {
                SectionTitle("Continue listening")
                ListRow(current.title, current.artist, current.artworkUrl, onClick = { viewModel.engine.play() })
            }
        }
        item { Shelf("Recently played", recent) { viewModel.play(recent, it) } }
        item { Shelf("Recently added", saved) { viewModel.play(saved, it) } }
        if (playlists.isNotEmpty()) item {
            SectionTitle("Your playlists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(playlists, key = { it.id }) { p ->
                    AssistChip(onClick = { onPlaylist(p.id) }, label = { Text("${p.name} (${p.trackCount})") })
                }
            }
        }
        if (searches.isNotEmpty()) item {
            SectionTitle("Recent searches")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(searches.take(10)) { q -> AssistChip(onClick = { onRecentSearch(q) }, label = { Text(q) }) }
            }
        }
        item {
            when (val state = viewModel.recommended) {
                is Load.Done -> Shelf("Recommended for you", state.value) { viewModel.play(state.value, it) }
                Load.Busy -> Loading()
                is Load.Failed -> Message(state.message, viewModel::loadHome)
                Load.Idle -> Unit
            }
        }
        item {
            when (val state = viewModel.trending) {
                is Load.Done -> Shelf("Trending", state.value) { viewModel.play(state.value, it) }
                Load.Busy -> Loading()
                is Load.Failed -> Message("Trending: ${state.message}", viewModel::loadHome)
                Load.Idle -> Unit
            }
        }
    }
}

@Composable
fun SearchScreen(viewModel: MainViewModel, openCollection: (String, Boolean) -> Unit) {
    val history by viewModel.library.searches.collectAsStateWithLifecycle(emptyList())
    val focus = LocalFocusManager.current
    var linkDialog by remember { mutableStateOf(false) }
    val submit = { text: String -> focus.clearFocus(); viewModel.search(text) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                value = viewModel.query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                placeholder = { Text("Search") },
                trailingIcon = {
                    if (viewModel.query.isNotEmpty()) IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Filled.Close, "Clear")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(viewModel.query) }),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchFilter.entries.forEach { f ->
                    FilterChip(
                        selected = viewModel.filter == f,
                        onClick = { viewModel.onFilterChange(f) },
                        label = { Text(f.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }
            TextButton(onClick = { linkDialog = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Open a YouTube or audio link")
            }
        }
        items(viewModel.suggestions) { suggestion ->
            Text(suggestion, Modifier.fillMaxWidth().clickable { submit(suggestion) }.padding(16.dp))
        }
        if (viewModel.query.isBlank() && history.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionTitle("Search history")
                    TextButton(onClick = { viewModel.action { viewModel.library.clearSearches() } }) {
                        Text("Clear all")
                    }
                }
            }
            items(history, key = { it }) { q ->
                Row(
                    Modifier.fillMaxWidth().clickable { submit(q) }.padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.History, null)
                    Text(q, Modifier.weight(1f).padding(start = 12.dp))
                    IconButton(onClick = { viewModel.action { viewModel.library.removeSearch(q) } }) {
                        Icon(Icons.Filled.Close, "Remove")
                    }
                }
            }
        }
        when (val state = viewModel.results) {
            Load.Idle -> Unit
            Load.Busy -> item { Loading() }
            is Load.Failed -> item { Message(state.message) { submit(viewModel.query) } }
            is Load.Done -> {
                if (state.value.isEmpty()) item { Message("No results.") }
                val songs = state.value.filterIsInstance<SearchItem.Song>().map { it.track }
                items(state.value) { result ->
                    when (result) {
                        is SearchItem.Song -> SongRow(viewModel, result.track, onClick = {
                            viewModel.play(songs, songs.indexOf(result.track))
                        })
                        is SearchItem.Channel -> ListRow(
                            result.channel.name, "Channel", result.channel.thumbnailUrl,
                            onClick = { openCollection(result.channel.url, true) },
                        )
                        is SearchItem.Playlist -> ListRow(
                            result.playlist.name, "Playlist • ${result.playlist.uploader}", result.playlist.thumbnailUrl,
                            onClick = { openCollection(result.playlist.url, false) },
                        )
                    }
                }
            }
        }
    }

    if (linkDialog) TextDialog("Paste a link", onDismiss = { linkDialog = false }) {
        viewModel.openLink(it, openCollection)
    }
}
