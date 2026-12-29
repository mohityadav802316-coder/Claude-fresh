package com.mohityadav.mohitmusic.data

import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.core.moved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class LibraryRepository(private val dao: LibraryDao) {
    private fun Flow<List<TrackEntity>>.tracks() = map { list -> list.map { it.toTrack() } }

    val favorites: Flow<List<Track>> = dao.flagged(FAVORITE).tracks()
    val saved: Flow<List<Track>> = dao.flagged(SAVED).tracks()
    val recentlyPlayed: Flow<List<Track>> = dao.recentlyPlayed().tracks()
    val history: Flow<List<HistoryRow>> = dao.history()
    val playlists: Flow<List<PlaylistInfo>> = dao.playlists()
    val searches: Flow<List<String>> = dao.searches()
    val channels: Flow<List<ChannelEntity>> = dao.channels()

    fun isFavorite(id: String) = dao.hasFlag(id, FAVORITE)

    suspend fun toggleFavorite(track: Track) = toggle(track, FAVORITE)
    suspend fun toggleSaved(track: Track) = toggle(track, SAVED)

    private suspend fun toggle(track: Track, kind: String) {
        dao.upsertTrack(track.toEntity())
        if (dao.removeFlag(track.id, kind) == 0) dao.addFlag(FlagEntity(track.id, kind, System.currentTimeMillis()))
    }

    suspend fun recordPlay(track: Track) {
        dao.upsertTrack(track.toEntity())
        dao.addHistory(HistoryEntity(trackId = track.id, playedAt = System.currentTimeMillis()))
    }

    suspend fun removeHistory(id: Long) = dao.removeHistory(id)
    suspend fun clearHistory() = dao.clearHistory()

    suspend fun addSearch(query: String) = dao.addSearch(SearchEntity(query, System.currentTimeMillis()))
    suspend fun removeSearch(query: String) = dao.removeSearch(query)
    suspend fun clearSearches() = dao.clearSearches()

    fun playlistTracks(id: Long): Flow<List<Track>> = dao.playlistTracks(id).tracks()
    suspend fun createPlaylist(name: String): Long = dao.createPlaylist(PlaylistEntity(name = name.trim()))
    suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim())
    suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)

    suspend fun addToPlaylist(id: Long, tracks: List<Track>) {
        tracks.forEach {
            dao.upsertTrack(it.toEntity())
            dao.addItem(PlaylistItemEntity(id, it.id, dao.nextPosition(id)))
        }
    }

    suspend fun removeFromPlaylist(id: Long, trackId: String) {
        val ids = playlistTracks(id).first().map { it.id }
        dao.replaceItems(id, ids - trackId)
    }

    suspend fun moveInPlaylist(id: Long, from: Int, to: Int) {
        val ids = playlistTracks(id).first().map { it.id }
        dao.replaceItems(id, ids.moved(from, to))
    }

    suspend fun saveChannel(url: String, name: String, thumbnail: String?, latest: Track?) =
        dao.upsertChannel(ChannelEntity(url, name, thumbnail, latest?.uri, latest?.title))

    suspend fun allChannels() = dao.allChannels()
    suspend fun updateChannelLatest(channel: ChannelEntity, latest: Track?): Boolean {
        if (latest == null) return false
        val isNew = channel.latestTrackUrl != null && channel.latestTrackUrl != latest.uri
        dao.updateLatest(channel.url, latest.uri, latest.title, isNew || channel.hasUpdate)
        return isNew
    }

    suspend fun markChannelSeen(url: String) = dao.markSeen(url)
    suspend fun setChannelNotify(url: String, notify: Boolean) = dao.setNotify(url, notify)
    suspend fun removeChannel(url: String) = dao.removeChannel(url)

    private companion object {
        const val FAVORITE = "FAVORITE"
        const val SAVED = "SAVED"
    }
}
