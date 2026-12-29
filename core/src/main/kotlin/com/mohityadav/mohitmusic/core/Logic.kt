package com.mohityadav.mohitmusic.core

import java.net.URI

data class StreamCandidate(val url: String, val bitrateKbps: Int)

object StreamSelector {
    /** LOW = smallest bitrate, HIGH = largest, MEDIUM = closest to 128 kbps. */
    fun select(candidates: List<StreamCandidate>, quality: AudioQuality): StreamCandidate? =
        when (quality) {
            AudioQuality.LOW -> candidates.minByOrNull { if (it.bitrateKbps > 0) it.bitrateKbps else Int.MAX_VALUE }
            AudioQuality.HIGH -> candidates.maxByOrNull { it.bitrateKbps }
            AudioQuality.MEDIUM -> candidates.minByOrNull { kotlin.math.abs(it.bitrateKbps - 128) }
        }

    /** Reads the `expire=<epoch seconds>` query parameter used by many signed media URLs. */
    fun expiryMillis(url: String): Long? =
        Regex("[?&/]expire[=/](\\d{9,11})").find(url)?.groupValues?.get(1)?.toLong()?.times(1000)
}

object TimeFormat {
    fun duration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = (total % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
    }

    fun bytes(value: Long): String = when {
        value < 0 -> "?"
        value < 1024 -> "$value B"
        value < 1024 * 1024 -> "${value / 1024} KB"
        else -> "${value / (1024 * 1024)}.${(value % (1024 * 1024)) * 10 / (1024 * 1024)} MB"
    }
}

object Links {
    private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")

    /** Finds the first http(s) URL in free text, e.g. text shared from another app. */
    fun firstUrl(text: String): String? = Regex("https?://\\S+").find(text)?.value

    private fun parse(url: String): URI? = runCatching { URI(url.trim()) }.getOrNull()

    fun isYouTube(url: String): Boolean = parse(url)?.host?.lowercase() in youtubeHosts

    /** Direct audio must be https and must not be a YouTube page. */
    fun isDirectAudioUrl(url: String): Boolean {
        val uri = parse(url) ?: return false
        return uri.scheme.equals("https", true) && uri.host != null && !isYouTube(url)
    }

    fun fileName(url: String): String {
        val last = parse(url)?.path?.substringAfterLast('/').orEmpty()
        return sanitizeFileName(last.ifBlank { "audio" })
    }

    fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').take(120).ifBlank { "audio" }
}

/** Returns a copy with the element at [from] moved to [to]; invalid indexes change nothing. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
