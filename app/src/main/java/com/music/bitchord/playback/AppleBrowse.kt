package com.music.bitchord.playback

import android.os.SystemClock
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.song
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.appleCardType
import com.music.bitchord.ui.radioSong
import java.util.concurrent.ConcurrentHashMap

/**
 * What the car's screen, a watch and the voice assistant are offered when the
 * listener's music is Apple's: Apple's own Home, the listener's playlists and
 * favourites, what they heard last, and Apple's search. All of it used to come
 * from YouTube, so that a member without a YouTube account found "Sign in to
 * YouTube on your phone" there and nothing else.
 */
internal object AppleBrowse {
    private const val KEEP_MS = 60_000L
    private const val MOST_CARDS = 60

    private class Kept(val at: Long, val value: List<Any>)

    private val kept = ConcurrentHashMap<String, Kept>()

    /** A folder opened twice in a drive is not asked for twice; an empty answer is never kept. */
    private suspend inline fun <reified T : Any> kept(key: String, read: () -> List<T>): List<T> {
        kept[key]?.takeIf { SystemClock.elapsedRealtime() - it.at < KEEP_MS }?.let { return it.value.filterIsInstance<T>() }
        return read().also { if (it.isNotEmpty()) kept[key] = Kept(SystemClock.elapsedRealtime(), it) }
    }

    suspend fun handle(): AppleSources.Handle? = AppleSources.handle()

    /** The cards of Apple's Home that open or play here, in Apple's order. */
    suspend fun picks(handle: AppleSources.Handle): List<ShelfItem> = kept("picks:${handle.configId}") {
        cards(AppleSources.home(handle).getOrNull().orEmpty().flatMap { it.items })
    }

    /** Only what a car can do something with: an artist's page or a film has no list of songs to play. */
    fun cards(items: List<ShelfItem>): List<ShelfItem> = items
        .filter { it.videoId != null || it.stationId != null || it.browseId?.let(::appleCardType) != null }
        .distinctBy { it.videoId ?: it.stationId ?: it.browseId }
        .take(MOST_CARDS)

    suspend fun playlists(handle: AppleSources.Handle): List<ShelfItem> = kept("playlists:${handle.configId}") {
        AppleSources.libraryPlaylistPage(handle).getOrNull()?.items.orEmpty()
    }

    /** Apple's own "Favourite Songs", which every library has once something was starred. */
    suspend fun favourites(handle: AppleSources.Handle): List<Song> =
        playlists(handle).firstOrNull { it.isFavoritesPlaylist }?.browseId?.let { songs(handle, it) }.orEmpty()

    /** Kept on the phone, so it is there without a connection too. */
    suspend fun recent(): List<Song> = ListeningStats.recent().map { it.first }

    /** What stands behind a card: the songs of an album, a playlist, an artist or a station. */
    suspend fun songs(handle: AppleSources.Handle, browseId: String): List<Song> = kept("songs:$browseId") {
        val id = browseId.substringAfterLast(':')
        when {
            browseId.startsWith(AppleSources.STATION_PREFIX) -> AppleSources.stationTracks(handle, id).getOrNull()
            browseId.startsWith(AppleSources.LIB_ALBUM_PREFIX) -> AppleSources.libraryTracks(handle, "albums", id).getOrNull()
            // "p." is the library's own playlist, everything else is in the catalogue.
            id.startsWith("p.") -> AppleSources.libraryTracks(handle, "playlists", id).getOrNull()
            browseId.startsWith(AppleSources.ALBUM_PREFIX) -> AppleSources.catalogTracks(handle, "albums", id).getOrNull()
            browseId.startsWith(AppleSources.ARTIST_PREFIX) -> AppleSources.catalogTracks(handle, "artists", id).getOrNull()
            else -> AppleSources.catalogTracks(handle, "playlists", id).getOrNull()
        }.orEmpty().map { it.song(handle.configId) }
    }

    /** A live station or an episode plays by itself; a station made from a song is a list like any other. */
    fun playable(item: ShelfItem, handle: AppleSources.Handle): Song? = radioSong(item, handle.configId)

    /** The page behind [item] as the car asks for it again. */
    fun pageOf(item: ShelfItem): String? =
        item.stationId?.let { AppleSources.STATION_PREFIX + it } ?: item.browseId

    suspend fun search(handle: AppleSources.Handle, query: String): List<SearchResult> =
        AppleSources.search(handle, query).getOrNull().orEmpty()
}
