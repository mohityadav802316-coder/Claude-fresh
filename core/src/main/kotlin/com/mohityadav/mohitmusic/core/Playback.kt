package com.mohityadav.mohitmusic.core

enum class RepeatSetting { OFF, ONE, ALL }

/** Everything needed to restore playback after the process is closed. */
data class QueueSnapshot(
    val tracks: List<Track>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: RepeatSetting,
)

/** Implemented by the application and used by the playback service. */
interface PlaybackHost {
    val providers: ProviderRegistry
    suspend fun preferredQuality(): AudioQuality
    suspend fun restoreSnapshot(): QueueSnapshot?
    suspend fun saveSnapshot(snapshot: QueueSnapshot)
    suspend fun onTrackStarted(track: Track)
    suspend fun backgroundPlaybackEnabled(): Boolean
}
