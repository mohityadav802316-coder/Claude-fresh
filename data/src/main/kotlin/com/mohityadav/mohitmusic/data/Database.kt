package com.mohityadav.mohitmusic.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val source: String,
    val durationMs: Long,
    val artworkUrl: String?,
) {
    fun toTrack() = Track(id, title, artist, uri, SourceType.valueOf(source), durationMs, artworkUrl)
}

fun Track.toEntity() = TrackEntity(id, title, artist, uri, source.name, durationMs, artworkUrl)

/** kind is FAVORITE or SAVED. */
@Entity(tableName = "flags", primaryKeys = ["trackId", "kind"])
data class FlagEntity(val trackId: String, val kind: String, val addedAt: Long)

@Entity(tableName = "playlists")
data class PlaylistEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(tableName = "playlist_items", primaryKeys = ["playlistId", "trackId"])
data class PlaylistItemEntity(val playlistId: Long, val trackId: String, val position: Int)

data class PlaylistInfo(val id: Long, val name: String, val trackCount: Int)

@Entity(tableName = "history")
data class HistoryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val trackId: String, val playedAt: Long)

data class HistoryRow(@Embedded val track: TrackEntity, val historyId: Long, val playedAt: Long)

@Entity(tableName = "searches")
data class SearchEntity(@PrimaryKey val query: String, val searchedAt: Long)

@Entity(tableName = "channels")
data class ChannelEntity(
    @PrimaryKey val url: String,
    val name: String,
    val thumbnailUrl: String?,
    val latestTrackUrl: String? = null,
    val latestTitle: String? = null,
    val hasUpdate: Boolean = false,
    val notify: Boolean = true,
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val status: String,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val destinationUri: String? = null,
    val error: String? = null,
    val createdAt: Long,
)

@Dao
interface LibraryDao {
    @Upsert suspend fun upsertTrack(track: TrackEntity)

    @Query("SELECT t.* FROM tracks t JOIN flags f ON t.id = f.trackId WHERE f.kind = :kind ORDER BY f.addedAt DESC")
    fun flagged(kind: String): Flow<List<TrackEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM flags WHERE trackId = :id AND kind = :kind)")
    fun hasFlag(id: String, kind: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addFlag(flag: FlagEntity): Long

    @Query("DELETE FROM flags WHERE trackId = :id AND kind = :kind")
    suspend fun removeFlag(id: String, kind: String): Int

    @Query("SELECT p.id, p.name, COUNT(i.trackId) AS trackCount FROM playlists p LEFT JOIN playlist_items i ON i.playlistId = p.id GROUP BY p.id ORDER BY p.name COLLATE NOCASE")
    fun playlists(): Flow<List<PlaylistInfo>>

    @Insert suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :id") suspend fun clearPlaylist(id: Long)

    @Transaction suspend fun deletePlaylist(id: Long) {
        clearPlaylist(id)
        deletePlaylistRow(id)
    }

    @Query("SELECT t.* FROM tracks t JOIN playlist_items i ON t.id = i.trackId WHERE i.playlistId = :id ORDER BY i.position")
    fun playlistTracks(id: Long): Flow<List<TrackEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlistId = :id")
    suspend fun nextPosition(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addItem(item: PlaylistItemEntity)

    @Insert suspend fun addItems(items: List<PlaylistItemEntity>)

    /** Used for removing and reordering. */
    @Transaction suspend fun replaceItems(id: Long, trackIds: List<String>) {
        clearPlaylist(id)
        addItems(trackIds.mapIndexed { i, t -> PlaylistItemEntity(id, t, i) })
    }

    @Insert suspend fun addHistory(entry: HistoryEntity)

    @Query("SELECT t.*, h.id AS historyId, h.playedAt AS playedAt FROM tracks t JOIN history h ON t.id = h.trackId ORDER BY h.playedAt DESC LIMIT 500")
    fun history(): Flow<List<HistoryRow>>

    @Query("SELECT t.* FROM tracks t JOIN (SELECT trackId, MAX(playedAt) AS lastPlayed FROM history GROUP BY trackId) h ON t.id = h.trackId ORDER BY h.lastPlayed DESC LIMIT 30")
    fun recentlyPlayed(): Flow<List<TrackEntity>>

    @Query("DELETE FROM history WHERE id = :id") suspend fun removeHistory(id: Long)
    @Query("DELETE FROM history") suspend fun clearHistory()

    @Upsert suspend fun addSearch(search: SearchEntity)
    @Query("SELECT `query` FROM searches ORDER BY searchedAt DESC LIMIT 50") fun searches(): Flow<List<String>>
    @Query("DELETE FROM searches WHERE `query` = :query") suspend fun removeSearch(query: String)
    @Query("DELETE FROM searches") suspend fun clearSearches()

    @Upsert suspend fun upsertChannel(channel: ChannelEntity)
    @Query("SELECT * FROM channels ORDER BY name COLLATE NOCASE") fun channels(): Flow<List<ChannelEntity>>
    @Query("SELECT * FROM channels") suspend fun allChannels(): List<ChannelEntity>
    @Query("UPDATE channels SET latestTrackUrl = :latestUrl, latestTitle = :title, hasUpdate = :hasUpdate WHERE url = :url")
    suspend fun updateLatest(url: String, latestUrl: String?, title: String?, hasUpdate: Boolean)
    @Query("UPDATE channels SET hasUpdate = 0 WHERE url = :url") suspend fun markSeen(url: String)
    @Query("UPDATE channels SET notify = :notify WHERE url = :url") suspend fun setNotify(url: String, notify: Boolean)
    @Query("DELETE FROM channels WHERE url = :url") suspend fun removeChannel(url: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC") fun all(): Flow<List<DownloadEntity>>
    @Query("SELECT * FROM downloads WHERE id = :id") suspend fun get(id: String): DownloadEntity?
    @Upsert suspend fun upsert(download: DownloadEntity)
    @Query("UPDATE downloads SET status = 'RUNNING', downloadedBytes = :done, totalBytes = :total, error = NULL WHERE id = :id AND status IN ('QUEUED','RUNNING')")
    suspend fun progress(id: String, done: Long, total: Long)
    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id") suspend fun setStatus(id: String, status: String, error: String?)
    @Query("UPDATE downloads SET status = 'COMPLETED', destinationUri = :uri, downloadedBytes = :size, totalBytes = :size, error = NULL WHERE id = :id")
    suspend fun complete(id: String, uri: String, size: Long)
    @Query("DELETE FROM downloads WHERE id = :id") suspend fun delete(id: String)
}

@Database(
    entities = [TrackEntity::class, FlagEntity::class, PlaylistEntity::class, PlaylistItemEntity::class,
        HistoryEntity::class, SearchEntity::class, ChannelEntity::class, DownloadEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun downloads(): DownloadDao

    companion object {
        @Volatile private var instance: MusicDatabase? = null

        fun get(context: Context): MusicDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MusicDatabase::class.java, "mohit-music.db")
                .build().also { instance = it }
        }
    }
}
