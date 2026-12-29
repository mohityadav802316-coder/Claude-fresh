package com.mohityadav.mohitmusic.youtube

import com.mohityadav.mohitmusic.core.AudioProvider
import com.mohityadav.mohitmusic.core.AudioQuality
import com.mohityadav.mohitmusic.core.ResolvedStream
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.StreamCandidate
import com.mohityadav.mohitmusic.core.StreamSelector
import com.mohityadav.mohitmusic.core.StreamUnavailableException
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

/** Resolves a video page to a progressive audio stream. Live streams are not supported. */
class YouTubeAudioProvider(private val connector: YouTubeConnector) : AudioProvider {
    override val source = SourceType.YOUTUBE

    override suspend fun resolve(track: Track, quality: AudioQuality): ResolvedStream = try {
        runInterruptible(Dispatchers.IO) { extract(track.uri, quality) }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        throw StreamUnavailableException(connector.userMessage(e), e)
    }

    private fun extract(url: String, quality: AudioQuality): ResolvedStream {
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        val progressive = info.audioStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        // Prefer the original language over dubbed audio tracks.
        val original = progressive.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        val audio = original.ifEmpty { progressive }.map { StreamCandidate(it.content, it.averageBitrate) }

        // Fall back to a combined audio+video stream when no audio-only stream exists.
        val chosen = StreamSelector.select(audio, quality)?.url
            ?: info.videoStreams.firstOrNull { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }?.content
            ?: throw IllegalArgumentException("No playable stream is available for this video.")
        return ResolvedStream(chosen, StreamSelector.expiryMillis(chosen))
    }
}
