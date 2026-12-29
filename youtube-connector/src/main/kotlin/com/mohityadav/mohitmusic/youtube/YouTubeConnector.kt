package com.mohityadav.mohitmusic.youtube

import com.mohityadav.mohitmusic.core.ChannelSummary
import com.mohityadav.mohitmusic.core.LinkResult
import com.mohityadav.mohitmusic.core.RemoteCollection
import com.mohityadav.mohitmusic.core.RemotePlaylistSummary
import com.mohityadav.mohitmusic.core.SearchFilter
import com.mohityadav.mohitmusic.core.SearchItem
import com.mohityadav.mohitmusic.core.SourceType
import com.mohityadav.mohitmusic.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException

/**
 * Public YouTube metadata through NewPipe Extractor. No sign-in, no DRM and no
 * paid or age-restricted access; such content is reported as unavailable.
 */
class YouTubeConnector(language: String = "en", country: String = "IN") {
    init {
        NewPipe.init(OkHttpDownloader(), Localization(language, country), ContentCountry(country))
    }

    private val service: StreamingService = ServiceList.YouTube

    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO) { block() }

    suspend fun search(query: String, filter: SearchFilter): List<SearchItem> = io {
        val name = when (filter) {
            SearchFilter.VIDEOS -> "videos"
            SearchFilter.CHANNELS -> "channels"
            SearchFilter.PLAYLISTS -> "playlists"
        }
        val handler = service.searchQHFactory.fromQuery(query, listOf(name), "")
        SearchInfo.getInfo(service, handler).relatedItems.mapNotNull { it.toSearchItem() }
    }

    suspend fun suggestions(query: String): List<String> = io {
        service.suggestionExtractor.suggestionList(query)
    }

    /** Trending music where YouTube offers it, otherwise the default public kiosk. */
    suspend fun trending(): List<Track> = io {
        val kiosks = service.kioskList
        val id = if ("trending_music" in kiosks.availableKiosks) "trending_music" else kiosks.defaultKioskId
        val extractor = kiosks.getExtractorById(id, null)
        extractor.fetchPage()
        extractor.initialPage.items.filterIsInstance<StreamInfoItem>().map { it.toTrack() }
    }

    suspend fun related(videoUrl: String): List<Track> = io {
        StreamInfo.getInfo(service, videoUrl).relatedItems.filterIsInstance<StreamInfoItem>().map { it.toTrack() }
    }

    suspend fun open(url: String): LinkResult = io {
        when (service.getLinkTypeByUrl(url)) {
            StreamingService.LinkType.STREAM -> {
                val info = StreamInfo.getInfo(service, url)
                LinkResult.Video(
                    Track.of(SourceType.YOUTUBE, info.url, info.name, info.uploaderName.orEmpty(),
                        info.duration.coerceAtLeast(0) * 1000, info.thumbnails.best())
                )
            }
            StreamingService.LinkType.CHANNEL -> LinkResult.Collection(url, isChannel = true)
            StreamingService.LinkType.PLAYLIST -> LinkResult.Collection(url, isChannel = false)
            else -> throw IllegalArgumentException("This is not a supported YouTube link.")
        }
    }

    suspend fun playlist(url: String, maxItems: Int = 300): RemoteCollection = io {
        val info = PlaylistInfo.getInfo(service, url)
        val items = info.relatedItems.toMutableList()
        var page = info.nextPage
        while (page != null && items.size < maxItems) {
            val more = PlaylistInfo.getMoreItems(service, url, page)
            items += more.items
            page = more.nextPage
        }
        RemoteCollection(url, info.name, info.uploaderName.orEmpty(), info.thumbnails.best(),
            items.take(maxItems).map { it.toTrack() })
    }

    suspend fun channel(url: String): RemoteCollection = io {
        val info = ChannelInfo.getInfo(service, url)
        val videos = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
        val tracks = videos?.let { tab ->
            ChannelTabInfo.getInfo(service, tab).relatedItems.filterIsInstance<StreamInfoItem>()
                .map { it.toTrack(fallbackArtist = info.name) }
        }.orEmpty()
        RemoteCollection(info.url, info.name, "Channel", info.avatars.best(), tracks)
    }

    fun userMessage(error: Throwable): String = when (error) {
        is AgeRestrictedContentException -> "Age-restricted content cannot be played."
        is PaidContentException -> "Paid or members-only content cannot be played."
        is GeographicRestrictionException -> "This content is not available in your country."
        is ContentNotAvailableException -> "This content is not available."
        is ReCaptchaException -> "YouTube is limiting requests from this network. Try again later."
        is IOException -> "Network problem. Check your connection and retry."
        is IllegalArgumentException -> error.message ?: "Unsupported request."
        else -> "YouTube could not be read. The app may need an extractor update."
    }

    private fun List<Image>.best(): String? = maxByOrNull { it.height }?.url

    private fun StreamInfoItem.toTrack(fallbackArtist: String = "") = Track.of(
        SourceType.YOUTUBE, url, name, uploaderName ?: fallbackArtist,
        duration.coerceAtLeast(0) * 1000, thumbnails.best(),
    )

    private fun InfoItem.toSearchItem(): SearchItem? = when (this) {
        is StreamInfoItem -> SearchItem.Song(toTrack())
        is ChannelInfoItem -> SearchItem.Channel(ChannelSummary(url, name, thumbnails.best(), subscriberCount))
        is PlaylistInfoItem -> SearchItem.Playlist(
            RemotePlaylistSummary(url, name, uploaderName.orEmpty(), thumbnails.best(), streamCount)
        )
        else -> null
    }
}
