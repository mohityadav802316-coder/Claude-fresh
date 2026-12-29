package com.mohityadav.mohitmusic

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.mohityadav.mohitmusic.core.LinkResult
import com.mohityadav.mohitmusic.core.Links
import com.mohityadav.mohitmusic.core.RemoteCollection
import com.mohityadav.mohitmusic.core.SearchFilter
import com.mohityadav.mohitmusic.core.SearchItem
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import com.mohityadav.mohitmusic.data.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Busy : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as MohitApp
    val engine = app.engine
    val library = app.library
    val settings = app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    var query by mutableStateOf("")
        private set
    var filter by mutableStateOf(SearchFilter.VIDEOS)
        private set
    var results by mutableStateOf<Load<List<SearchItem>>>(Load.Idle)
        private set
    var suggestions by mutableStateOf<List<String>>(emptyList())
        private set
    var trending by mutableStateOf<Load<List<Track>>>(Load.Idle)
        private set
    var recommended by mutableStateOf<Load<List<Track>>>(Load.Idle)
        private set
    var remote by mutableStateOf<Load<RemoteCollection>>(Load.Idle)
        private set
    var local by mutableStateOf<Load<List<Track>>>(Load.Idle)
        private set

    /** One-time text shown in a snackbar. */
    var notice by mutableStateOf<String?>(null)

    private var searchJob: Job? = null
    private var suggestJob: Job? = null
    private var remoteJob: Job? = null

    init {
        loadHome()
    }

    private suspend fun <T> load(block: suspend () -> T): Load<T> = try {
        Load.Done(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Load.Failed(app.youtube.userMessage(e))
    }

    /** Runs a user action and shows any failure instead of crashing. */
    fun action(block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notice = e.message ?: "Something went wrong."
        }
    }

    fun loadHome() {
        viewModelScope.launch {
            trending = Load.Busy
            trending = load { app.youtube.trending() }
        }
        viewModelScope.launch {
            val last = library.recentlyPlayed.first().firstOrNull { it.source == SourceType.YOUTUBE }
            recommended = if (last == null) Load.Idle else {
                recommended = Load.Busy
                load { app.youtube.related(last.uri) }
            }
        }
    }

    fun onQueryChange(value: String) {
        query = value
        suggestJob?.cancel()
        if (value.isBlank()) {
            searchJob?.cancel()
            suggestions = emptyList()
            results = Load.Idle
            return
        }
        suggestJob = viewModelScope.launch {
            delay(300)
            suggestions = (load { app.youtube.suggestions(value) } as? Load.Done)?.value.orEmpty().take(6)
        }
    }

    fun onFilterChange(value: SearchFilter) {
        filter = value
        if (query.isNotBlank()) search(query)
    }

    fun search(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        suggestJob?.cancel()
        suggestions = emptyList()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (app.settings.current().saveHistory) library.addSearch(trimmed)
            results = Load.Busy
            results = load { app.youtube.search(trimmed, filter) }
        }
    }

    /** Handles a pasted or shared link: YouTube pages or direct https audio. */
    fun openLink(text: String, onCollection: (url: String, isChannel: Boolean) -> Unit) = action {
        val url = Links.firstUrl(text)
        when {
            url == null -> notice = "No link found."
            Links.isYouTube(url) -> {
                notice = "Opening link…"
                when (val result = load { app.youtube.open(url) }) {
                    is Load.Done -> when (val link = result.value) {
                        is LinkResult.Video -> play(listOf(link.track), 0)
                        is LinkResult.Collection -> onCollection(link.url, link.isChannel)
                    }
                    is Load.Failed -> notice = result.message
                    else -> Unit
                }
            }
            Links.isDirectAudioUrl(url) -> play(listOf(directTrack(url)), 0)
            else -> notice = "Only https audio links and YouTube links are supported."
        }
    }

    private fun directTrack(url: String) = Track.of(SourceType.DIRECT, url, Links.fileName(url), "Direct link")

    fun loadRemote(url: String, isChannel: Boolean) {
        remoteJob?.cancel()
        remoteJob = viewModelScope.launch {
            remote = Load.Busy
            remote = load { if (isChannel) app.youtube.channel(url) else app.youtube.playlist(url) }
            if (isChannel) library.markChannelSeen(url)
        }
    }

    fun loadLocal() {
        viewModelScope.launch {
            local = Load.Busy
            local = try {
                Load.Done(app.localAudio.scan())
            } catch (e: SecurityException) {
                Load.Failed("Audio permission is required to list device files.")
            }
        }
    }

    fun openFile(uri: Uri) = action { play(listOf(app.localAudio.fromPickedFile(uri)), 0) }

    fun play(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        if (settings.value.playWholeList) engine.playTracks(tracks, index)
        else engine.playTracks(listOf(tracks[index.coerceIn(tracks.indices)]))
    }

    fun toggleFavorite(track: Track) = action { library.toggleFavorite(track) }
    fun toggleSaved(track: Track) = action {
        val wasSaved = library.saved.first().any { it.id == track.id }
        library.toggleSaved(track)
        notice = if (wasSaved) "Removed from saved tracks" else "Saved to library"
    }

    fun addToPlaylist(playlistId: Long, tracks: List<Track>) = action {
        library.addToPlaylist(playlistId, tracks)
        notice = "Added to playlist"
    }

    fun createPlaylist(name: String, tracks: List<Track> = emptyList()) = action {
        val id = library.createPlaylist(name)
        library.addToPlaylist(id, tracks)
        notice = "Playlist created"
    }

    fun download(track: Track) = action {
        app.downloads.start(track)
        notice = "Download started"
    }

    fun saveChannel(collection: RemoteCollection) = action {
        library.saveChannel(collection.url, collection.name, collection.thumbnailUrl, collection.tracks.firstOrNull())
        notice = "Channel saved"
    }

    fun refreshSavedChannels() = action {
        notice = "Refreshing channels…"
        val failed = refreshChannels(app)
        notice = if (failed == 0) "Channels are up to date" else "$failed channel(s) could not be refreshed"
    }

    fun updateSettings(change: (Settings) -> Settings) = action { app.settings.update(change) }

    @OptIn(ExperimentalCoilApi::class)
    fun clearCache() = action {
        withContext(Dispatchers.IO) {
            app.imageLoader.diskCache?.clear()
            app.cacheDir.listFiles()?.filter { it.name != "image_cache" }?.forEach { it.deleteRecursively() }
        }
        app.imageLoader.memoryCache?.clear()
        app.providers.clear()
        notice = "Cache cleared"
    }

    fun clearHistory() = action {
        library.clearHistory()
        library.clearSearches()
        notice = "Playback and search history cleared"
    }
}
