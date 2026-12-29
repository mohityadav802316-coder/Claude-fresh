package com.mohityadav.mohitmusic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.core.Links
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.ui.MenuAction
import com.mohityadav.mohitmusic.ui.TrackRow

/** A track row with the menu that every list in the app shares. */
@Composable
fun SongRow(viewModel: MainViewModel, track: Track, onClick: () -> Unit, extra: List<MenuAction> = emptyList()) {
    val addToPlaylist = LocalAddToPlaylist.current
    val actions = buildList {
        add(MenuAction("Play next") { viewModel.engine.playNext(track) })
        add(MenuAction("Add to queue") { viewModel.engine.addToQueue(track) })
        add(MenuAction("Add to playlist") { addToPlaylist(listOf(track)) })
        add(MenuAction("Save / unsave") { viewModel.toggleSaved(track) })
        add(MenuAction("Favorite / unfavorite") { viewModel.toggleFavorite(track) })
        if (track.source == SourceType.DIRECT && Links.isDirectAudioUrl(track.uri)) {
            add(MenuAction("Download") { viewModel.download(track) })
        }
        addAll(extra)
    }
    TrackRow(track, onClick, actions)
}

@Composable
fun TextDialog(title: String, initial: String = "", onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true) },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()); onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AddToPlaylistDialog(viewModel: MainViewModel, tracks: List<Track>, onDismiss: () -> Unit) {
    val playlists by viewModel.library.playlists.collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextDialog("New playlist", onDismiss = onDismiss) { viewModel.createPlaylist(it, tracks) }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (playlists.isEmpty()) Text("No playlists yet.")
                playlists.forEach { playlist ->
                    Text(
                        playlist.name,
                        Modifier.fillMaxWidth().clickable {
                            viewModel.addToPlaylist(playlist.id, tracks)
                            onDismiss()
                        }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text("New playlist") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
