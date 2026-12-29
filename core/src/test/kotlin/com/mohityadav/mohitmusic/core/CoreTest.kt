package com.mohityadav.mohitmusic.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val streams = listOf(StreamCandidate("a", 48), StreamCandidate("b", 130), StreamCandidate("c", 160))

    @Test fun selectsByQuality() {
        assertEquals("a", StreamSelector.select(streams, AudioQuality.LOW)?.url)
        assertEquals("b", StreamSelector.select(streams, AudioQuality.MEDIUM)?.url)
        assertEquals("c", StreamSelector.select(streams, AudioQuality.HIGH)?.url)
        assertNull(StreamSelector.select(emptyList(), AudioQuality.HIGH))
    }

    @Test fun readsExpiry() {
        assertEquals(1_800_000_000_000L, StreamSelector.expiryMillis("https://x/v?a=1&expire=1800000000&b=2"))
        assertNull(StreamSelector.expiryMillis("https://x/song.mp3"))
    }

    @Test fun formatsTimeAndSize() {
        assertEquals("0:00", TimeFormat.duration(-5))
        assertEquals("3:05", TimeFormat.duration(185_000))
        assertEquals("1:01:01", TimeFormat.duration(3_661_000))
        assertEquals("1.5 MB", TimeFormat.bytes(1_572_864))
    }

    @Test fun classifiesLinks() {
        assertTrue(Links.isYouTube("https://youtu.be/abc"))
        assertFalse(Links.isYouTube("https://notyoutube.com/abc"))
        assertTrue(Links.isDirectAudioUrl("https://example.org/a.mp3"))
        assertFalse(Links.isDirectAudioUrl("http://example.org/a.mp3"))
        assertFalse(Links.isDirectAudioUrl("https://www.youtube.com/watch?v=1"))
        assertEquals("https://a.b/c", Links.firstUrl("see https://a.b/c now"))
        assertEquals("a_b.mp3", Links.sanitizeFileName("a:b.mp3"))
        assertEquals("song.mp3", Links.fileName("https://example.org/x/song.mp3?k=1"))
    }

    @Test fun movesItems() {
        assertEquals(listOf(2, 3, 1), listOf(1, 2, 3).moved(0, 2))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).moved(0, 9))
    }

    @Test fun cachesUntilExpiryOrInvalidation() = runBlocking {
        var calls = 0
        var now = 0L
        val provider = object : AudioProvider {
            override val source = SourceType.YOUTUBE
            override suspend fun resolve(track: Track, quality: AudioQuality) =
                ResolvedStream("url${++calls}", expiresAtMs = 200_000L)
        }
        val registry = ProviderRegistry(listOf(provider)) { now }
        val track = Track.of(SourceType.YOUTUBE, "u", "t", "a")
        assertEquals("url1", registry.resolve(track, AudioQuality.HIGH).url)
        assertEquals("url1", registry.resolve(track, AudioQuality.HIGH).url)
        now = 150_000L
        assertEquals("url2", registry.resolve(track, AudioQuality.HIGH).url)
        now = 0L
        registry.invalidate(track.id)
        assertEquals("url3", registry.resolve(track, AudioQuality.HIGH).url)
    }

    @Test(expected = StreamUnavailableException::class)
    fun failsWithoutProvider(): Unit = runBlocking {
        ProviderRegistry(emptyList()).resolve(Track.of(SourceType.LOCAL, "u", "t", "a"), AudioQuality.LOW)
    }
}
