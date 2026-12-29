package com.mohityadav.mohitmusic.engine

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mohityadav.mohitmusic.core.PlaybackHost
import com.mohityadav.mohitmusic.core.QueueSnapshot
import com.mohityadav.mohitmusic.core.RepeatSetting
import com.mohityadav.mohitmusic.core.StreamUnavailableException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The application class implements this to give the service its dependencies. */
interface PlaybackHostOwner {
    val playbackHost: PlaybackHost
}

/** Foreground media service: background playback, notification and lock-screen controls. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var host: PlaybackHost
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private var restored = false
    private var lastStartedId: String? = null
    private var retries = 0

    override fun onCreate() {
        super.onCreate()
        host = (application as PlaybackHostOwner).playbackHost

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
            .setAllowCrossProtocolRedirects(false)
        val resolving = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            if (spec.uri.scheme != SCHEME) return@Factory spec
            val track = trackFromPlayUri(spec.uri) ?: throw StreamUnavailableException("Invalid track")
            // Runs on the player's loader thread, so blocking here does not block the UI.
            val stream = try {
                runBlocking { host.providers.resolve(track, host.preferredQuality()) }
            } catch (e: java.io.IOException) {
                throw e
            } catch (e: Exception) {
                throw StreamUnavailableException(e.message ?: "Stream unavailable", e)
            }
            spec.withUri(android.net.Uri.parse(stream.url))
        }

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(resolving))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true, // handle audio focus and interruptions
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player.addListener(listener)

        val builder = MediaSession.Builder(this, player).setCallback(callback)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            builder.setSessionActivity(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        session = builder.build()

        scope.launch {
            val snapshot = runCatching { host.restoreSnapshot() }.getOrNull()
            if (snapshot != null && snapshot.tracks.isNotEmpty() && player.mediaItemCount == 0) restore(snapshot)
            restored = true
            while (isActive) {
                delay(10_000)
                if (player.isPlaying) save()
            }
        }
    }

    private fun restore(s: QueueSnapshot) {
        player.setMediaItems(s.tracks.map { it.toMediaItem() }, s.index.coerceIn(s.tracks.indices), s.positionMs)
        player.shuffleModeEnabled = s.shuffle
        player.repeatMode = when (s.repeat) {
            RepeatSetting.OFF -> Player.REPEAT_MODE_OFF
            RepeatSetting.ONE -> Player.REPEAT_MODE_ONE
            RepeatSetting.ALL -> Player.REPEAT_MODE_ALL
        }
        // Not prepared: nothing is fetched until the user presses play.
    }

    private fun save() {
        if (!restored) return
        val tracks = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toTrack() }
        val snapshot = QueueSnapshot(
            tracks = tracks,
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0),
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatSetting.ONE
                Player.REPEAT_MODE_ALL -> RepeatSetting.ALL
                else -> RepeatSetting.OFF
            },
        )
        scope.launch { runCatching { host.saveSnapshot(snapshot) } }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            retries = 0
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) retries = 0
        }

        /** An expired or rejected stream URL is discarded and extracted again. */
        override fun onPlayerError(error: PlaybackException) {
            val id = player.currentMediaItem?.mediaId ?: return
            if (error.errorCode in 2000..2999 && retries < 2) {
                retries++
                host.providers.invalidate(id)
                player.prepare()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            val track = player.currentMediaItem?.toTrack()
            if (player.isPlaying && track != null && track.id != lastStartedId) {
                lastStartedId = track.id
                scope.launch { runCatching { host.onTrackStarted(track) } }
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) save()
        }
    }

    private val callback = object : MediaSession.Callback {
        // Controllers do not send the playback URI across processes; rebuild it. Only this app may add items.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val items = if (controller.packageName != packageName) mutableListOf() else mediaItems
                .map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }
                .toMutableList()
            return Futures.immediateFuture(items)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val background = runBlocking { host.backgroundPlaybackEnabled() }
        if (!background) player.pause()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        player.release()
        scope.cancel()
        super.onDestroy()
    }
}
