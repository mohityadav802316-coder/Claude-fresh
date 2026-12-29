package com.mohityadav.mohitmusic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.ui.Loading
import com.mohityadav.mohitmusic.ui.MenuAction
import com.mohityadav.mohitmusic.ui.Message

@Composable
fun PlaylistScreen(viewModel: MainViewModel, id: Long, onDeleted: () -> Unit) {
    val playlists by viewModel.library.playlists.collectAsStateWithLifecycle(emptyList())
    val flow = remember(id) { viewModel.library.playlistTracks(id) }
    val tracks by flow.collectAsStateWithLifecycle(emptyList())
    val name = playlists.firstOrNull { it.id == id }?.name.orEmpty()
    var renaming by remember { mutableStateOf(false) }

    LazyColumn {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(name, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = tracks.isNotEmpty(), onClick = { viewModel.engine.playTracks(tracks) }) { Text("Play all") }
                    OutlinedButton(
                        enabled = tracks.isNotEmpty(),
                        onClick = { viewModel.engine.playTracks(tracks, shuffle = true) },
                    ) { Text("Shuffle") }
                }
                Row {
                    TextButton({ renaming = true }) { Text("Rename") }
                    TextButton({
                        viewModel.action { viewModel.library.deletePlaylist(id) }
                        onDeleted()
                    }) { Text("Delete playlist") }
                }
            }
        }
        if (tracks.isEmpty()) item { Message("Add tracks from any song's menu.") }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, track ->
            val extra = buildList {
                if (i > 0) add(MenuAction("Move up") { viewModel.action { viewModel.library.moveInPlaylist(id, i, i - 1) } })
                if (i < tracks.lastIndex) {
                    add(MenuAction("Move down") { viewModel.action { viewModel.library.moveInPlaylist(id, i, i + 1) } })
                }
                add(MenuAction("Remove from playlist") {
                    viewModel.action { viewModel.library.removeFromPlaylist(id, track.id) }
                })
            }
            SongRow(viewModel, track, onClick = { viewModel.engine.playTracks(tracks, i) }, extra = extra)
        }
    }
    if (renaming) TextDialog("Rename playlist", name, onDismiss = { renaming = false }) {
        viewModel.action { viewModel.library.renamePlaylist(id, it) }
    }
}

/** A public YouTube playlist or channel, kept separate from personal playlists. */
@Composable
fun RemoteScreen(viewModel: MainViewModel, url: String, isChannel: Boolean) {
    LaunchedEffect(url) { viewModel.loadRemote(url, isChannel) }
    when (val state = viewModel.remote) {
        is Load.Done -> {
            val data = state.value
            LazyColumn {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(data.name, style = MaterialTheme.typography.headlineSmall)
                        Text("${data.subtitle} • ${data.tracks.size} tracks loaded")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = data.tracks.isNotEmpty(), onClick = { viewModel.engine.playTracks(data.tracks) }) {
                                Text("Play all")
                            }
                            if (isChannel) OutlinedButton({ viewModel.saveChannel(data) }) { Text("Save channel") }
                            else OutlinedButton({ viewModel.createPlaylist(data.name, data.tracks) }) {
                                Text("Save as playlist")
                            }
                        }
                    }
                }
                itemsIndexed(data.tracks) { i, track ->
                    SongRow(viewModel, track, onClick = { viewModel.play(data.tracks, i) })
                }
            }
        }
        is Load.Failed -> Message(state.message) { viewModel.loadRemote(url, isChannel) }
        else -> Loading()
    }
}
