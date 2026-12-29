package com.mohityadav.mohitmusic.data

import android.content.Context
import com.mohityadav.mohitmusic.core.QueueSnapshot
import com.mohityadav.mohitmusic.core.RepeatSetting
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Stores the playback queue so it can be restored later. */
class SnapshotStore(context: Context) {
    private val file = File(context.filesDir, "queue.json")
    private val lock = Mutex()

    suspend fun save(s: QueueSnapshot) = lock.withLock {
        withContext(Dispatchers.IO) {
            val tracks = JSONArray()
            s.tracks.forEach {
                tracks.put(
                    JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist)
                        .put("uri", it.uri).put("source", it.source.name).put("duration", it.durationMs)
                        .put("art", it.artworkUrl ?: "")
                )
            }
            val json = JSONObject().put("tracks", tracks).put("index", s.index).put("position", s.positionMs)
                .put("shuffle", s.shuffle).put("repeat", s.repeat.name)
            file.writeText(json.toString())
        }
    }

    suspend fun load(): QueueSnapshot? = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                val json = JSONObject(file.readText())
                val array = json.getJSONArray("tracks")
                val tracks = (0 until array.length()).map { i ->
                    val t = array.getJSONObject(i)
                    Track(t.getString("id"), t.getString("title"), t.getString("artist"), t.getString("uri"),
                        SourceType.valueOf(t.getString("source")), t.getLong("duration"),
                        t.getString("art").ifBlank { null })
                }
                QueueSnapshot(tracks, json.getInt("index"), json.getLong("position"),
                    json.getBoolean("shuffle"), RepeatSetting.valueOf(json.getString("repeat")))
            }.getOrNull()
        }
    }
}
