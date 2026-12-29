package com.mohityadav.mohitmusic.engine

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.mohityadav.mohitmusic.core.RepeatSetting
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerState(
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatSetting = RepeatSetting.OFF,
    val error: String? = null,
) {
    val current: Track? get() = queue.getOrNull(index)
}

/** The public API of the engine. Create one per process and use it from the main thread. */
class MusicEngine(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    init {
        scope.launch {
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            val connected = MediaController.Builder(appContext, token).buildAsync().await()
            controller = connected
            connected.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = publish()
            })
            pending.forEach { it(connected) }
            pending.clear()
            publish()
            while (isActive) {
                delay(500)
                if (connected.isPlaying) publish()
            }
        }
    }

    private fun run(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else pending.add(action)
    }

    private fun publish() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).toTrack() }
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        _state.value = PlayerState(
            queue = queue,
            index = c.currentMediaItemIndex,
            isPlaying = c.isPlaying,
            playWhenReady = c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = duration ?: queue.getOrNull(c.currentMediaItemIndex)?.durationMs ?: 0,
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatSetting.ONE
                Player.REPEAT_MODE_ALL -> RepeatSetting.ALL
                else -> RepeatSetting.OFF
            },
            error = c.playerError?.let { "This stream could not be played (${it.errorCodeName})." },
        )
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) = run { c ->
        if (tracks.isEmpty()) return@run
        val start = if (shuffle) tracks.indices.random() else startIndex.coerceIn(tracks.indices)
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(tracks.map { it.toMediaItem() }, start, 0L)
        c.prepare()
        c.play()
    }

    fun play() = run { c ->
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
        c.play()
    }

    fun pause() = run { it.pause() }
    fun togglePlayPause() = if (state.value.playWhenReady) pause() else play()
    fun stop() = run { it.pause(); it.stop(); it.seekTo(0) }
    fun next() = run { it.seekToNextMediaItem() }
    fun previous() = run { it.seekToPrevious() }
    fun seekTo(positionMs: Long) = run { it.seekTo(positionMs) }
    fun seekForward() = run { it.seekForward() }
    fun seekBack() = run { it.seekBack() }
    fun skipTo(index: Int) = run { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.prepare()
            c.play()
        }
    }

    fun addToQueue(track: Track) = run { it.addMediaItem(track.toMediaItem()) }
    fun playNext(track: Track) = run {
        val at = if (it.mediaItemCount == 0) 0 else it.currentMediaItemIndex + 1
        it.addMediaItem(at, track.toMediaItem())
    }

    fun removeFromQueue(index: Int) = run { if (index in 0 until it.mediaItemCount) it.removeMediaItem(index) }
    fun moveInQueue(from: Int, to: Int) = run {
        if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) it.moveMediaItem(from, to)
    }

    fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = run {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}
