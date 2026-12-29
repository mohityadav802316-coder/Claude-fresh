package com.mohityadav.mohitmusic.core

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class AudioQuality { LOW, MEDIUM, HIGH }

/** A playable URL. [expiresAtMs] is null when the URL does not expire. */
data class ResolvedStream(val url: String, val expiresAtMs: Long? = null)

/** Extends IOException so the player reports it as a loading error. */
class StreamUnavailableException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Implement this to add a new audio source; the music engine needs no changes. */
interface AudioProvider {
    val source: SourceType
    suspend fun resolve(track: Track, quality: AudioQuality): ResolvedStream
}

/** Local files and direct URLs are already playable. */
class PassthroughProvider(override val source: SourceType) : AudioProvider {
    override suspend fun resolve(track: Track, quality: AudioQuality) = ResolvedStream(track.uri)
}

/** Picks the provider for a track and caches resolved URLs until shortly before expiry. */
class ProviderRegistry(
    providers: List<AudioProvider>,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val bySource = providers.associateBy { it.source }
    private val cache = ConcurrentHashMap<String, ResolvedStream>()

    suspend fun resolve(track: Track, quality: AudioQuality): ResolvedStream {
        val key = "${track.id}|$quality"
        cache[key]?.let { hit ->
            val expiry = hit.expiresAtMs
            if (expiry == null || expiry - EXPIRY_MARGIN_MS > clock()) return hit
        }
        val provider = bySource[track.source]
            ?: throw StreamUnavailableException("No provider for ${track.source}")
        return provider.resolve(track, quality).also { cache[key] = it }
    }

    /** Forget a URL that failed so that the next attempt extracts a fresh one. */
    fun invalidate(trackId: String) {
        cache.keys.removeAll { it.startsWith("$trackId|") }
    }

    fun clear() = cache.clear()

    private companion object {
        const val EXPIRY_MARGIN_MS = 60_000L
    }
}
