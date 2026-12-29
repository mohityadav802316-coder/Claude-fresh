package com.mohityadav.mohitmusic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.core.TimeFormat
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.data.DownloadEntity
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.ui.ListRow
import com.mohityadav.mohitmusic.ui.Loading
import com.mohityadav.mohitmusic.ui.MenuAction
import com.mohityadav.mohitmusic.ui.Message

private val tabs = listOf("Favorites", "Saved", "Recent", "Local", "Playlists", "Downloads", "History", "Channels")

@Composable
fun LibraryScreen(viewModel: MainViewModel, onPlaylist: (Long) -> Unit, openCollection: (String, Boolean) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, name -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name) }) }
        }
        when (tab) {
            0 -> TrackList(viewModel, viewModel.library.favorites.collectAsStateWithLifecycle(emptyList()).value, "No favorites yet.")
            1 -> TrackList(viewModel, viewModel.library.saved.collectAsStateWithLifecycle(emptyList()).value, "No saved tracks yet.")
            2 -> TrackList(viewModel, viewModel.library.recentlyPlayed.collectAsStateWithLifecycle(emptyList()).value, "Nothing played yet.")
            3 -> LocalTab(viewModel)
            4 -> PlaylistsTab(viewModel, onPlaylist)
            5 -> DownloadsTab(viewModel)
            6 -> HistoryTab(viewModel)
            else -> ChannelsTab(viewModel, openCollection)
        }
    }
}

@Composable
private fun TrackList(viewModel: MainViewModel, tracks: List<Track>, empty: String) {
    if (tracks.isEmpty()) Message(empty)
    else LazyColumn {
        itemsIndexed(tracks) { i, track -> SongRow(viewModel, track, onClick = { viewModel.play(tracks, i) }) }
    }
}

@Composable
private fun LocalTab(viewModel: MainViewModel) {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember {
        mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Keep access so the file can be replayed from the library later.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.openFile(uri)
        }
    }
    LaunchedEffect(granted) { if (granted) viewModel.loadLocal() }

    Column {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pick.launch(arrayOf("audio/*", "application/ogg")) }) { Text("Open a file") }
            if (granted) OutlinedButton(onClick = viewModel::loadLocal) { Text("Rescan") }
            else Button(onClick = { ask.launch(permission) }) { Text("Allow audio access") }
        }
        if (granted) when (val state = viewModel.local) {
            is Load.Done -> TrackList(viewModel, state.value, "No audio files found on this device.")
            is Load.Failed -> Message(state.message, viewModel::loadLocal)
            Load.Busy -> Loading()
            Load.Idle -> Unit
        }
    }
}

@Composable
private fun PlaylistsTab(viewModel: MainViewModel, onPlaylist: (Long) -> Unit) {
    val playlists by viewModel.library.playlists.collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }
    LazyColumn {
        item { Button(onClick = { creating = true }, modifier = Modifier.padding(16.dp)) { Text("New playlist") } }
        items(playlists, key = { it.id }) { p ->
            ListRow(p.name, "${p.trackCount} tracks", null, onClick = { onPlaylist(p.id) })
        }
    }
    if (creating) TextDialog("New playlist", onDismiss = { creating = false }) { viewModel.createPlaylist(it) }
}

@Composable
private fun DownloadsTab(viewModel: MainViewModel) {
    val downloads by viewModel.app.downloads.downloads.collectAsStateWithLifecycle(emptyList())
    var adding by remember { mutableStateOf(false) }
    LazyColumn {
        item {
            Column(Modifier.padding(16.dp)) {
                Button(onClick = { adding = true }) { Text("Download from link") }
                Text("Direct https audio files that you have the right to download. YouTube is not downloadable.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        items(downloads, key = { it.id }) { DownloadRow(viewModel, it) }
    }
    if (adding) TextDialog("Audio file link", onDismiss = { adding = false }) { url ->
        viewModel.download(com.mohityadav.mohitmusic.core.Track.of(
            SourceType.DIRECT, url, com.mohityadav.mohitmusic.core.Links.fileName(url), "Direct link"))
    }
}

@Composable
private fun DownloadRow(viewModel: MainViewModel, item: DownloadEntity) {
    val repo = viewModel.app.downloads
    val total = if (item.totalBytes >= 0) TimeFormat.bytes(item.totalBytes) else "unknown size"
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(item.title)
        Text("${item.status} • ${TimeFormat.bytes(item.downloadedBytes)} of $total",
            style = MaterialTheme.typography.bodySmall)
        item.destinationUri?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
        item.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (item.status == "RUNNING" && item.totalBytes > 0) {
            LinearProgressIndicator(
                progress = { item.downloadedBytes.toFloat() / item.totalBytes }, modifier = Modifier.fillMaxWidth()
            )
        }
        Row {
            when (item.status) {
                "QUEUED", "RUNNING" -> TextButton({ viewModel.action { repo.pause(item.id) } }) { Text("Pause") }
                "PAUSED" -> TextButton({ viewModel.action { repo.resume(item.id) } }) { Text("Resume") }
                "FAILED" -> TextButton({ viewModel.action { repo.resume(item.id) } }) { Text("Retry") }
                "COMPLETED" -> TextButton({
                    val uri = item.destinationUri ?: return@TextButton
                    viewModel.play(listOf(Track.of(SourceType.LOCAL, uri, item.title, "Downloaded")), 0)
                }) { Text("Play") }
            }
            if (item.status == "COMPLETED") {
                TextButton({ viewModel.action { repo.remove(item.id, deleteFile = false) } }) { Text("Remove") }
                TextButton({ viewModel.action { repo.remove(item.id, deleteFile = true) } }) { Text("Delete file") }
            } else {
                TextButton({ viewModel.action { repo.remove(item.id, deleteFile = false) } }) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun HistoryTab(viewModel: MainViewModel) {
    val history by viewModel.library.history.collectAsStateWithLifecycle(emptyList())
    if (history.isEmpty()) Message("History is empty.")
    else LazyColumn {
        item { TextButton({ viewModel.action { viewModel.library.clearHistory() } }) { Text("Clear playback history") } }
        items(history, key = { it.historyId }) { row ->
            val track = row.track.toTrack()
            SongRow(viewModel, track, onClick = { viewModel.play(listOf(track), 0) }, extra = listOf(
                MenuAction("Remove from history") { viewModel.action { viewModel.library.removeHistory(row.historyId) } },
            ))
        }
    }
}

@Composable
private fun ChannelsTab(viewModel: MainViewModel, openCollection: (String, Boolean) -> Unit) {
    val channels by viewModel.library.channels.collectAsStateWithLifecycle(emptyList())
    if (channels.isEmpty()) Message("Save a channel from its page to see it here.")
    else LazyColumn {
        item { TextButton({ viewModel.refreshSavedChannels() }) { Text("Check for updates") } }
        items(channels, key = { it.url }) { c ->
            val status = (if (c.hasUpdate) "New: " else "Latest: ") + (c.latestTitle ?: "—") +
                (if (c.notify) "" else " • notifications off")
            ListRow(c.name, status, c.thumbnailUrl, onClick = { openCollection(c.url, true) }, actions = listOf(
                MenuAction(if (c.notify) "Turn notifications off" else "Turn notifications on") {
                    viewModel.action { viewModel.library.setChannelNotify(c.url, !c.notify) }
                },
                MenuAction("Remove channel") { viewModel.action { viewModel.library.removeChannel(c.url) } },
            ))
        }
    }
}
