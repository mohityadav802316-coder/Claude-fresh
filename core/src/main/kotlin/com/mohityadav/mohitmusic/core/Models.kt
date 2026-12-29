package com.mohityadav.mohitmusic.core

/** Where a track comes from. Add a value here when adding a new provider. */
enum class SourceType { YOUTUBE, LOCAL, DIRECT }

/**
 * Provider independent track. [uri] is a page URL (YouTube), a content URI (local)
 * or an https URL (direct audio). The playable stream is resolved just before playback.
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val source: SourceType,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
) {
    companion object {
        fun idFor(source: SourceType, uri: String) = "${source.name}:$uri"

        fun of(source: SourceType, uri: String, title: String, artist: String,
               durationMs: Long = 0L, artworkUrl: String? = null) =
            Track(idFor(source, uri), title, artist, uri, source, durationMs, artworkUrl)
    }
}

data class ChannelSummary(
    val url: String,
    val name: String,
    val thumbnailUrl: String?,
    val subscriberCount: Long = -1,
)

data class RemotePlaylistSummary(
    val url: String,
    val name: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val trackCount: Long = -1,
)

sealed interface SearchItem {
    data class Song(val track: Track) : SearchItem
    data class Channel(val channel: ChannelSummary) : SearchItem
    data class Playlist(val playlist: RemotePlaylistSummary) : SearchItem
}

enum class SearchFilter { VIDEOS, CHANNELS, PLAYLISTS }

/** A remote playlist or channel together with the tracks that could be listed. */
data class RemoteCollection(
    val url: String,
    val name: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val tracks: List<Track>,
)

sealed interface LinkResult {
    data class Video(val track: Track) : LinkResult
    data class Collection(val url: String, val isChannel: Boolean) : LinkResult
}
