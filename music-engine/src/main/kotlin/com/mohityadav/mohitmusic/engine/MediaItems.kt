package com.mohityadav.mohitmusic.engine

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track

internal const val SCHEME = "mohit"
private const val KEY_SOURCE = "source"
private const val KEY_URI = "uri"
private const val KEY_DURATION = "duration"

/** The player sees a mohit:// URI; the real stream is resolved when loading starts. */
internal fun Track.toMediaItem(): MediaItem {
    val playUri = Uri.Builder().scheme(SCHEME).authority("track")
        .appendQueryParameter(KEY_SOURCE, source.name)
        .appendQueryParameter(KEY_URI, uri)
        .build()
    val extras = Bundle().apply {
        putString(KEY_SOURCE, source.name)
        putString(KEY_URI, uri)
        putLong(KEY_DURATION, durationMs)
    }
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(playUri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(playUri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setExtras(extras)
                .build()
        )
        .build()
}

internal fun MediaItem.toTrack(): Track? {
    val extras = mediaMetadata.extras ?: return null
    val source = SourceType.entries.firstOrNull { it.name == extras.getString(KEY_SOURCE) } ?: return null
    val uri = extras.getString(KEY_URI) ?: return null
    return Track(
        id = mediaId,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        uri = uri,
        source = source,
        durationMs = extras.getLong(KEY_DURATION),
        artworkUrl = mediaMetadata.artworkUri?.toString(),
    )
}

internal fun trackFromPlayUri(uri: Uri): Track? {
    val source = SourceType.entries.firstOrNull { it.name == uri.getQueryParameter(KEY_SOURCE) } ?: return null
    val target = uri.getQueryParameter(KEY_URI) ?: return null
    return Track.of(source, target, "", "")
}
