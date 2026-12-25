package com.music.bitchord.playback

import android.os.SystemClock
import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.song
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.appleCardType
import com.music.bitchord.ui.radioSong
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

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

    /** How long a spoken request waits for the listener's own playlists once the search has answered. */
    private const val OWN_LISTS_MS = 700L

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

    /** A song the car still knows by its number while the app has started afresh since. */
    suspend fun song(handle: AppleSources.Handle, key: String): Song? {
        val (source, id) = SourceRegistry.parseTrackKey(key) ?: return null
        if (source != handle.configId) return null
        return AppleCatalogue.song(handle.baseUrl, id).getOrNull()?.song(source)
    }

    /**
     * "Play …": a playlist of the listener's own by that name, then what Apple
     * puts on top when that is an album or a playlist of that name, otherwise
     * the songs in Apple's order.
     */
    suspend fun spoken(handle: AppleSources.Handle, query: String): List<Song> = coroutineScope {
        val own = async { playlists(handle) }
        val answer = AppleSources.searchPage(handle, query).getOrNull()
        val mine = withTimeoutOrNull(OWN_LISTS_MS) { own.await() }.orEmpty().firstOrNull { sameName(it.title, query) }?.browseId
        own.cancel()
        mine?.let { songs(handle, it) }?.takeIf { it.isNotEmpty() }?.let { return@coroutineScope it }
        val found = answer?.rows.orEmpty().mapNotNull {
            when (it) {
                is SearchResult.Track -> it.song
                is SearchResult.TopTrack -> it.song
                else -> null
            }
        }
        collection(answer?.top.orEmpty(), found, query)?.let { songs(handle, it) }?.takeIf { it.isNotEmpty() } ?: found
    }

    /** The album or playlist that is meant by [query], unless a song has that name too. */
    fun collection(top: List<SearchResult>, songs: List<Song>, query: String): String? {
        val best = (top.firstOrNull() as? SearchResult.Browse)?.item ?: return null
        if (best.type != BrowseType.ALBUM && best.type != BrowseType.PLAYLIST) return null
        if (!sameName(best.title, query) || songs.take(5).any { sameName(it.title, query) }) return null
        return best.browseId
    }

    /** "Bollywood romance", "my Bollywood Romance playlist" and "Bollywood Romance!" are one name; so is "X" for "X (feat. Y)". */
    fun sameName(title: String, spoken: String): Boolean {
        fun plain(text: String) = text.lowercase(Locale.ROOT)
            .replace(Regex("\\s*[(\\[].*?[)\\]]"), "")
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()
        val said = plain(spoken)
        val name = plain(title)
        return name.isNotEmpty() && (said == name || said.removePrefix("my ").removeSuffix(" playlist") == name.removeSuffix(" playlist"))
    }
}
