package com.mohityadav.mohitmusic

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohityadav.mohitmusic.core.RepeatSetting
import com.mohityadav.mohitmusic.core.TimeFormat
import com.mohityadav.mohitmusic.ui.Artwork
import com.mohityadav.mohitmusic.ui.MenuAction
import com.mohityadav.mohitmusic.ui.Message
import com.mohityadav.mohitmusic.ui.TrackRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(viewModel: MainViewModel, onClose: () -> Unit) {
    val state by viewModel.engine.state.collectAsStateWithLifecycle()
    val engine = viewModel.engine
    val track = state.current
    var showQueue by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val addToPlaylist = LocalAddToPlaylist.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth()) {
            IconButton(onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close player") }
        }
        if (track == null) {
            Message("Nothing is playing.")
            return@Column
        }
        val favoriteFlow = remember(track.id) { viewModel.library.isFavorite(track.id) }
        val favorite by favoriteFlow.collectAsStateWithLifecycle(false)

        Crossfade(track.artworkUrl, label = "artwork") { Artwork(it, Modifier.fillMaxWidth().aspectRatio(4f / 3f)) }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ viewModel.toggleFavorite(track) }) {
                Icon(if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite")
            }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            TextButton({ engine.play() }) { Text("Retry") }
        }

        val duration = state.durationMs.coerceAtLeast(1)
        val position = dragging ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        Slider(
            value = position,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { engine.seekTo((it * duration).toLong()) }
                dragging = null
            },
            enabled = state.durationMs > 0,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(TimeFormat.duration((position * state.durationMs).toLong()))
            if (state.isBuffering) CircularProgressIndicator(Modifier.size(20.dp))
            Text(TimeFormat.duration(state.durationMs))
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val accent = MaterialTheme.colorScheme.primary
            val normal = LocalContentColor.current
            IconButton({ engine.toggleShuffle() }) {
                Icon(Icons.Filled.Shuffle, if (state.shuffle) "Shuffle on" else "Shuffle off",
                    tint = if (state.shuffle) accent else normal)
            }
            IconButton({ engine.previous() }) { Icon(Icons.Filled.SkipPrevious, "Previous") }
            IconButton({ engine.togglePlayPause() }, Modifier.size(72.dp)) {
                Icon(if (state.playWhenReady) Icons.Filled.PauseCircle else Icons.Filled.PlayCircle,
                    if (state.playWhenReady) "Pause" else "Play", Modifier.size(72.dp))
            }
            IconButton({ engine.next() }) { Icon(Icons.Filled.SkipNext, "Next") }
            IconButton({ engine.cycleRepeat() }) {
                Icon(if (state.repeat == RepeatSetting.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repeat ${state.repeat.name.lowercase()}",
                    tint = if (state.repeat == RepeatSetting.OFF) normal else accent)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconButton({ engine.seekBack() }) { Icon(Icons.Filled.Replay10, "Back 10 seconds") }
            IconButton({ engine.stop() }) { Icon(Icons.Filled.Stop, "Stop") }
            IconButton({ engine.seekForward() }) { Icon(Icons.Filled.Forward10, "Forward 10 seconds") }
        }
        Row {
            TextButton({ showQueue = true }) { Text("Queue (${state.queue.size})") }
            TextButton({ addToPlaylist(listOf(track)) }) { Text("Add to playlist") }
        }
    }

    if (showQueue) ModalBottomSheet(onDismissRequest = { showQueue = false }) {
        LazyColumn {
            itemsIndexed(state.queue) { i, item ->
                val actions = buildList {
                    if (i > 0) add(MenuAction("Move up") { engine.moveInQueue(i, i - 1) })
                    if (i < state.queue.lastIndex) add(MenuAction("Move down") { engine.moveInQueue(i, i + 1) })
                    add(MenuAction("Remove") { engine.removeFromQueue(i) })
                }
                val shown = if (i == state.index) item.copy(title = "▶ ${item.title}") else item
                TrackRow(shown, onClick = { engine.skipTo(i) }, actions = actions)
            }
        }
    }
}
