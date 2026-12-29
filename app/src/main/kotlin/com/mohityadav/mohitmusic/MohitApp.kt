package com.mohityadav.mohitmusic

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.mohityadav.mohitmusic.core.AudioQuality
import com.mohityadav.mohitmusic.core.PassthroughProvider
import com.mohityadav.mohitmusic.core.PlaybackHost
import com.mohityadav.mohitmusic.core.ProviderRegistry
import com.mohityadav.mohitmusic.core.QueueSnapshot
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.data.DownloadRepository
import com.mohityadav.mohitmusic.data.LibraryRepository
import com.mohityadav.mohitmusic.data.LocalAudio
import com.mohityadav.mohitmusic.data.MusicDatabase
import com.mohityadav.mohitmusic.data.SettingsRepository
import com.mohityadav.mohitmusic.data.SnapshotStore
import com.mohityadav.mohitmusic.engine.MusicEngine
import com.mohityadav.mohitmusic.engine.PlaybackHostOwner
import com.mohityadav.mohitmusic.youtube.YouTubeAudioProvider
import com.mohityadav.mohitmusic.youtube.YouTubeConnector
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Manual dependency container; one instance per process. */
class MohitApp : Application(), PlaybackHostOwner {
    val settings by lazy { SettingsRepository(this) }
    private val database by lazy { MusicDatabase.get(this) }
    val library by lazy { LibraryRepository(database.library()) }
    val downloads by lazy { DownloadRepository(this, database.downloads()) }
    val localAudio by lazy { LocalAudio(this) }
    private val snapshots by lazy { SnapshotStore(this) }
    val youtube by lazy {
        YouTubeConnector("en", Locale.getDefault().country.ifBlank { "IN" })
    }
    val providers by lazy {
        ProviderRegistry(
            listOf(
                YouTubeAudioProvider(youtube),
                PassthroughProvider(SourceType.LOCAL),
                PassthroughProvider(SourceType.DIRECT),
            )
        )
    }
    val engine by lazy { MusicEngine(this) }

    override val playbackHost: PlaybackHost by lazy {
        object : PlaybackHost {
            override val providers: ProviderRegistry get() = this@MohitApp.providers
            override suspend fun preferredQuality(): AudioQuality = settings.current().quality
            override suspend fun restoreSnapshot(): QueueSnapshot? =
                if (settings.current().restoreQueue) snapshots.load() else null
            override suspend fun saveSnapshot(snapshot: QueueSnapshot) = snapshots.save(snapshot)
            override suspend fun onTrackStarted(track: Track) {
                if (settings.current().saveHistory) library.recordPlay(track)
            }
            override suspend fun backgroundPlaybackEnabled(): Boolean = settings.current().backgroundPlayback
        }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "Saved channel updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val refresh = PeriodicWorkRequestBuilder<ChannelRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork("channel-refresh", ExistingPeriodicWorkPolicy.KEEP, refresh)
    }

    companion object {
        const val CHANNEL_UPDATES = "channel_updates"
    }
}
