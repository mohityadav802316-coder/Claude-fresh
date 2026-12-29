package com.mohityadav.mohitmusic.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Device audio through MediaStore and files the user picks. */
class LocalAudio(private val context: Context) {
    /** Newest first. Needs the audio read permission. */
    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val result = mutableListOf<Track>()
        val columns = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID,
        )
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0))
                val art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), c.getLong(4))
                result += Track.of(SourceType.LOCAL, uri.toString(), c.getString(1) ?: "Unknown",
                    c.getString(2) ?: "Unknown artist", c.getLong(3), art.toString())
            }
        }
        result
    }

    suspend fun fromPickedFile(uri: Uri): Track = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        Track.of(SourceType.LOCAL, uri.toString(), name ?: "Audio file", "Local file")
    }
}
