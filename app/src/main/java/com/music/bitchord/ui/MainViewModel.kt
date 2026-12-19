package com.music.bitchord.ui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.music.bitchord.R
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.auth.GoogleAccountSession
import com.music.bitchord.auth.YouTubeProfile
import com.music.bitchord.auth.profileId
import com.music.bitchord.auth.sessionId
import com.music.bitchord.data.AppAnnouncements
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.RatingTarget
import com.music.bitchord.data.presence.AndroidPresence
import com.music.bitchord.data.HomeFeedCache
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.isUnresolvedSpotify
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_ALBUM_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_ARTIST_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_CATEGORY_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.spotify.SpotifyPages
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyTrack
import com.music.bitchord.data.lyrics.EmbeddedLyrics
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.HomeProvider
import com.music.bitchord.data.settings.MusicProvider
import com.music.bitchord.data.apple.ApplePlaylistCollaboration
import com.music.bitchord.data.apple.AppleSocialProfile
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvShow
import com.music.bitchord.data.apple.song
import com.music.bitchord.data.apple.browseId as appleDestinationBrowseId
import com.music.bitchord.data.apple.pageShelf
import com.music.bitchord.data.apple.shelfItem
import com.music.bitchord.data.apple.station
import com.music.bitchord.data.model.RadioStation
import com.music.bitchord.data.spotify.SpotifyHomeSource
import com.music.bitchord.data.settings.withoutBlockedArtists
import com.music.bitchord.data.settings.withoutBlockedRecommendations
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.PlaybackTracker
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.auth.CapturedSession
import com.music.bitchord.auth.WebSessionMode
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.AccountChannel
import com.music.bitchord.data.model.AppleLibraryContent
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.EditorialHero
import com.music.bitchord.data.model.HomeHeader
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SHELF_PAGE_PREFIX
import com.music.bitchord.data.model.isQuickPicksShelfTitle
import com.music.bitchord.data.model.withQuickPicks
import com.music.bitchord.data.model.orderHomeShelves
import com.music.bitchord.data.model.isEndlessMix
import com.music.bitchord.data.model.withoutRepeatsOf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.songOrNull
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.audiobook.Audiobook
import com.music.bitchord.data.audiobook.AudiobookChapter
import com.music.bitchord.data.audiobook.LibriVox
import com.music.bitchord.data.podcast.ItunesPodcasts
import com.music.bitchord.data.podcast.ItunesShow
import com.music.bitchord.data.podcast.PodcastShelfCache
import com.music.bitchord.data.podcast.PodcastShelfCache.toHomeShelves
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SongMenu
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.settings.SearchHistory
import com.music.bitchord.download.Downloads
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.StreamChoice
import com.music.bitchord.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.music.bitchord.ui.screens.matchesSearch
import com.music.bitchord.data.flow.FlowStore
import com.music.bitchord.data.liked.LikedCache
import com.music.bitchord.data.flow.FlowConfig
import com.music.bitchord.data.flow.FlowMood
import com.music.bitchord.data.flow.FlowRules
import com.music.bitchord.data.flow.FlowStatus
import com.music.bitchord.data.flow.FlowEngine
import com.music.bitchord.data.stats.ArtistFacts
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */

/**
 * Where the Search tab looks.
 *
 * Three catalogues, three sets of answers. The order is the order the
 * segmented control draws them in, and it is read by `ordinal` there.
 */
enum class SearchSource {
    /** YouTube Music's own search. */
    YOUTUBE,

    /** Spotify's own catalogue, read through the web player's backend. */
    SPOTIFY,

    /** Apple Music's own catalogue, read through an installed manifest. */
    APPLE,

    /** The Local Music folder on this device. */
    LIBRARY,
    ;

    companion object {
        /**
         * The sources in the order they are offered.
         *
         * The catalogue the source axis points at comes first — it is the one
         * the listener asked for — and the device's own library comes last,
         * because it is not a catalogue at all but the one answer that needs
         * no network and no account.
         *
         * The order is not the enum's order: a segmented control that always
         * drew YouTube first would put the chosen catalogue second, which is
         * the one place it could not be.
         */
        private val catalogueOrder = listOf(APPLE, SPOTIFY, YOUTUBE)

        /**
         * Apple is offered only while the Providers section points the Source
         * axis at Apple; otherwise the app never searches Apple at all.
         */
        private fun catalogues(): List<SearchSource> =
            if (AppSettings.appleSourceSelected) catalogueOrder else catalogueOrder - APPLE

        /** [selected] itself when it may be searched now, else the first allowed catalogue. */
        fun allowed(selected: SearchSource): SearchSource = when {
            selected == LIBRARY || selected in catalogues() -> selected
            AppSettings.providerAxes.value.source == MusicProvider.SPOTIFY -> SPOTIFY
            else -> YOUTUBE
        }

        fun ordered(selected: SearchSource): List<SearchSource> {
            val current = allowed(selected)
            if (current == LIBRARY) return catalogues() + LIBRARY
            return listOf(current) + catalogues().filter { it != current } + LIBRARY
        }

        /** Fixed navigation cycle; unlike the selector, it never reorders under a tap. */
        fun next(selected: SearchSource): SearchSource {
            val cycle = catalogues() + LIBRARY
            return cycle[(cycle.indexOf(allowed(selected)) + 1) % cycle.size]
        }
    }
}

/** How long YouTube's library and account wait at startup while Apple is the source. */
private const val YOUTUBE_SIDE_LOADS_DELAY_MS = 4_000L

/** The result of saving or resetting one playlist cover. */
data class AppleCoverUpdate(
    val playlistId: String,
    val ok: Boolean,
    val message: String,
    val url: String = "",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val authStore = AuthStore(app)

    private val _signedIn = MutableStateFlow(authStore.isSignedIn)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _home = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val home: StateFlow<UiState<List<HomeShelf>>> = _home.asStateFlow()

    /**
     * Every shelf the feed has brought, hidden ones included.
     *
     * The published feed leaves out the shelves the listener has hidden, so
     * this is what the shelf editor lists: a hidden shelf stays in the list,
     * marked as hidden, so it can be let back onto the page.
     */
    private val _homeShelfTitles = MutableStateFlow<List<String>>(emptyList())
    val homeShelfTitles: StateFlow<List<String>> = _homeShelfTitles.asStateFlow()

    /**
     * The feed as it came, in the feed's own order.
     *
     * The published feed is the ordered, filtered one. This is what the
     * order is applied to, so a change to the order — a shelf moved to the
     * top, a shelf hidden — can be carried out on the feed itself instead
     * of being painted over the top of it.
     */
    private val _homeRaw = MutableStateFlow<List<HomeShelf>>(emptyList())

    /**
     * What the page says above its shelves: a greeting, a grid of shortcuts,
     * and the chips it can be narrowed by.
     *
     * Null for a provider whose home is nothing but shelves — YouTube's has
     * never had a header, and this is not a change to it. Spotify's home has
     * all three, because Spotify's own does.
     */
    private val _homeHeader = MutableStateFlow<HomeHeader?>(null)
    val homeHeader: StateFlow<HomeHeader?> = _homeHeader.asStateFlow()

    /**
     * The chip the Spotify home is narrowed by.
     *
     * Kept here rather than in the screen, because the chip is part of the
     * *request*: Spotify's feed is asked for again with the chip in force,
     * and the answer replaces the page rather than filtering it.
     */
    private val homeFacet = MutableStateFlow("")

    /**
     * The quick-picks row's own songs, kept whether the row is on the page
     * or not.
     *
     * The page behind the arrow is the whole set. Hiding the row on Home is
     * a statement about the page, not about the set — so the songs live
     * here, where hiding cannot reach them.
     */
    private val _homeQuickPicksItems = MutableStateFlow<List<ShelfItem>>(emptyList())
    val homeQuickPicksItems: StateFlow<List<ShelfItem>> = _homeQuickPicksItems.asStateFlow()

    /**
     * Token for the next page of Home shelves; null once there's nothing
     * more. Declared here rather than by [loadMoreHome] because [init] calls
     * [loadHome] synchronously up to its first suspension point — a property
     * declared after [init] would still be null when that runs.
     */
    private var homeContinuation: String? = null

    /** Titles already on screen, so a later page can't repeat a shelf. */
    private val homeSeenTitles = mutableSetOf<String>()

    private val _homeLoadingMore = MutableStateFlow(false)

    /**
     * Requests still filling out the first Play page. The core feed and each
     * supplement browse run in parallel and publish as they land, so the list
     * goes Success while several shelves are still on the wire — counted here
     * so the feed can say more is coming instead of just ending mid-load.
     */
    private val _homePendingShelves = MutableStateFlow(0)

    /**
     * Last launch's page, drawn while this launch's is on the wire.
     *
     * Null once the fresh feed has replaced it, or when there was none to
     * draw. [publishHome] draws this in place of [_homeRaw] while it is set,
     * so the fresh shelves gather behind it and replace it in one swap rather
     * than one shelf at a time. See [HomeFeedCache].
     *
     * Declared here, ahead of [init], for the same reason as
     * [homeContinuation].
     */
    private var homeCachedRaw: List<HomeShelf>? = null

    /**
     * The Library tab's last page, kept for two minutes.
     *
     * Opening the tab twice in a row used to fan out the same five browses
     * again; a short cache keeps the page instant while a pull-to-refresh or a
     * mutation still forces a fresh read.
     */
    private data class LibraryCacheEntry(
        val owner: String,
        val page: LibraryPage,
        val storedAt: Long,
    )

    private var libraryCache: LibraryCacheEntry? = null

    /**
     * Whether the page on screen is [homeCachedRaw]. The page's own
     * loading placeholders are held back while it is: the cached page
     * already has its Recents and its tail, and a skeleton drawn over real
     * shelves would be a second page arriving.
     */
    private val _homeShowingCached = MutableStateFlow(false)

    /** True whenever shelves are still due at the end of the feed, from either source. */
    val homeLoadingMore: StateFlow<Boolean> =
        combine(_homeLoadingMore, _homePendingShelves, _homeShowingCached) { paging, pending, cached ->
            !cached && (paging || pending > 0)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _homeRecentlyPlayedLoading = MutableStateFlow(false)
    val homeRecentlyPlayedLoading: StateFlow<Boolean> =
        combine(_homeRecentlyPlayedLoading, _homeShowingCached) { loading, cached -> loading && !cached }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val homeLoadGeneration = AtomicLong(0L)

    private val _explore = MutableStateFlow<UiState<List<MoodGenreSection>>>(UiState.Loading)
    val explore: StateFlow<UiState<List<MoodGenreSection>>> = _explore.asStateFlow()

    /**
     * Apple's own library — its playlists, albums and songs — for the Library
     * page under Apple's look.
     *
     * Apple's library is the listener's own: their playlists, their albums,
     * their songs. Under Apple's look the page shows Apple's library and
     * nothing else, because a page that mixed YouTube's library into
     * Apple's is not Apple's page and not YouTube's either.
     */
    private val _appleLibrary = MutableStateFlow<UiState<AppleLibraryContent>>(UiState.Loading)
    val appleLibrary: StateFlow<UiState<AppleLibraryContent>> = _appleLibrary.asStateFlow()

    /**
     * The Apple library collections this addon actually publishes. The
     * reference hides a category the account cannot serve; the old shell
     * always showed the same four and left the rest unreachable.
     */
    private val _appleLibraryCollections = MutableStateFlow(
        setOf("playlists", "artists", "albums", "songs"),
    )
    val appleLibraryCollections: StateFlow<Set<String>> = _appleLibraryCollections.asStateFlow()

    private val appleLibraryGeneration = AtomicLong(0L)
    private var appleLibraryJob: Job? = null

    /** Loads the landing page once; repeated visibility callbacks share in-flight work. */
    fun loadAppleLibrary() {
        if (appleLibraryJob?.isActive == true) return
        val generation = appleLibraryGeneration.incrementAndGet()
        appleLibraryJob = viewModelScope.launch {
            try {
                readAppleLibrary(generation)
            } finally {
                if (appleLibraryGeneration.get() == generation) appleLibraryJob = null
            }
        }
    }

    /** A pull-to-refresh awaits Apple itself rather than a fire-and-forget loader. */
    private suspend fun refreshAppleLibrary() {
        appleLibraryJob?.takeIf { it.isActive }?.let {
            it.join()
            return
        }
        val generation = appleLibraryGeneration.incrementAndGet()
        appleLibraryJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        try {
            readAppleLibrary(generation, refresh = true)
        } finally {
            if (appleLibraryGeneration.get() == generation) appleLibraryJob = null
        }
    }

    /**
     * Every song of the Apple library, for a category page's Play and Shuffle.
     * Albums plays them album by album, as Apple's Albums Play does; anything
     * else in the library's own order. Nothing is handed over when the
     * library can't be read.
     */
    fun appleLibrarySongs(collection: String, onReady: (List<Song>) -> Unit) {
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            val rows = com.music.bitchord.data.apple.AppleSources.libraryAll(handle, "songs")
                .getOrNull().orEmpty()
            val songs = rows.filter { it.title.isNotBlank() }.map { it.song(handle.configId) }
            val ordered = if (collection == "albums") {
                songs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.albumName.orEmpty() })
            } else {
                songs
            }
            if (ordered.isNotEmpty()) onReady(ordered)
        }
    }

    private suspend fun readAppleLibrary(generation: Long, refresh: Boolean = false) {
        // Apple queries at most 66 albums and 66 containers for Recently Added.
        // Both real lists are merged by Apple's timestamps; none is cut to an
        // arbitrary eight-card preview and no Songs request is needed here.
        var retained = (_appleLibrary.value as? UiState.Success)?.data
        if (retained == null) _appleLibrary.value = UiState.Loading
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (generation != appleLibraryGeneration.get()) return
        if (handle == null) {
            if (retained == null) {
                _appleLibrary.value = UiState.Error(
                    text(R.string.provider_apple_addon_needed),
                )
            }
            return
        }
        _appleLibraryCollections.value = handle.manifest.library?.collections.orEmpty()
            .map { it.trim().lowercase() }
            .filter { it in APPLE_LIBRARY_COLLECTIONS || it in APPLE_OPTIONAL_LIBRARY_COLLECTIONS }
            .ifEmpty { setOf("playlists", "artists", "albums", "songs") }
            .toSet()
        if (retained == null) {
            // The pages as last read draw at once; the network answer below
            // replaces them when it lands.
            com.music.bitchord.data.apple.AppleSources.keptLibraryFirstPages(handle, 66)
                ?.let { (keptPlaylists, keptAlbums) ->
                    if (generation == appleLibraryGeneration.get() &&
                        (keptPlaylists.isNotEmpty() || keptAlbums.isNotEmpty()) &&
                        _appleLibrary.value !is UiState.Success
                    ) {
                        val kept = AppleLibraryContent(
                            recentlyAdded = com.music.bitchord.data.apple.appleRecentlyAdded(
                                keptPlaylists,
                                keptAlbums,
                            ),
                        )
                        _appleLibrary.value = UiState.Success(kept)
                        // A failed refresh keeps these, as it keeps any page.
                        retained = kept
                    }
                }
        }
        val (playlistsResult, albumsResult) = coroutineScope {
            val playlists = async {
                com.music.bitchord.data.apple.AppleSources.libraryPlaylistPage(handle, limit = 66, refresh = refresh)
            }
            val albums = async {
                com.music.bitchord.data.apple.AppleSources.libraryAlbumPage(handle, limit = 66, refresh = refresh)
            }
            playlists.await() to albums.await()
        }
        if (generation != appleLibraryGeneration.get()) return
        if (playlistsResult.isSuccess) {
            viewModelScope.launch(Dispatchers.IO) {
                com.music.bitchord.data.apple.AppleSources.keepLibraryLists(handle)
            }
        }
        val playlists = playlistsResult.getOrNull()?.items.orEmpty()
        val albums = albumsResult.getOrNull()?.items.orEmpty()
        val failure = playlistsResult.exceptionOrNull() ?: albumsResult.exceptionOrNull()
        when {
            playlistsResult.isSuccess && albumsResult.isSuccess -> {
                _appleLibrary.value = UiState.Success(
                    AppleLibraryContent(
                        recentlyAdded = com.music.bitchord.data.apple.appleRecentlyAdded(
                            playlists,
                            albums,
                        ),
                    ),
                )
            }
            retained != null -> Unit // A failed refresh never erases the last valid page.
            playlists.isNotEmpty() || albums.isNotEmpty() -> {
                // A partial first reading is useful, but never call it an empty library.
                _appleLibrary.value = UiState.Success(
                    AppleLibraryContent(
                        recentlyAdded = com.music.bitchord.data.apple.appleRecentlyAdded(
                            playlists,
                            albums,
                        ),
                    ),
                )
            }
            else -> _appleLibrary.value = UiState.Error(
                failure?.friendly() ?: text(R.string.something_went_wrong),
            )
        }
    }

    /**
     * Apple's own playlists, for the "add to playlist" sheet.
     *
     * The listener's own playlists, as the picker shows them. Under the Apple
     * source axis the picker lists these and writes to these — a playlist
     * belonging to another service would be a dead end for an Apple row.
     */
    private val _applePlaylists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val applePlaylists: StateFlow<List<UserPlaylist>> = _applePlaylists.asStateFlow()

    private val _applePlaylistsLoading = MutableStateFlow(false)
    val applePlaylistsLoading: StateFlow<Boolean> = _applePlaylistsLoading.asStateFlow()

    private fun isAppleRow(song: Song, configId: String): Boolean =
        com.music.bitchord.data.sources.SourceRegistry.parseTrackKey(song.videoId)?.first == configId

    /** Reads Apple's playlists for the picker. */
    fun loadApplePlaylists() {
        if (_applePlaylistsLoading.value) return
        _applePlaylistsLoading.value = true
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            val rows = if (handle == null) {
                emptyList()
            } else {
                com.music.bitchord.data.apple.AppleSources.library(handle, "playlists")
                    .getOrDefault(emptyList())
                    .map { item ->
                        UserPlaylist(
                            playlistId = item.id,
                            title = item.title,
                            subtitle = item.artist.ifBlank { item.album },
                            thumbnailUrl = item.artworkURL,
                        )
                    }
            }
            _applePlaylists.value = rows
            _applePlaylistsLoading.value = false
        }
    }

    /**
     * Files songs in one Apple Music playlist.
     *
     * Only the songs that are Apple's own rows can be filed: an Apple
     * playlist holds Apple catalogue ids, and a row from another catalogue
     * has none. The callback says how many went in and how many could not,
     * the same way the other path does.
     */
    fun addSongsToApplePlaylist(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (added: Int, failed: Int) -> Unit,
    ) {
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                onResult(0, songs.size)
                return@launch
            }
            val ids = songs.mapNotNull { song ->
                val parsed = com.music.bitchord.data.sources.SourceRegistry.parseTrackKey(song.videoId)
                if (parsed != null && parsed.first == handle.configId) parsed.second else null
            }
            // What Apple has no id for is kept in the playlist on this phone.
            val unmatched = songs.filterNot { isAppleRow(it, handle.configId) }
            // Each ticked playlist is filed separately: Apple files one
            // playlist at a time, and a row goes into every playlist that
            // was ticked.
            var added = 0
            var failed = 0
            for (playlist in playlists) {
                com.music.bitchord.data.spotify.KeptPlaylistSongs.add(playlist.playlistId, unmatched)
                added += unmatched.size
                if (ids.isEmpty()) continue
                val written = com.music.bitchord.data.apple.AppleCatalogue
                    .addToPlaylist(handle.baseUrl, playlist.playlistId, ids)
                    .isSuccess
                if (written) added += ids.size else failed += ids.size
            }
            if (playlists.isEmpty()) {
                onResult(0, songs.size)
            } else {
                onResult(added, failed)
            }
        }
    }

    /**
     * Creates a playlist of the listener's own and files the rows in it.
     *
     * Apple's own playlists, made the way Apple's own app makes them: the
     * playlist is created first and the tracks go into it afterwards, so the
     * listener sees one playlist at the end rather than a new empty one and a
     * second step.
     */
    fun createApplePlaylist(
        title: String,
        songs: List<Song>,
        onResult: (added: Int, failed: Int) -> Unit,
    ) {
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                onResult(0, songs.size)
                return@launch
            }
            val created = com.music.bitchord.data.apple.AppleCatalogue
                .createPlaylist(handle.baseUrl, title)
                .getOrNull()
            val playlistId = created?.id
            if (created?.ok != true || playlistId.isNullOrBlank()) {
                onResult(0, songs.size)
                return@launch
            }
            val ids = songs.mapNotNull { song ->
                val parsed = com.music.bitchord.data.sources.SourceRegistry.parseTrackKey(song.videoId)
                if (parsed != null && parsed.first == handle.configId) parsed.second else null
            }
            val unmatched = songs.filterNot { isAppleRow(it, handle.configId) }
            com.music.bitchord.data.spotify.KeptPlaylistSongs.add(playlistId, unmatched)
            var added = unmatched.size
            if (ids.isNotEmpty()) {
                val written = com.music.bitchord.data.apple.AppleCatalogue
                    .addToPlaylist(handle.baseUrl, playlistId, ids)
                    .isSuccess
                if (written) added += ids.size
            }
            // The list the picker shows is the listener's own, and it has
            // just changed: it is read again, or the new playlist is missing
            // from the list it was made in.
            loadApplePlaylists()
            onResult(added, songs.size - added)
        }
    }

    /**
     * Apple's own stations, for the Radio page under Apple's look.
     * Apple's radio is its stations: the live ones Apple's player holds
     * under Widevine, and the seeded ones it builds from an artist, a genre
     * or a song. No Flow and no "search a station" — neither is Apple's, and
     * a page that offers them is not Apple's page.
     */
    private val _appleRadio =
        MutableStateFlow<UiState<List<com.music.bitchord.data.model.AppleEditorialElement>>>(UiState.Loading)
    val appleRadio: StateFlow<UiState<List<com.music.bitchord.data.model.AppleEditorialElement>>> =
        _appleRadio.asStateFlow()

    /** Apple's Top Charts page. */
    private val _appleCharts = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val appleCharts: StateFlow<UiState<List<Song>>> = _appleCharts.asStateFlow()

    fun openAppleCharts(genre: String = "") {
        val id = if (genre.isBlank()) "apple:charts" else "apple:charts:$genre"
        if (_detailStack.value.lastOrNull()?.browseId == id) return
        _detailStack.value += DetailPage(
            browseId = id,
            title = "Top Charts",
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Loading,
            type = BrowseType.OTHER,
            requestId = applePageRequests.incrementAndGet(),
            appleCatalogue = true,
        )
        loadAppleGenres()
        loadAppleCharts(genre)
    }

    /**
     * [live]: the open charts page's live re-read (see refreshOpenApplePageLive):
     * straight from Apple, no spinner, and published only if the charts moved.
     */
    fun loadAppleCharts(genre: String, live: Boolean = false): Boolean {
        val id = if (genre.isBlank()) "apple:charts" else "apple:charts:$genre"
        val liveKey = if (live) "charts:$id" else null
        if (liveKey != null && !claimApplePageLive(liveKey)) return false
        if (!live) _appleCharts.value = UiState.Loading
        viewModelScope.launch {
          try {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleCharts.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            fun draw(charts: Result<com.music.bitchord.data.apple.AppleChartsResponse>) = charts.fold(
                onSuccess = { page ->
                    val songs = page.songs.map { it.song(handle.configId) }
                    val sections = buildList {
                        val albums = page.albums.mapNotNull { it.shelfItem(handle.configId) }
                        if (albums.isNotEmpty()) add(HomeShelf("Top Albums", albums, subtitle = ""))
                        val playlists = page.playlists.mapNotNull { it.shelfItem(handle.configId) }
                        if (playlists.isNotEmpty()) add(HomeShelf("Top Playlists", playlists, subtitle = ""))
                        val videos = page.musicVideos.mapNotNull { it.shelfItem(handle.configId) }
                        if (videos.isNotEmpty()) add(HomeShelf("Top Music Videos", videos, subtitle = ""))
                    }
                    if (live) {
                        val open = _detailStack.value.lastOrNull { it.browseId == id } ?: return@fold
                        val shownSongs = (open.songs as? UiState.Success)?.data?.map { it.videoId }
                        val sameSongs = shownSongs == songs.map { it.videoId }
                        val sameSections = open.sections.map { shelf -> shelf.title to shelf.items.map { it.browseId } } ==
                            sections.map { shelf -> shelf.title to shelf.items.map { it.browseId } }
                        if (songs.isEmpty() || sameSongs && sameSections) return@fold
                    }
                    _appleCharts.value = if (songs.isEmpty()) {
                        UiState.Error("No chart rows")
                    } else {
                        UiState.Success(songs)
                    }
                    setApplePage(
                        browseId = id,
                        songs = _appleCharts.value,
                        sections = sections,
                    )
                },
                onFailure = { failure ->
                    _appleCharts.value = UiState.Error(failure.friendly())
                    setApplePage(browseId = id, songs = _appleCharts.value)
                },
            )
            // The charts as they were last read, at once.
            val kept = if (live) null else com.music.bitchord.data.apple.AppleSources
                .keptCharts(handle, genre, limit = CHART_ROWS)?.takeIf { it.songs.isNotEmpty() }
            if (kept != null) draw(Result.success(kept))
            val charts = com.music.bitchord.data.apple.AppleSources.charts(
                handle = handle,
                genre = genre,
                limit = CHART_ROWS,
                refresh = live,
            )
            if ((live || kept != null) && charts.isFailure) return@launch
            // Another genre's charts were opened meanwhile.
            if (kept != null && _detailStack.value.lastOrNull()?.browseId != id) return@launch
            draw(charts)
          } finally {
            if (liveKey != null) releaseApplePageLive(liveKey)
          }
        }
        return true
    }

    /** Apple's charts are 200 deep. */
    private val CHART_ROWS = 200

    /** Apple's music video preview, opened as a full-screen player. */
    private val _appleMusicVideo = MutableStateFlow<UiState<com.music.bitchord.data.apple.AppleMusicVideo>?>(null)
    val appleMusicVideo: StateFlow<UiState<com.music.bitchord.data.apple.AppleMusicVideo>?> =
        _appleMusicVideo.asStateFlow()

    fun loadAppleMusicVideo(videoId: String) {
        // One video at a time: a film or trailer in the bar would come back on top.
        _appleTvPlayback.value = null
        _appleMusicVideo.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleMusicVideo.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            // The stream alongside the details rather than after them; the
            // player picks it up when it opens (see MusicVideoStreamAhead).
            com.music.bitchord.ui.components.MusicVideoStreamAhead.start(videoId) {
                com.music.bitchord.data.apple.AppleCatalogue.musicVideoPlayback(handle.baseUrl, videoId)
            }
            _appleMusicVideo.value = com.music.bitchord.data.apple.AppleSources
                .musicVideo(handle, videoId)
                .fold(
                    onSuccess = { video ->
                        if (video.previewURL.isNullOrBlank() && video.hlsURL.isNullOrBlank()) {
                            UiState.Error("Apple published no preview stream for this music video")
                        } else {
                            UiState.Success(video)
                        }
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    fun dismissAppleMusicVideo() {
        _appleMusicVideo.value = null
    }

    /**
     * One Apple TV show, opened as its episode list.
     *
     * The show page is a dialog rather than a [DetailPage]: its rows are
     * videos, not recordings, and tapping one starts an HLS playback session
     * instead of queueing audio.
     */
    private val _appleTvShow = MutableStateFlow<UiState<AppleTvShow>?>(null)
    val appleTvShow: StateFlow<UiState<AppleTvShow>?> = _appleTvShow.asStateFlow()

    fun loadAppleTvShow(showId: String) {
        _appleTvShow.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleTvShow.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            val kept = com.music.bitchord.data.apple.AppleCatalogue.keptTvShow(handle.baseUrl, showId)
            if (_appleTvShow.value == null) return@launch // closed meanwhile
            if (kept != null) _appleTvShow.value = UiState.Success(kept)
            val fresh = com.music.bitchord.data.apple.AppleSources.tvShow(handle, showId)
            val open = _appleTvShow.value ?: return@launch
            // Another series was opened over this one.
            if (kept != null && (open as? UiState.Success)?.data !== kept) return@launch
            if (kept != null && fresh.isFailure) return@launch
            _appleTvShow.value = fresh.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            )
        }
    }

    fun dismissAppleTvShow() {
        _appleTvShow.value = null
    }

    /**
     * Apple TV+'s own catalogue page.
     *
     * The rows come from tv.apple.com's server-rendered shelves. Tapping a
     * show opens the existing episode dialog; tapping a movie opens the
     * existing movie sheet, so this page needs no second playback path.
     */
    private val _appleTvPlusHome =
        MutableStateFlow<UiState<AppleTvPlusPage>>(UiState.Loading)
    val appleTvPlusHome: StateFlow<UiState<AppleTvPlusPage>> =
        _appleTvPlusHome.asStateFlow()

    private val _appleTvPlusResults =
        MutableStateFlow<UiState<AppleTvPlusPage>>(UiState.Success(AppleTvPlusPage()))
    val appleTvPlusResults: StateFlow<UiState<AppleTvPlusPage>> =
        _appleTvPlusResults.asStateFlow()

    private val _appleTvPlusQuery = MutableStateFlow("")
    val appleTvPlusQuery: StateFlow<String> = _appleTvPlusQuery.asStateFlow()
    private var appleTvPlusSearchJob: Job? = null

    fun openAppleTvPlus() {
        val browseId = "apple:tvplus"
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        // A fresh visit starts at the home, at the top; returning from a
        // title opened inside it keeps the place (AppleTvPlusScreen).
        com.music.bitchord.ui.screens.resetAppleTvPlusMemory()
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = "Apple TV+",
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Success(emptyList()),
            type = BrowseType.OTHER,
            requestId = applePageRequests.incrementAndGet(),
            appleCatalogue = true,
        )
        _appleTvPlusQuery.value = ""
        _appleTvPlusResults.value = UiState.Success(AppleTvPlusPage())
        if (_appleTvPlusHome.value !is UiState.Success) loadAppleTvPlusHome()
    }

    fun loadAppleTvPlusHome(refresh: Boolean = false) {
        if (!refresh && _appleTvPlusHome.value is UiState.Success) return
        _appleTvPlusHome.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleTvPlusHome.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            val kept = if (refresh) null else com.music.bitchord.data.apple.AppleCatalogue
                .keptTvPlus(handle.baseUrl, "browse")?.takeIf { it.shelves.isNotEmpty() }
            if (kept != null) _appleTvPlusHome.value = UiState.Success(kept)
            val fresh = com.music.bitchord.data.apple.AppleSources.tvPlusHome(handle)
            if (kept != null && fresh.isFailure) return@launch
            _appleTvPlusHome.value = fresh.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            )
        }
    }

    /** Debounced Apple TV+ search; a blank term returns to the home shelves. */
    fun setAppleTvPlusQuery(value: String) {
        _appleTvPlusQuery.value = value
        appleTvPlusSearchJob?.cancel()
        val term = value.trim()
        if (term.isEmpty()) {
            _appleTvPlusResults.value = UiState.Success(AppleTvPlusPage())
            return
        }
        appleTvPlusSearchJob = viewModelScope.launch {
            delay(350)
            _appleTvPlusResults.value = UiState.Loading
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleTvPlusResults.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _appleTvPlusResults.value = com.music.bitchord.data.apple.AppleSources
                .tvPlusSearch(handle, term)
                .fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    /** Library > Apple TV+'s search over every film, series and documentary. */
    private val _tvCatalogueQuery = MutableStateFlow("")
    val tvCatalogueQuery: StateFlow<String> = _tvCatalogueQuery.asStateFlow()
    private val _tvCatalogueResults = MutableStateFlow<UiState<AppleTvPlusPage>>(UiState.Success(AppleTvPlusPage()))
    val tvCatalogueResults: StateFlow<UiState<AppleTvPlusPage>> = _tvCatalogueResults.asStateFlow()
    private var tvCatalogueSearchJob: kotlinx.coroutines.Job? = null

    fun setTvCatalogueQuery(value: String) {
        _tvCatalogueQuery.value = value
        tvCatalogueSearchJob?.cancel()
        val term = value.trim()
        if (term.isEmpty()) {
            _tvCatalogueResults.value = UiState.Success(AppleTvPlusPage())
            return
        }
        tvCatalogueSearchJob = viewModelScope.launch {
            delay(200)
            if (_tvCatalogueResults.value !is UiState.Success ||
                (_tvCatalogueResults.value as UiState.Success).data.shelves.isEmpty()
            ) {
                _tvCatalogueResults.value = UiState.Loading
            }
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _tvCatalogueResults.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            val answer = com.music.bitchord.data.apple.AppleSources.tvCatalogueSearch(handle, term)
            if (_tvCatalogueQuery.value.trim() != term) return@launch
            _tvCatalogueResults.value = answer.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            )
        }
    }

    fun retryTvCatalogueSearch() {
        val term = _tvCatalogueQuery.value
        _tvCatalogueQuery.value = ""
        setTvCatalogueQuery(term)
    }

    fun retryAppleTvPlus() {
        loadAppleTvPlusHome(refresh = true)
        val term = _appleTvPlusQuery.value
        if (term.isNotBlank()) {
            _appleTvPlusQuery.value = ""
            setAppleTvPlusQuery(term)
        }
    }

    /** The signed-in account's Apple Music social profile, for People. */
    private val _appleSocialProfile =
        MutableStateFlow<UiState<com.music.bitchord.data.apple.AppleSocialProfileEnvelope>>(UiState.Loading)
    val appleSocialProfile:
        StateFlow<UiState<com.music.bitchord.data.apple.AppleSocialProfileEnvelope>> =
        _appleSocialProfile.asStateFlow()

    /** Apple Music people search results, newest query wins. */
    private val _applePeopleResults =
        MutableStateFlow<UiState<List<com.music.bitchord.data.apple.AppleSocialProfile>>>(
            UiState.Success(emptyList()),
        )
    val applePeopleResults:
        StateFlow<UiState<List<com.music.bitchord.data.apple.AppleSocialProfile>>> =
        _applePeopleResults.asStateFlow()

    private val _applePeopleQuery = MutableStateFlow("")
    val applePeopleQuery: StateFlow<String> = _applePeopleQuery.asStateFlow()
    private var applePeopleSearchJob: Job? = null

    /** Opens the separate People screen and reads the account's own profile. */
    fun openApplePeople() {
        val browseId = "apple:people"
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = "People",
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Success(emptyList()),
            type = BrowseType.OTHER,
            requestId = applePageRequests.incrementAndGet(),
            appleCatalogue = true,
        )
        _applePeopleQuery.value = ""
        _applePeopleResults.value = UiState.Success(emptyList())
        loadAppleSocialProfile()
    }

    fun loadAppleSocialProfile() {
        _appleSocialProfile.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleSocialProfile.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _appleSocialProfile.value = com.music.bitchord.data.apple.AppleSources
                .socialProfile(handle)
                .fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    /** Debounced Apple Music profile search; a blank term clears the list. */
    fun setApplePeopleQuery(value: String) {
        _applePeopleQuery.value = value
        applePeopleSearchJob?.cancel()
        val term = value.trim()
        if (term.isEmpty()) {
            _applePeopleResults.value = UiState.Success(emptyList())
            return
        }
        applePeopleSearchJob = viewModelScope.launch {
            delay(300)
            _applePeopleResults.value = UiState.Loading
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _applePeopleResults.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _applePeopleResults.value = com.music.bitchord.data.apple.AppleSources
                .socialSearch(handle, term)
                .fold(
                    onSuccess = { envelope ->
                        if (envelope.profiles.isEmpty()) {
                            UiState.Success(emptyList())
                        } else {
                            UiState.Success(envelope.profiles)
                        }
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    fun retryApplePeople() {
        loadAppleSocialProfile()
        val term = _applePeopleQuery.value
        if (term.isNotBlank()) {
            _applePeopleQuery.value = ""
            setApplePeopleQuery(term)
        }
    }

    /**
     * One Apple Music person, opened inside the app.
     *
     * The addon returns the read-only profile plus the signed follower/following
     * and shared-playlist graph. The follow/unfollow mutation is not exposed.
     */
    private val _applePersonProfile =
        MutableStateFlow<UiState<AppleSocialProfile>?>(null)
    val applePersonProfile: StateFlow<UiState<AppleSocialProfile>?> =
        _applePersonProfile.asStateFlow()
    private var applePersonProfileJob: Job? = null

    fun loadApplePersonProfile(identifier: String) {
        val trimmed = identifier.trim()
        if (trimmed.isEmpty()) return
        applePersonProfileJob?.cancel()
        _applePersonProfile.value = UiState.Loading
        applePersonProfileJob = viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _applePersonProfile.value =
                    UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _applePersonProfile.value = com.music.bitchord.data.apple.AppleSources
                .socialPublicProfile(handle, trimmed)
                .fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    fun dismissApplePersonProfile() {
        applePersonProfileJob?.cancel()
        _applePersonProfile.value = null
    }

    /** A playable Apple TV episode or movie, opened over the show list. */
    private val _appleTvPlayback = MutableStateFlow<UiState<AppleTvPlayback>?>(null)
    val appleTvPlayback: StateFlow<UiState<AppleTvPlayback>?> =
        _appleTvPlayback.asStateFlow()

    private var lastTvRequest: Triple<String, String, Int>? = null

    /**
     * Opened at the best version this phone can play and be licensed for:
     * Dolby Vision / HDR10 / 4K / Atmos where the decoders, the screen and
     * L1 Widevine allow (see [com.music.bitchord.data.apple.VideoCapabilities]).
     * [step] counts down on licence refusals; see [retryAppleTvPlaybackInSd].
     */
    fun loadAppleTvPlayback(
        kind: String,
        contentId: String,
        step: Int = 0,
        format: String? = null,
        startPositionMs: Long = 0L,
    ) {
        lastTvRequest = Triple(kind, contentId, step)
        val caps = com.music.bitchord.data.apple.VideoCapabilities
        // Apple Music's music films are clear HLS (numeric ids); TV+ is Widevine.
        val protected = !contentId.all(Char::isDigit)
        val (maxHeight, wanted) = when (step) {
            0 -> caps.maxHeight(protected) to caps.caps
            1 -> minOf(1080, caps.maxHeight(protected)) to ""
            else -> 540 to ""
        }
        _appleMusicVideo.value = null
        _appleTvPlayback.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleTvPlayback.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _appleTvPlayback.value = com.music.bitchord.data.apple.AppleSources
                .tvPlayback(handle, kind, contentId, maxHeight, wanted, format.takeIf { step == 0 })
                .map { it.copy(startPositionMs = startPositionMs) }
                .fold(
                    onSuccess = { playback ->
                        // A clear HLS title — Apple Music's music movies and
                        // concerts — has no license endpoint at all; only a
                        // DRM stream needs one.
                        val playable = playback.manifestURL.isNotBlank() &&
                            (playback.drm == "none" || playback.licenseURL.isNotBlank())
                        if (playable) {
                            UiState.Success(playback)
                        } else {
                            UiState.Error("Apple published no playable stream for this title")
                        }
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
        }
    }

    fun dismissAppleTvPlayback() {
        _appleTvPlayback.value = null
    }

    /**
     * The HD licence was refused (Apple's policy for this phone or output is
     * stricter than its Widevine level suggests): the same title again at
     * 540p. Returns false when there is nothing lower to fall back to.
     */
    /** The viewer picked another picture format in the player: same title, same moment. */
    fun switchAppleTvFormat(format: String, positionMs: Long) {
        val (kind, id, _) = lastTvRequest ?: return
        loadAppleTvPlayback(kind, id, step = 0, format = format, startPositionMs = positionMs)
    }

    fun retryAppleTvPlaybackInSd(): Boolean {
        val (kind, id, step) = lastTvRequest ?: return false
        if (step >= 2) return false
        // 4K/HDR/Atmos refused: plain HD; HD refused too: 540p.
        loadAppleTvPlayback(kind, id, step + 1)
        return true
    }

    /**
     * Apple Music playlist collaboration, as the sheet sees it.
     *
     * Kept apart from [UiState] because enabling is a second request over the
     * same screen: a failed enable has to leave the status the sheet is already
     * showing in place, with the error beside it, rather than replacing both
     * with a blank error page.
     */
    private val _appleCollaboration = MutableStateFlow<AppleCollaborationUi?>(null)
    val appleCollaboration: StateFlow<AppleCollaborationUi?> = _appleCollaboration.asStateFlow()

    /** Opens the collaboration sheet and reads its current state. */
    fun openAppleCollaboration(playlistId: String) {
        if (playlistId.isBlank()) return
        _appleCollaboration.value = AppleCollaborationUi(playlistId, checking = true)
        loadAppleCollaboration(playlistId)
    }

    /** Re-reads after the account owner has changed something in Apple Music. */
    fun checkAppleCollaboration() {
        val current = _appleCollaboration.value ?: return
        loadAppleCollaboration(current.playlistId)
    }

    private fun loadAppleCollaboration(playlistId: String) {
        _appleCollaboration.update { current ->
            if (current?.playlistId == playlistId) {
                current.copy(checking = true, error = null)
            } else {
                AppleCollaborationUi(playlistId, checking = true)
            }
        }
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                updateAppleCollaboration(playlistId) {
                    it.copy(
                        checking = false,
                        error = text(R.string.provider_apple_addon_needed),
                    )
                }
                return@launch
            }
            com.music.bitchord.data.apple.AppleSources
                .playlistCollaboration(handle, playlistId)
                .fold(
                    onSuccess = { status ->
                        updateAppleCollaboration(playlistId) {
                            it.copy(status = status, checking = false, error = null)
                        }
                    },
                    onFailure = { failure ->
                        updateAppleCollaboration(playlistId) {
                            it.copy(checking = false, error = failure.friendly())
                        }
                    },
                )
        }
    }

    /** Turns collaboration on, with Apple's open-invitation choice. */
    fun enableAppleCollaboration(openInvitation: Boolean) {
        val current = _appleCollaboration.value ?: return
        val playlistId = current.playlistId
        if (playlistId.isBlank() || current.enabling) return
        _appleCollaboration.value = current.copy(enabling = true, error = null)
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                updateAppleCollaboration(playlistId) {
                    it.copy(
                        enabling = false,
                        error = text(R.string.provider_apple_addon_needed),
                    )
                }
                return@launch
            }
            com.music.bitchord.data.apple.AppleSources
                .enableCollaboration(handle, playlistId, openInvitation)
                .fold(
                    onSuccess = { status ->
                        val replacementId = status.playlist.id
                            .takeIf { it.isNotBlank() && it != playlistId }
                        if (replacementId != null) {
                            val oldBrowseId =
                                com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + playlistId
                            val newBrowseId =
                                com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + replacementId
                            val requestId = applePageRequests.incrementAndGet()
                            _detailStack.value = _detailStack.value.map { page ->
                                if (page.browseId == oldBrowseId) {
                                    page.copy(
                                        browseId = newBrowseId,
                                        songs = UiState.Loading,
                                        requestId = requestId,
                                    )
                                } else {
                                    page
                                }
                            }
                            viewModelScope.launch {
                                reloadAppleLibraryPlaylist(newBrowseId, replacementId)
                            }
                        }
                        updateAppleCollaboration(playlistId) {
                            it.copy(
                                status = status,
                                enabling = false,
                                error = null,
                                playlistId = status.playlist.id.ifBlank { playlistId },
                            )
                        }
                    },
                    onFailure = { failure ->
                        updateAppleCollaboration(playlistId) {
                            it.copy(enabling = false, error = failure.friendly())
                        }
                    },
                )
        }
    }

    fun dismissAppleCollaboration() {
        _appleCollaboration.value = null
    }

    private fun updateAppleCollaboration(
        playlistId: String,
        transform: (AppleCollaborationUi) -> AppleCollaborationUi,
    ) {
        _appleCollaboration.update { current ->
            if (current?.playlistId == playlistId) transform(current) else current
        }
    }

    /** Apple's role-by-role credits for the sheet opened from a track menu. */
    private val _appleCredits = MutableStateFlow<UiState<com.music.bitchord.data.apple.AppleCreditsResponse>>(UiState.Loading)
    val appleCredits: StateFlow<UiState<com.music.bitchord.data.apple.AppleCreditsResponse>> =
        _appleCredits.asStateFlow()

    fun loadAppleCredits(songId: String) {
        _appleCredits.value = UiState.Loading
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleCredits.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                return@launch
            }
            _appleCredits.value = com.music.bitchord.data.apple.AppleSources.credits(handle, songId).fold(
                onSuccess = { credits ->
                    if (credits.sections.isEmpty()) {
                        UiState.Error("No credits published for this recording")
                    } else {
                        UiState.Success(credits)
                    }
                },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            )
        }
    }

    /** Apple's continuous live stations and the broadcasters it resells. */
    private val _appleLiveStations =
        MutableStateFlow<List<com.music.bitchord.data.model.RadioStation>>(emptyList())
    val appleLiveStations: StateFlow<List<com.music.bitchord.data.model.RadioStation>> =
        _appleLiveStations.asStateFlow()

    /**
     * The stations other broadcasters run, for the Radio page under Apple's
     * look.
     *
     * Apple's own page keeps them in a row of their own, under the name of
     * whoever runs them.
     */
    /**
     * Apple's own Radio page, as its sections of stations and playlists.
     */
    private val _appleRadioShelves =
        MutableStateFlow<UiState<List<com.music.bitchord.data.model.AppleRadioShelf>>>(UiState.Loading)
    val appleRadioShelves: StateFlow<UiState<List<com.music.bitchord.data.model.AppleRadioShelf>>> =
        _appleRadioShelves.asStateFlow()

    /** The sections of Apple's Radio page, or none when they are not in yet. */
    val appleRadioShelvesList: List<com.music.bitchord.data.model.AppleRadioShelf>
        get() = (_appleRadioShelves.value as? UiState.Success)?.data.orEmpty()

    /** Reads Radio's ordered grouping; legacy shelves are only a fallback. */
    fun loadAppleRadio() {
        viewModelScope.launch { fetchAppleRadio(refresh = false) }
    }

    /**
     * Live tabs (user, 2026-12-13: "instant updates as soon as Apple updates
     * anything"). While New or Radio is on screen the page is read again
     * straight from Apple (refresh=1 skips the addon's own copy) every
     * [LIVE_TAB_REFRESH_MS], and whatever changed replaces what is shown.
     * The page stays on screen while it is read; an unchanged page is equal
     * to the shown one and redraws nothing.
     */
    suspend fun refreshAppleBrowseLive(): Boolean = viewModelScope.async {
        // The ordinary first load may be under way (New is read ahead behind
        // Home). The live read used to be dropped then, and counted as done.
        _appleBrowseRefreshing.first { !it }
        _appleBrowseRefreshing.value = true
        try {
            fetchAppleBrowse(refresh = true)
        } finally {
            _appleBrowseRefreshing.value = false
        }
    }.await()

    private var appleRadioLiveRunning = false
    private var appleRadioLiveLanded = false
    private var appleHomeLiveRunning = false

    /** The Home load a live read has already answered: its own, older answer is not drawn over it. */
    private var appleHomeLiveGeneration = -1L

    /**
     * The pages currently being re-read live, by page key. A page's own
     * in-flight read never blocks another page's read; the same page is
     * claimed only once.
     */
    private val applePageLiveRunning = mutableSetOf<String>()

    private fun claimApplePageLive(key: String): Boolean =
        synchronized(applePageLiveRunning) { applePageLiveRunning.add(key) }

    private fun releaseApplePageLive(key: String) {
        synchronized(applePageLiveRunning) { applePageLiveRunning.remove(key) }
    }

    /** An open room, grouping or chart, live: only changed rows are published. */
    private fun refreshOpenAppleRoomLive(
        browseId: String,
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
    ): Boolean {
        val open = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return true
        if (open.editorialElements == null) return true
        if (!claimApplePageLive(browseId)) return false
        viewModelScope.launch {
            try {
                val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
                val content = com.music.bitchord.data.apple.AppleSources
                    .editorialDestination(handle, destination, refresh = true).getOrNull() ?: return@launch
                if (content.elements.isEmpty() && content.concertHub == null) return@launch
                val current = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return@launch
                val nextTitle = content.title.ifBlank { current.title }
                val nextDescription = content.description.takeIf { it.isNotBlank() } ?: current.description
                val nextHero = content.heroArtworkUrl?.takeIf { it.isNotBlank() } ?: current.heroArtworkUrl
                val nextHeroEditorial = if (!content.heroArtworkUrl.isNullOrBlank()) {
                    content.heroIsEditorial
                } else {
                    current.heroIsEditorial
                }
                if (content.elements == current.editorialElements &&
                    content.concertHub == current.concertHub &&
                    nextTitle == current.title &&
                    nextDescription == current.description &&
                    nextHero == current.heroArtworkUrl &&
                    nextHeroEditorial == current.heroIsEditorial
                ) return@launch
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId != browseId) it
                    else it.copy(
                        title = nextTitle,
                        editorialElements = content.elements,
                        concertHub = content.concertHub,
                        description = nextDescription,
                        heroArtworkUrl = nextHero,
                        heroIsEditorial = nextHeroEditorial,
                    )
                }
            } finally {
                releaseApplePageLive(browseId)
            }
        }
        return true
    }

    /**
     * An open artist page (its top songs, read past the addon's copy) or one
     * of the listener's own albums and playlists (the library answer is never
     * more than 20 s old on the addon), live: only a changed track list is
     * published; the rest of the page stays as it is.
     */
    private fun refreshOpenAppleTracksLive(page: DetailPage): Boolean {
        val shown = (page.songs as? UiState.Success)?.data ?: return true
        val src = com.music.bitchord.data.apple.AppleSources
        val browseId = page.browseId
        if (!claimApplePageLive(browseId)) return false
        viewModelScope.launch {
            try {
                val handle = src.handle() ?: return@launch
                val rows = when {
                    browseId.startsWith(src.ARTIST_PREFIX) -> src.catalogDetail(
                        handle, "artists", browseId.removePrefix(src.ARTIST_PREFIX), refresh = true,
                    ).getOrNull()?.tracks
                    browseId.startsWith(src.LIB_ALBUM_PREFIX) -> src.libraryTracks(
                        handle, "albums", browseId.removePrefix(src.LIB_ALBUM_PREFIX),
                    ).getOrNull()
                    else -> src.libraryTracks(
                        handle, "playlists", browseId.removePrefix(src.PAGE_PREFIX),
                    ).getOrNull()
                } ?: return@launch
                if (rows.isEmpty()) return@launch
                val songs = rows.map { it.song(handle.configId) }
                if (songs.map { it.videoId } == shown.map { it.videoId }) return@launch
                if (_detailStack.value.none { it.browseId == browseId }) return@launch
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId != browseId) it else it.copy(songs = UiState.Success(songs))
                }
            } finally {
                releaseApplePageLive(browseId)
            }
        }
        return true
    }

    /**
     * Home, read live like New and Radio; only a changed page is published.
     * True when Apple's page arrived, false when it has to be asked for again.
     */
    suspend fun refreshAppleHomeLive(): Boolean {
        if (appleHomeLiveRunning || _home.value !is UiState.Success) return false
        val identity = listenerKey()
        val generation = homeLoadGeneration.get()
        appleHomeLiveRunning = true
        return viewModelScope.async {
            try {
                val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@async false
                val shelves = com.music.bitchord.data.apple.AppleSources.home(handle, refresh = true)
                    .getOrNull() ?: return@async false
                if (shelves.isEmpty() || !isCurrentHomeLoad(identity, generation)) return@async false
                appleHomeLiveGeneration = generation.toLong()
                if (shelves == _homeRaw.value) return@async true
                _homeRaw.value = shelves
                homeSeenTitles.clear()
                publishHome()
                keepHomeCache(identity, generation, homeCacheOwner(identity))
                true
            } finally {
                appleHomeLiveRunning = false
            }
        }.await()
    }

    fun refreshOpenApplePageLive(): Boolean {
        val stack = _detailStack.value
        var page = stack.lastOrNull() ?: return true
        // A shelf's "see all" grid is a copy of one shelf: the page under it
        // is what is re-read (a tab under it is kept live by its own loop),
        // and syncOpenShelfPages carries the shelf up.
        if (page.browseId.startsWith(SHELF_PAGE_PREFIX)) page = stack.getOrNull(stack.size - 2) ?: return true
        val src = com.music.bitchord.data.apple.AppleSources
        val browseId = page.browseId
        val destination = page.editorialDestination
        if (destination != null) {
            return refreshOpenAppleRoomLive(browseId, destination)
        }
        // The Top Charts page (and a genre's charts on it).
        if (browseId == "apple:charts" || browseId.startsWith("apple:charts:")) {
            return loadAppleCharts(browseId.removePrefix("apple:charts").removePrefix(":"), live = true)
        }
        // A genre's or a curator's page: its shelves and top cards.
        val genre = browseId.startsWith(src.GENRE_PREFIX)
        if (genre || browseId.startsWith(src.CURATOR_PREFIX)) {
            return refreshOpenAppleEditorialLive(page, genre)
        }
        if (!page.appleCatalogue) return true
        if (browseId.startsWith(src.ARTIST_PREFIX) || browseId.startsWith(src.LIB_ALBUM_PREFIX) ||
            browseId.startsWith(src.PAGE_PREFIX)
        ) {
            return refreshOpenAppleTracksLive(page)
        }
        val isAlbum = browseId.startsWith(src.ALBUM_PREFIX)
        val isPlaylist = browseId.startsWith(src.CPAGE_PREFIX)
        if (!isAlbum && !isPlaylist) return true
        val shown = (page.songs as? UiState.Success)?.data ?: return true
        if (!claimApplePageLive(browseId)) return false
        viewModelScope.launch {
            try {
                val handle = src.handle() ?: return@launch
                val kind = if (isAlbum) "albums" else "playlists"
                val id = browseId.removePrefix(if (isAlbum) src.ALBUM_PREFIX else src.CPAGE_PREFIX)
                val fresh = src.catalogDetail(handle, kind, id, refresh = true).getOrNull() ?: return@launch
                if (fresh.tracks.isEmpty()) return@launch
                val current = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return@launch
                val sameTracks = fresh.tracks.map { it.song(handle.configId).videoId } == shown.map { it.videoId }
                fun shelfSignature(shelves: List<HomeShelf>) = shelves.map { shelf ->
                    Triple(
                        shelf.title,
                        shelf.subtitle,
                        shelf.items.map {
                            listOf(it.title, it.subtitle, it.browseId, it.videoId, it.thumbnailUrl, it.externalUrl)
                        },
                    )
                }
                val freshSections = fresh.related.mapNotNull { it.pageShelf(handle.configId) }
                val sameShelves = shelfSignature(freshSections) == shelfSignature(current.sections)
                val meta = fresh.meta
                val sameMeta = meta == null || (
                    (meta.heroArtworkURL ?: current.heroArtworkUrl) == current.heroArtworkUrl &&
                        meta.heroIsEditorial == current.heroIsEditorial &&
                        (meta.pageBackgroundColor ?: current.pageBackgroundColor) == current.pageBackgroundColor &&
                        (meta.artworkBgColor ?: current.artworkBgColor) == current.artworkBgColor &&
                        (meta.motionArtworkURL ?: current.motionArtworkUrl) == current.motionArtworkUrl &&
                        (meta.motionTallURL ?: current.motionTallUrl) == current.motionTallUrl &&
                        (meta.motionPreviewURL ?: current.motionPreviewUrl) == current.motionPreviewUrl &&
                        (meta.motionTallPreviewURL ?: current.motionTallPreviewUrl) == current.motionTallPreviewUrl &&
                        (meta.description.ifBlank { meta.subtitle }.takeIf { it.isNotBlank() } ?: current.description)
                            == current.description &&
                        (meta.genre ?: current.genre) == current.genre &&
                        (meta.releaseDate ?: current.releaseDate) == current.releaseDate &&
                        (meta.copyright ?: current.copyright) == current.copyright &&
                        (meta.recordLabel ?: current.recordLabel) == current.recordLabel &&
                        (meta.trackCount ?: current.trackCount) == current.trackCount &&
                        (meta.durationMs ?: current.durationMs) == current.durationMs &&
                        (meta.curator ?: current.curator) == current.curator &&
                        (meta.curatorId?.takeIf { it.isNotBlank() }?.let { id ->
                            when (meta.curatorType) {
                                "apple-curators" -> src.GENRE_PREFIX + id
                                "curators" -> src.CURATOR_PREFIX + id
                                else -> null
                            }
                        } ?: current.curatorBrowseId) == current.curatorBrowseId &&
                        meta.lastModified.orEmpty().ifBlank { current.lastUpdated.orEmpty() } == current.lastUpdated.orEmpty() &&
                        meta.audioBadges.ifEmpty { current.qualityBadges } == current.qualityBadges &&
                        meta.digitalMaster == current.digitalMaster
                    )
                if (sameTracks && sameShelves && sameMeta) return@launch
                publishAppleCatalogueRow(browseId, isAlbum, handle, Result.success(fresh))
            } finally {
                releaseApplePageLive(browseId)
            }
        }
        return true
    }

    /**
     * Keeps every open "see all" grid in step with the shelf it was opened
     * from: the tab's live data (Home, New, Radio) or the page under it. The
     * grid is a copy of the shelf made when it opened, so it never moved
     * while the tab it came from did (2026-12-13, found testing "Sunburn
     * Festival's Here"). The source is the shelf with the same title that
     * shares the most items with the grid, so a same-named shelf elsewhere
     * can't take its place.
     */
    private fun startShelfPageSync() = viewModelScope.launch {
        combine(_home, _appleBrowse, _appleBrowseElements, _appleRadio, _detailStack) {
                home, browse, browseElements, radio, stack ->
            ShelfSources(home, browse, browseElements, radio, stack)
        }.collect { sources -> syncOpenShelfPages(sources) }
    }

    private class ShelfSources(
        val home: UiState<List<HomeShelf>>,
        val browse: UiState<List<HomeShelf>>,
        val browseElements: List<com.music.bitchord.data.model.AppleEditorialElement>,
        val radio: UiState<List<com.music.bitchord.data.model.AppleEditorialElement>>,
        val stack: List<DetailPage>,
    )

    private fun syncOpenShelfPages(sources: ShelfSources) {
        val stack = sources.stack
        if (stack.none { it.browseId.startsWith(SHELF_PAGE_PREFIX) }) return
        val tabShelves: List<Pair<String, List<ShelfItem>>> = buildList {
            (sources.home as? UiState.Success)?.data?.forEach { add(it.title to it.items) }
            (sources.browse as? UiState.Success)?.data?.forEach { add(it.title to it.items) }
            sources.browseElements.forEach { add(it.title to it.items) }
            (sources.radio as? UiState.Success)?.data?.forEach { add(it.title to it.items) }
        }
        fun ShelfItem.key(): String = browseId ?: (title + "|" + subtitle)
        var changed = false
        val next = stack.mapIndexed { index, page ->
            if (!page.browseId.startsWith(SHELF_PAGE_PREFIX)) return@mapIndexed page
            val shown = page.sections.firstOrNull() ?: return@mapIndexed page
            val candidates = if (index > 0) {
                stack[index - 1].sections.map { it.title to it.items }
            } else {
                tabShelves
            }
            val shownKeys = shown.items.map { it.key() }.toSet()
            val best = candidates
                .filter { (title, items) -> title == shown.title && items.isNotEmpty() }
                .maxByOrNull { (_, items) -> items.count { it.key() in shownKeys } }
                ?.second ?: return@mapIndexed page
            // The page holds Apple's whole list, the tab only its first 20.
            if (shown.roomId.isNotBlank() && best.size < shown.items.size) return@mapIndexed page
            val overlap = best.count { it.key() in shownKeys }
            if (overlap * 2 < minOf(shownKeys.size, best.size)) return@mapIndexed page
            if (best.map { it.key() to it.title } == shown.items.map { it.key() to it.title }) return@mapIndexed page
            changed = true
            page.copy(sections = listOf(shown.copy(items = best)))
        }
        if (changed) _detailStack.value = next
    }

    private fun refreshOpenAppleEditorialLive(page: DetailPage, genre: Boolean): Boolean {
        val src = com.music.bitchord.data.apple.AppleSources
        val browseId = page.browseId
        val curatorId = browseId.removePrefix(if (genre) src.GENRE_PREFIX else src.CURATOR_PREFIX)
        if (!claimApplePageLive(browseId)) return false
        viewModelScope.launch {
            try {
                val handle = src.handle() ?: return@launch
                val fresh = (
                    if (genre) src.genrePage(handle, curatorId, refresh = true)
                    else src.curatorPage(handle, curatorId, refresh = true)
                    ).getOrNull() ?: return@launch
                if (fresh.heroes.isEmpty() && fresh.shelves.isEmpty()) return@launch
                val current = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return@launch
                fun shelvesSignature(shelves: List<HomeShelf>) = shelves.map { shelf ->
                    Triple(shelf.title, shelf.subtitle, shelf.items.map { it.browseId to it.title })
                }
                val sameShelves = shelvesSignature(current.sections) == shelvesSignature(fresh.shelves)
                val sameHeroes = current.editorialHeroes == fresh.heroes
                val header = fresh.header
                val sameHeader = header == null || (
                    (header.heroArtworkURL ?: current.heroArtworkUrl) == current.heroArtworkUrl &&
                        header.name.ifBlank { current.title } == current.title &&
                        header.description.ifBlank { current.description.orEmpty() } == current.description.orEmpty() &&
                        (header.logoURL ?: current.curatorLogoUrl) == current.curatorLogoUrl &&
                        (header.logoBackgroundColor ?: current.curatorLogoColor) == current.curatorLogoColor
                    )
                if (sameShelves && sameHeroes && sameHeader) return@launch
                applyAppleEditorial(browseId, fresh)
            } finally {
                releaseApplePageLive(browseId)
            }
        }
        return true
    }

    suspend fun refreshAppleRadioLive(): Boolean {
        if (appleRadioLiveRunning) return false
        appleRadioLiveRunning = true
        return viewModelScope.async {
            try {
                fetchAppleRadio(refresh = true)
            } finally {
                appleRadioLiveRunning = false
            }
        }.await()
    }

    /** True when Apple's own page arrived. */
    private suspend fun fetchAppleRadio(refresh: Boolean): Boolean = kotlinx.coroutines.coroutineScope {
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (handle == null) {
            _appleRadio.value = UiState.Error(text(R.string.provider_apple_addon_needed))
            return@coroutineScope false
        }
        val sources = com.music.bitchord.data.apple.AppleSources
        // The page as it stood last time, at once, while the fresh one is read:
        // it used to be a spinner for as long as the network took, each launch.
        if (_appleRadio.value !is UiState.Success) {
            val kept = sources.keptRadioElements(handle)
            if (!kept.isNullOrEmpty() && _appleRadio.value !is UiState.Success) {
                _appleRadioShelves.value = UiState.Success(emptyList())
                _appleRadio.value = UiState.Success(kept)
            } else if (_appleRadio.value !is UiState.Success) {
                _appleRadio.value = UiState.Loading
            }
        }
        if (_appleLiveStations.value.isEmpty()) {
            val keptStations = sources.keptRadioStations(handle)
            if (keptStations.isNotEmpty() && _appleLiveStations.value.isEmpty()) {
                _appleLiveStations.value = keptStations
            }
        }
        // The page and its two station rows side by side, each drawn as it
        // lands. They were read one after another and the page waited for
        // all three.
        launch {
            val live = async { sources.liveStations(handle).getOrNull() }
            val international = async { sources.internationalStations(handle).getOrNull() }
            val liveRows = live.await()?.map { it.station() }
            val internationalRows = international.await()
            if (liveRows != null || internationalRows != null) {
                _appleLiveStations.value = (liveRows.orEmpty() + internationalRows.orEmpty()).distinctBy { it.id }
            }
        }
        val editorial = sources.radioElements(handle, refresh)
        editorial.onSuccess { elements ->
            if (elements.isNotEmpty()) {
                // An ordinary read that lands after a live one is older.
                if (refresh) appleRadioLiveLanded = true else if (appleRadioLiveLanded) return@coroutineScope true
                _appleRadioShelves.value = UiState.Success(emptyList())
                _appleRadio.value = UiState.Success(elements)
                return@coroutineScope true
            }
        }
        // A failed refresh leaves the page that is up (kept or earlier) in place.
        if (_appleRadio.value is UiState.Success && editorial.isFailure) return@coroutineScope false
        sources.radioShelves(handle)
            .onSuccess { shelves ->
                if (shelves.isNotEmpty()) {
                    _appleRadioShelves.value = UiState.Success(shelves)
                    _appleRadio.value = UiState.Success(emptyList())
                    return@coroutineScope true
                }
                _appleRadio.value = UiState.Error(
                    editorial.exceptionOrNull()?.friendly() ?: text(R.string.apple_radio_empty),
                )
            }
            .onFailure { failure ->
                if (_appleRadio.value !is UiState.Success) {
                    _appleRadio.value = UiState.Error(failure.friendly())
                }
            }
        false
    }

    /**
     * Apple's browse page — the New tab.
     *
     * Apple's own groups, read from Apple's catalogue: a page of the
     * catalogue rather than a page of the listener's history, which is what
     * makes it Apple's browse and not a second Home.
     */
    /**
     * Whether a row is one Apple's own catalogue holds.
     *
     * The rule the "only Apple Music" switch is made of: a row that came
     * from Apple's catalogue is kept, and a row from anywhere else is not.
     */
    fun isAppleRow(song: Song): Boolean {
        // "Only Apple Music tracks" keeps other services' rows out; the
        // listener's own files (device library, downloads) are not another
        // service's, and play from the file.
        if (!song.localUri.isNullOrBlank() ||
            com.music.bitchord.download.Downloads.verifiedSavedUri(song.videoId) != null
        ) return true
        val parsed = com.music.bitchord.data.sources.SourceRegistry.parseTrackKey(song.videoId)
        if (parsed == null) return false
        return com.music.bitchord.data.apple.AppleManifestLocator.isAppleConfigCached(parsed.first) == true
    }

    /**
     * Keeps only the rows Apple's catalogue holds, when the listener asked
     * for that.
     *
     * The switch says what the app is allowed to play, so it is applied to
     * the list before it is queued rather than to each row as it plays: a
     * row that is not in Apple's catalogue is not offered at all.
     */
    fun keepOnlyAppleRows(songs: List<Song>): List<Song> {
        // The rule belongs to Apple's look: with the look off, the app is
        // Auris's again and it plays what it has always played.
        if (!AppSettings.appleCatalogueOnly) return songs
        // Empty when none of them is Apple's: the caller says so instead of
        // playing them (returning the whole list here made the rule a no-op
        // for exactly the lists it exists for).
        return songs.filter { isAppleRow(it) }
    }

    private val _appleGenres =
        MutableStateFlow<List<com.music.bitchord.data.apple.AppleGenre>>(emptyList())
    val appleGenres: StateFlow<List<com.music.bitchord.data.apple.AppleGenre>> =
        _appleGenres.asStateFlow()

    private var appleGenresRequested = false
    private var appleGenresLoadedAt = 0L
    private val appleGenresMaxAgeMs = 30L * 60 * 1000

    /**
     * Genres are read the first time the search page is opened: a listener
     * who never searches should not pay for the request. The wall is re-read
     * after half an hour, so a row Apple adds or retires does not stay stale
     * for the life of a long-running process.
     */
    fun ensureAppleGenresLoaded() {
        val now = System.currentTimeMillis()
        // An empty list means the earlier try failed or found no addon; ask
        // again rather than serving nothing for the rest of the session.
        if (appleGenresRequested && _appleGenres.value.isNotEmpty() &&
            now - appleGenresLoadedAt < appleGenresMaxAgeMs
        ) return
        appleGenresRequested = true
        loadAppleGenres()
    }

    private val _appleGenresSettled = MutableStateFlow(false)

    /**
     * True once Apple's wall has an answer, or has failed to get one. The
     * app's own tiles (Movies, TV Shows...) wait for it, so the wall does not
     * open on them alone and then have Apple's genres pushed in above them.
     */
    val appleGenresSettled: StateFlow<Boolean> = _appleGenresSettled.asStateFlow()

    /** Apple's search-page genres. An older addon leaves the wall empty. */
    fun loadAppleGenres() {
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                _appleGenresSettled.value = true
                return@launch
            }
            // The wall as it was last read, at once; the fresh one replaces it.
            if (_appleGenres.value.isEmpty()) {
                com.music.bitchord.data.apple.AppleSources.keptGenres(handle)
                    ?.takeIf { it.isNotEmpty() && _appleGenres.value.isEmpty() }
                    ?.let {
                        _appleGenres.value = it
                        _appleGenresSettled.value = true
                    }
            }
            com.music.bitchord.data.apple.AppleSources.genres(handle)
                .onSuccess {
                    _appleGenres.value = it
                    appleGenresLoadedAt = System.currentTimeMillis()
                    readPagesAhead(
                        handle,
                        genres = it.filter { tile -> tile.kind == "curator" }.map { tile -> tile.id },
                        destinations = it.mapNotNull { tile ->
                            (com.music.bitchord.data.apple.parseAppleLinkTarget(tile.url)
                                as? com.music.bitchord.data.apple.AppleLinkTarget.Destination)
                                ?.destination
                        },
                    )
                }
            _appleGenresSettled.value = true
        }
    }

    private val _appleBrowse = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val appleBrowse: StateFlow<UiState<List<HomeShelf>>> = _appleBrowse.asStateFlow()

    private val _appleBrowseElements =
        MutableStateFlow<List<com.music.bitchord.data.model.AppleEditorialElement>>(emptyList())
    val appleBrowseElements: StateFlow<List<com.music.bitchord.data.model.AppleEditorialElement>> =
        _appleBrowseElements.asStateFlow()

    private val _appleBrowseRefreshing = MutableStateFlow(false)
    val appleBrowseRefreshing: StateFlow<Boolean> = _appleBrowseRefreshing.asStateFlow()

    /** Reads New's ordered editorial page, retaining content during refresh. */
    fun loadAppleBrowse(refresh: Boolean = false) {
        if (_appleBrowseRefreshing.value) return
        _appleBrowseRefreshing.value = true
        viewModelScope.launch {
            try {
                fetchAppleBrowse(refresh)
            } finally {
                _appleBrowseRefreshing.value = false
            }
        }
    }

    /** True when Apple's page arrived. */
    private suspend fun fetchAppleBrowse(refresh: Boolean): Boolean {
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (handle == null) {
            _appleBrowse.value = UiState.Error(text(R.string.provider_apple_addon_needed))
            return false
        }
        // Last time's page first, as Radio's; the fresh one replaces it.
        if (_appleBrowse.value !is UiState.Success) {
            val kept = com.music.bitchord.data.apple.AppleSources.keptBrowseContent(handle)
            if (kept != null && (kept.shelves.isNotEmpty() || kept.elements.isNotEmpty()) &&
                _appleBrowse.value !is UiState.Success
            ) {
                _appleBrowseElements.value = kept.elements
                _appleBrowse.value = UiState.Success(kept.shelves)
            } else if (_appleBrowse.value !is UiState.Success) {
                _appleBrowse.value = UiState.Loading
            }
        }
        return com.music.bitchord.data.apple.AppleSources.browseContent(handle, refresh)
            .onSuccess { content ->
                readLinkedPagesAhead(handle, content.elements)
                CoversAhead.rows(getApplication(), content.elements.map { it.items })
                _appleBrowseElements.value = content.elements
                _appleBrowse.value = if (content.shelves.isEmpty() && content.elements.isEmpty()) {
                    UiState.Error(text(R.string.apple_browse_empty))
                } else {
                    UiState.Success(content.shelves)
                }
            }
            .onFailure { failure ->
                if (_appleBrowse.value !is UiState.Success) {
                    _appleBrowse.value = UiState.Error(failure.friendly())
                }
            }
            .isSuccess
    }

    /**
     * Loads Apple's browse page once, the first time the tab becomes visible.
     *
     * A later failure is left to the page's own Retry, the same rule the
     * radio page follows: a network page nobody opened should not be on the
     * wire before it is asked for.
     */
    fun ensureAppleBrowseLoaded() {
        // Read again on a later visit once the copy is a few minutes old.
        // Read once per process, the tab kept the page it first got for as
        // long as One UI kept the app alive — days — while Apple's own New
        // had moved on (new hero, new Best New Songs).
        val now = android.os.SystemClock.elapsedRealtime()
        if (appleBrowseRequestedAt != 0L && now - appleBrowseRequestedAt < APPLE_BROWSE_REREAD_MS) return
        appleBrowseRequestedAt = now
        loadAppleBrowse()
    }

    private var appleBrowseRequestedAt = 0L

    /**
     * The songs of one Apple station — what plays after the seed.
     *
     * Null for a station with no queue of its own, which is what a live
     * station is: its audio is a continuous stream rather than a list.
     */
    suspend fun appleStationSongs(stationId: String): List<Song>? {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return null
        val items = com.music.bitchord.data.apple.AppleSources.stationTracks(handle, stationId)
            .getOrNull()
            .orEmpty()
        if (items.isEmpty()) return null
        return items.map { it.song(handle.configId) }
    }

    /**
     * One live Apple station, as a row this app can play.
     *
     * A live station plays here rather than in Apple's own app: the addon
     * publishes the stream and the license endpoint, the device does the
     * Widevine handshake, and nothing is handed to a browser. Null when the
     * station cannot be played — which is a failure the caller has to say
     * out loud, not a reason to open anything else.
     */
    suspend fun appleLiveStationSong(station: RadioStation): Song? {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return null
        val live = com.music.bitchord.data.apple.AppleCatalogue
            .liveStream(handle.baseUrl, station.id)
            .getOrNull() ?: return null
        if (live.streamURL.isBlank()) return null
        return live.song(handle, station)
    }

    /**
     * The podcast shows the account follows.
     *
     * A show is its own kind of thing — something you subscribe to, with
     * episodes under it — so it lives in a feed of its own rather than in
     * the playlist or album shelves.
     */
    private val _podcasts = MutableStateFlow<UiState<List<ShelfItem>>>(UiState.Loading)
    val podcasts: StateFlow<UiState<List<ShelfItem>>> = _podcasts.asStateFlow()

    /**
     * Discoverable podcast shelves for the podcasts page: a "Recommended"
     * shelf plus one per browse category, sourced from the Apple Podcasts
     * catalogue (iTunes Search API). Empty until the first fetch lands.
     */
    private val _podcastSections = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val podcastSections: StateFlow<UiState<List<HomeShelf>>> = _podcastSections.asStateFlow()

    /** collectionId -> show, so a tapped recommendation can open its feed. */
    private val itunesShows = ConcurrentHashMap<String, ItunesShow>()
    fun itunesShow(collectionId: String): ItunesShow? = itunesShows[collectionId]

    /** Episodes of the currently open Apple-catalogue podcast. */
    private val _itunesEpisodes = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val itunesEpisodes: StateFlow<UiState<List<Song>>> = _itunesEpisodes.asStateFlow()
    private var openItunesCollectionId: String? = null

    /** Opens an Apple-catalogue podcast and loads its episodes from the RSS feed. */
    fun openItunesPodcast(collectionId: String) {
        openItunesCollectionId = collectionId
        _itunesEpisodes.value = UiState.Loading
        viewModelScope.launch {
            // Saved shows (Continue/Liked) must open even when the search
            // cache is cold: rebuild from what we persisted, else look the
            // show up on Apple's directory by id.
            val show = itunesShows[collectionId]
                ?: com.music.bitchord.data.settings.PodcastLibrary.showInfo(collectionId)
                ?: runCatching { ItunesPodcasts.lookup(collectionId) }.getOrNull()
                ?: run {
                    _itunesEpisodes.value = UiState.Error("Show not found")
                    return@launch
                }
            itunesShows[collectionId] = show
            val result = runCatching { ItunesPodcasts.episodes(show) }
            if (result.isFailure) {
                _itunesEpisodes.value = UiState.Error(result.exceptionOrNull()!!.friendly())
                return@launch
            }
            // The whole feed, newest-first. A podcast's back catalogue is the
            // reason somebody opens it, so nothing is held back behind a
            // "load more" — see ItunesPodcasts.episodes.
            _itunesEpisodes.value = UiState.Success(result.getOrThrow())
        }
    }

    fun reloadItunesEpisodes() {
        openItunesCollectionId?.let { openItunesPodcast(it) }
    }

    // --- the user's own podcast shelves (Continue / Liked / Episodes for later) ---
    private val _podcastShelfVersion = MutableStateFlow(0)
    private fun refreshPodcastShelves() { _podcastShelfVersion.value++ }

    fun toggleLikedShow(collectionId: String, name: String, artist: String, artwork: String?, feedUrl: String? = null) {
        com.music.bitchord.data.settings.PodcastLibrary.toggleLikedShow(collectionId, name, artist, artwork, feedUrl)
        refreshPodcastShelves()
    }
    fun isLikedShow(collectionId: String): Boolean =
        com.music.bitchord.data.settings.PodcastLibrary.isLikedShow(collectionId)
    fun toggleEpisodeLater(song: Song) {
        com.music.bitchord.data.settings.PodcastLibrary.toggleEpisodeLater(song)
        refreshPodcastShelves()
    }
    fun isEpisodeLater(url: String): Boolean =
        com.music.bitchord.data.settings.PodcastLibrary.isEpisodeLater(url)
    /** Take an episode out of "Episodes for later" without toggling it back in. */
    fun removeLaterEpisode(url: String) {
        com.music.bitchord.data.settings.PodcastLibrary.removeLaterEpisode(url)
        refreshPodcastShelves()
    }
    fun toggleEpisodeLiked(song: Song) {
        com.music.bitchord.data.settings.PodcastLibrary.toggleEpisodeLiked(song)
        refreshPodcastShelves()
    }
    fun isEpisodeLiked(url: String): Boolean =
        com.music.bitchord.data.settings.PodcastLibrary.isEpisodeLiked(url)
    /** Take an episode out of "Continue listening". */
    fun removeRecentEpisode(url: String) {
        com.music.bitchord.data.settings.PodcastLibrary.removeRecentEpisode(url)
        refreshPodcastShelves()
    }
    /**
     * The episodes of one show the listener has played, most recent first.
     *
     * These are what a smart download takes: what has been heard already, and
     * the few episodes published since.
     */
    fun playedEpisodes(collectionId: String): List<Song> =
        com.music.bitchord.data.settings.PodcastLibrary.recentEpisodes()
            .filter { it.optString("collectionId") == collectionId }
            .map { o ->
                Song(
                    videoId = o.optString("url"),
                    title = o.optString("title"),
                    artist = o.optString("show"),
                    thumbnailUrl = o.optString("artwork").takeIf { it.isNotBlank() },
                )
            }

    /** Whether an episode is on the "Continue listening" shelf. */
    fun isEpisodeInContinueListening(url: String): Boolean =
        com.music.bitchord.data.settings.PodcastLibrary.recentEpisodes()
            .any { it.optString("url") == url }

    /**
     * The last episode listened to in one show — the anchor of a smart
     * download, and the episode a "Continue listening" shelf is built on.
     */
    fun lastListenedEpisode(collectionId: String): Song? =
        com.music.bitchord.data.settings.PodcastLibrary.lastListenedEpisode(collectionId)?.let { o ->
            Song(
                videoId = o.optString("url"),
                title = o.optString("title"),
                artist = o.optString("show"),
                thumbnailUrl = o.optString("artwork").takeIf { it.isNotBlank() },
            )
        }
    fun recordRecentShow(collectionId: String, name: String, artwork: String?, feedUrl: String? = null) {
        com.music.bitchord.data.settings.PodcastLibrary.recordRecentShow(collectionId, name, artwork, feedUrl)
        refreshPodcastShelves()
    }
    fun recordRecentEpisode(collectionId: String, showName: String, artwork: String?, feedUrl: String?, song: Song) {
        com.music.bitchord.data.settings.PodcastLibrary.recordRecentEpisode(collectionId, showName, artwork, feedUrl, song)
        refreshPodcastShelves()
    }

    private fun showItem(o: org.json.JSONObject) = ShelfItem(
        title = o.optString("name"),
        subtitle = "",
        thumbnailUrl = o.optString("artwork").takeIf { it.isNotBlank() },
        videoId = null,
        browseId = "itunes:" + o.optString("collectionId"),
    )

    val podcastContinueShelf: StateFlow<HomeShelf?> = _podcastShelfVersion.map {
        // "Continue listening": the exact last-played episodes, each resuming
        // at its saved second (MediaProgress) when tapped.
        val eps = com.music.bitchord.data.settings.PodcastLibrary.recentEpisodes()
        if (eps.isEmpty()) null else HomeShelf("Continue listening", eps.map { o ->
            ShelfItem(
                title = o.optString("title"),
                subtitle = o.optString("show"),
                thumbnailUrl = o.optString("artwork").takeIf { it.isNotBlank() },
                videoId = o.optString("url"),
                browseId = null,
            )
        })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The last listened podcast episodes, newest first.
     *
     * The whole set, not the shelf's handful: the shelf is what fits on a
     * screen and this is what the arrow behind it opens.
     */
    val continueListeningEpisodes: StateFlow<List<Song>> = _podcastShelfVersion.map {
        com.music.bitchord.data.settings.PodcastLibrary.recentEpisodes().map { o ->
            Song(
                videoId = o.optString("url"),
                title = o.optString("title"),
                artist = o.optString("show"),
                thumbnailUrl = o.optString("artwork").takeIf { it.isNotBlank() },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val podcastLikedShelf: StateFlow<HomeShelf?> = _podcastShelfVersion.map {
        val shows = com.music.bitchord.data.settings.PodcastLibrary.likedShows()
        if (shows.isEmpty()) null else HomeShelf("Liked podcasts", shows.map { showItem(it) })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val podcastLaterShelf: StateFlow<HomeShelf?> = _podcastShelfVersion.map {
        val eps = com.music.bitchord.data.settings.PodcastLibrary.laterEpisodes()
        if (eps.isEmpty()) null else HomeShelf("Episodes for later", eps.map {
            ShelfItem(title = it.title, subtitle = it.artist, thumbnailUrl = it.thumbnailUrl,
                videoId = it.videoId, browseId = null)
        })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Live iTunes podcast search for the podcasts page's own search bar. */
    private val _itunesSearchQuery = MutableStateFlow("")
    val itunesSearchQuery: StateFlow<String> = _itunesSearchQuery.asStateFlow()
    private val _itunesSearchResults = MutableStateFlow<UiState<List<ShelfItem>>>(UiState.Success(emptyList()))
    val itunesSearchResults: StateFlow<UiState<List<ShelfItem>>> = _itunesSearchResults.asStateFlow()
    private var itunesSearchJob: Job? = null

    fun setItunesSearchQuery(query: String) {
        _itunesSearchQuery.value = query
        itunesSearchJob?.cancel()
        if (query.isBlank()) {
            _itunesSearchResults.value = UiState.Success(emptyList())
            return
        }
        itunesSearchJob = viewModelScope.launch {
            delay(350)
            _itunesSearchResults.value = UiState.Loading
            val state = runCatching { ItunesPodcasts.search(query, limit = 50) }.fold(
                onSuccess = { shows ->
                    shows.forEach { itunesShows[it.collectionId] = it }
                    UiState.Success(shows.map { it.toShelfItem() })
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
            _itunesSearchResults.value = state
        }
    }

    /**
     * The books, from LibriVox.
     *
     * A public-domain library of recordings: no key, no account, no cookie —
     * which is why it can be read on a phone that has never signed in to
     * anything.
     */
    private val _audiobooks = MutableStateFlow<UiState<List<Audiobook>>>(UiState.Loading)
    val audiobooks: StateFlow<UiState<List<Audiobook>>> = _audiobooks.asStateFlow()

    /** The chapters of the book that is open. */
    private val _audiobookChapters = MutableStateFlow<UiState<List<AudiobookChapter>>>(UiState.Loading)
    val audiobookChapters: StateFlow<UiState<List<AudiobookChapter>>> = _audiobookChapters.asStateFlow()

    private val _selectedMoodGenre = MutableStateFlow<MoodGenre?>(null)
    val selectedMoodGenre: StateFlow<MoodGenre?> = _selectedMoodGenre.asStateFlow()

    private val _moodGenreShelves = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val moodGenreShelves: StateFlow<UiState<List<HomeShelf>>> = _moodGenreShelves.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<UiState<List<SearchResult>>?>(null)
    val results: StateFlow<UiState<List<SearchResult>>?> = _results.asStateFlow()

    /** Apple's Top Results for one query, kept with the query they answer. */
    data class SearchTop(
        val query: String,
        val rows: List<SearchResult>,
        /** Apple's order of the All page's sections ("stations", "songs", …). */
        val order: List<String> = emptyList(),
        /** The mended query the page answers ("Showing results for …"). */
        val corrected: String? = null,
        /** From a search; false for typing suggestions, which the next ones replace. */
        val settled: Boolean = true,
    )
    private val _searchTop = MutableStateFlow(SearchTop("", emptyList()))
    val searchTop: StateFlow<SearchTop> = _searchTop.asStateFlow()

    /**
     * The Apple result tabs that have something in them, from the newest
     * "All" answer. Apple's app offers a tab only when its kind came back
     * with results; null until a search has said.
     */
    private val _appleSearchKinds = MutableStateFlow<Set<SearchFilter>?>(null)
    val appleSearchKinds: StateFlow<Set<SearchFilter>?> = _appleSearchKinds.asStateFlow()

    /** The mixed YouTube Music result page is the fast, useful default. */
    private val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    private val _searchLoadingMore = MutableStateFlow(false)
    val searchLoadingMore: StateFlow<Boolean> = _searchLoadingMore.asStateFlow()

    /** Increments once per first-page request so the UI can reset its list. */
    private val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** True while a committed search is in flight — gates suggestion/media callbacks. */
    private var searchSubmitted = false

    /**
     * What the search page offers while a query is being typed, led by the
     * query itself.
     *
     * Non-empty *is* the signal that the field is mid-edit, so the screen
     * needs no second flag: these rows are shown in place of the results
     * whenever there are any, and cleared the moment a search is actually run
     * — see [submitSearch], [searchFor].
     *
     * Element 0 is always the raw text as typed. It's put there by the
     * keystroke itself rather than taken from the response, so the row the
     * thumb is already heading for is correct before the network answers, and
     * stays correct if it never does — YouTube's list never contains the
     * half-typed text, only completions of it.
     */
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /**
     * Apple's predicted searches for what is being typed, above its results.
     * Apart from [suggestions], which take the results' place.
     */
    private val _predictions = MutableStateFlow<List<String>>(emptyList())
    val predictions: StateFlow<List<String>> = _predictions.asStateFlow()

    /**
     * Live media results shown alongside typeahead suggestions. Populated by a
     * lightweight search that runs in parallel with text completions; the UI
     * renders these as playable track cards and browse items below the text
     * suggestion rows. Cleared when the user commits to a search or empties
     * the field.
     */
    private val _typeaheadResults = MutableStateFlow<List<SearchResult>>(emptyList())
    val typeaheadResults: StateFlow<List<SearchResult>> = _typeaheadResults.asStateFlow()

    /** Where the Search tab looks — see [setSearchSource]. */
    private val _searchSource = MutableStateFlow(SearchSource.YOUTUBE)
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow()

    /** Every track in the Local Music folder, read when the Library source is picked. */
    private val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    /**
     * The Library source's answer for the current query: the Local Music
     * folder narrowed by the same match its own filter box uses, so the two
     * places never disagree about what is on the device. Null while the field
     * is empty — there is nothing asked yet.
     */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> UiState.Success(state.data.filter { it.matchesSearch(term) })
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // The search pipeline's own state. Declared here, above [init], because
    // that is where the collector is started from and a property declared
    // below it would still be null when it runs. See [startSearchPipeline].

    /**
     * Buffered so an emission is never lost to a collector that happens to be
     * mid-search, and [BufferOverflow.DROP_OLDEST] because when two arrive
     * together the later one is the one meant.
     */
    private val searchRequests = MutableSharedFlow<SearchRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * The same arrangement as [searchRequests], for the typeahead — where the
     * drop policy earns its keep rather than just being safe: this one really
     * does take a keystroke each, and a fast typist's backlog should collapse
     * to the prefix they ended on instead of being worked through a letter at
     * a time.
     */
    private val suggestRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val newestRequestId = AtomicLong(0L)

    /**
     * Results of recent searches, so a query searched before is answered
     * without asking again. That covers the two ways a query is repeated most:
     * a filter tab, which re-runs the same text against a different tab and
     * then usually goes back, and a term tapped out of the recent searches.
     *
     * Its other half is [prefixMatch], which is what the typeahead makes worth
     * keeping: picking "coldplay yellow" off a list is normally preceded by
     * having searched "coldplay", and those results are close enough to leave
     * up for the moment the narrower one takes rather than blanking the page
     * to a spinner.
     */
    /**
     * The job that is filling a Spotify page.
     *
     * Kept so that opening the same page again does not start a second
     * matching pass over the same rows, and so the job can be cancelled with
     * the page. Nothing waits on it: the rows it produces upgrade the page in
     * place, and a row that has not been matched yet is queued as its own
     * Spotify catalogue entry and resolved when it plays — see
     * [com.music.bitchord.data.model.asSpotifyQueueRow].
     */
    private val spotifyPageJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    private data class SearchCacheEntry(
        val rows: List<SearchResult>,
        val continuation: String?,
        /** Spotify's next page is an offset; YouTube Music's is a token. */
        val nextOffset: Int? = null,
        /**
         * Apple's own Top Results and its non-empty tabs for this query. Kept
         * with the rows: without them a repeat search (or a return to All)
         * drew the rows under a guessed Top Result, a song titled like the
         * query ("Taylor Swift" by Matt Cooper), instead of Apple's mix.
         */
        val top: List<SearchResult>? = null,
        val kinds: Set<SearchFilter>? = null,
        val order: List<String>? = null,
        val corrected: String? = null,
        /** Fetched for a submitted search, so typos were mended ("pip station"). */
        val mended: Boolean = false,
    )

    private data class SearchSession(
        val key: String,
        val requestId: Long,
        val filter: SearchFilter,
        val continuation: String?,
        val nextOffset: Int? = null,
        val source: SearchSource = SearchSource.YOUTUBE,
        val query: String = "",
    )

    private val searchCache = LruCache<String, SearchCacheEntry>(SEARCH_CACHE_ENTRIES)

    /**
     * Up to a hundred pages of results is a few megabytes the system can have
     * back when it asks. The newest few are kept, so the search on screen
     * still pages on from where it is. Unregistered in [onCleared].
     */
    private val onMemoryPressure: () -> Unit = { searchCache.trimToSize(SEARCH_CACHE_TRIMMED) }
    private var searchSession: SearchSession? = null

    /** Synced lyrics for whatever is playing; null while unknown or absent. */
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    /** Which of the four databases [lyrics] came from, for the panel's credit. */
    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    /**
     * Whether the lookup for the current track has finished. [lyrics] alone
     * can't tell "still looking" apart from "looked, found nothing" — both
     * are null — and the player needs that distinction to show "Lyrics not
     * available" only once it actually means that.
     */
    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
    )

    private var currentLyricsRequest: LyricsRequest? = null
    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /**
     * What the loaded lyrics are for. Both the track *and* the settings that
     * chose them, so switching a source on or off re-runs the lookup rather
     * than leaving the last answer sitting on a player that would now find a
     * different one.
     */
    private var lyricsFor: Pair<String, Set<LyricsSource>>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     *
     * [localUri] is the file this track plays from when it is on the device,
     * and it is tried before the network: a downloaded track had its lyrics
     * fetched once already and written into its own file (see `LyricsTag`), so
     * asking the same servers again is a round trip to arrive at a string that
     * is on disk — and one that fails outright with the connection off, which
     * is what made a downloaded song show nothing offline.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
        /** A live station: its stream has no length and no place in a song to follow. */
        live: Boolean = false,
    ) {
        val sources = if (AppSettings.syncedLyrics.value && !live) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val key = videoId to sources
        if (lyricsFor == key) return
        // The duration lands a beat after the track, and a database match needs
        // it. Turned away here rather than inside the job below: claiming the
        // lookup first and giving it up asynchronously means the very re-trigger
        // that carries the duration can arrive while the claim still stands, be
        // dropped as a duplicate, and leave the track marked as being looked up
        // by nobody — which is what left a paused track loading for ever, since
        // pausing is when the duration is most likely to arrive a frame late.
        // A live station never has one, and is answered below instead: waiting
        // left "Lyrics are loading" up for as long as it played.
        if (localUri == null && durationMs <= 0L && !live) return
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(videoId, title, artist, durationMs, album)
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        _lyricsProviderStates.value =
            LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED }
        _lyrics.value = null
        _lyricsSource.value = null
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            // Switched off, or every source unticked. Nothing to look up, and
            // nothing to say about it — the player drops the lyric strip
            // rather than reporting a track with no lyrics.
            _lyricsChecked.value = true
            return
        }
        _lyricsChecked.value = false
        lyricsJob = viewModelScope.launch {
            // The file first, and without the duration gate below: a length is
            // only needed to *match* a track against a stranger's database, and
            // nothing is being matched here — these lyrics were written into
            // this exact file, for this exact recording.
            if (localUri != null) {
                EmbeddedLyrics.forUri(getApplication(), localUri)?.let { embedded ->
                    _lyrics.value = embedded
                    // No source to name: what the file records is the lyrics,
                    // not which of the eight services they came from months ago.
                    _lyricsSource.value = null
                    _lyricsChecked.value = true
                    return@launch
                }
            }
            if (durationMs <= 0L) {
                // Duration arrives a beat after the track does; wait for it.
                lyricsFor = null
                return@launch
            }
            val found = LyricsRepository.lyrics(
                videoId, title, artist, durationMs, album, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                onSourceStarted = { source -> providerStarted(generation, source) },
                onSourceResult = { source, result ->
                    providerFinished(generation, source, result)
                },
                onSourceCancelled = { source -> providerCancelled(generation, source) },
            )
            val selected = selectedLyricsSource?.let(lyricsProviderResults::get) ?: found
            _lyrics.value = selected?.lines
            _lyricsSource.value = selected?.source
            _lyricsChecked.value = true
        }
    }

    /**
     * Selects a provider from the player drawer. Completed hits are applied
     * from memory; misses are inert; only an untouched provider goes online.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                // Apply it as soon as the already-running automatic attempt completes.
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> Unit
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                prioritizeSyllableSync = false,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FETCHING) }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            return
        }
        lyricsProviderResults[source] = result
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        if (selectedLyricsSource == source) showLyricsResult(result)
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // A tap may have selected a provider while the priority race was still
        // using it. If that race then cancels the loser, honour the tap with a
        // dedicated request instead of leaving the row stuck at "Fetching".
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    /**
     * The channels this login can act as. Empty until the picker asks for
     * them — it is one more request per sign-in and nothing else on the
     * settings page needs the answer.
     */
    private val _channels = MutableStateFlow<List<AccountChannel>>(emptyList())
    val channels: StateFlow<List<AccountChannel>> = _channels.asStateFlow()

    private val _channelsLoading = MutableStateFlow(false)
    val channelsLoading: StateFlow<Boolean> = _channelsLoading.asStateFlow()

    /**
     * The chosen channel's [AccountChannel.key], or null while the app is
     * acting as whichever channel YouTube Music serves by default.
     */
    private val _selectedChannelKey = MutableStateFlow(
        authStore.activeSession?.activeProfileId ?: authStore.channelPageId ?: authStore.channelDataSyncId,
    )
    val selectedChannelKey: StateFlow<String?> = _selectedChannelKey.asStateFlow()

    private val _selectedChannelName = MutableStateFlow(
        authStore.activeSession?.profiles?.firstOrNull { it.profileId == authStore.activeProfileId }?.name
            ?: authStore.channelName,
    )
    val selectedChannelName: StateFlow<String?> = _selectedChannelName.asStateFlow()

    /** Source of truth for Google sessions and their YouTube identities. */
    private val _googleAccounts = MutableStateFlow(authStore.sessions)
    val googleAccounts: StateFlow<List<GoogleAccountSession>> = _googleAccounts.asStateFlow()
    private val _activeAccountId = MutableStateFlow(authStore.activeSession?.accountId)
    val activeAccountId: StateFlow<String?> = _activeAccountId.asStateFlow()
    private val _activeProfileId = MutableStateFlow(authStore.activeProfileId)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    private val _library = MutableStateFlow<UiState<LibraryPage>>(UiState.Loading)
    val library: StateFlow<UiState<LibraryPage>> = _library.asStateFlow()

    /** In-memory cache is partitioned by account and profile; it is never shared. */
    private data class ListenerSnapshot(
        val account: Account?, val library: UiState<LibraryPage>,
        val history: UiState<List<Song>>, val playlists: List<UserPlaylist>,
        val owned: Map<String, Boolean>,
    )
    private val listenerCache = mutableMapOf<String, ListenerSnapshot>()

    /**
     * Album / artist / playlist pages, as a stack — opening an artist from an
     * album page and pressing back returns to the album, not to search.
     */
    private val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    private val _releaseLibrary = MutableStateFlow<Map<String, LibraryState>>(emptyMap())

    /**
     * Library state of releases that are only a card on some page — the artist
     * page's top release — keyed by browse id. They have no page of their own on
     * the stack to carry it, so it is read off the release and kept here.
     */
    val releaseLibrary: StateFlow<Map<String, LibraryState>> = _releaseLibrary.asStateFlow()

    /** Reads whether the release [browseId] is saved, once; a no-op if already known. */
    fun loadReleaseLibrary(browseId: String) {
        if (browseId in _releaseLibrary.value) return
        viewModelScope.launch {
            YtMusicRepository.releaseLibraryState(browseId).getOrNull()?.let { state ->
                _releaseLibrary.value += (browseId to state)
            }
        }
    }

    /** Saves the release [browseId] to the library or takes it out, as [toggleLibrary] does for a page. */
    fun toggleReleaseLibrary(browseId: String) {
        if (!requireSignIn()) return
        viewModelScope.launch {
            val current = _releaseLibrary.value[browseId]
                ?: YtMusicRepository.releaseLibraryState(browseId).getOrNull()
                ?: return@launch
            val target = !current.saved
            _releaseLibrary.value += (browseId to current.copy(saved = target))
            if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
                libraryStale = true
            } else {
                _releaseLibrary.value += (browseId to current)
            }
        }
    }


    /** Set once per launch if GitHub has a release newer than this build. */
    val updateAvailable: StateFlow<AppUpdateChecker.UpdateInfo?> = AppUpdateChecker.available

    /** The next unseen server-driven notice aimed at this build. */
    val announcement: StateFlow<AppAnnouncements.Announcement?> = AppAnnouncements.current

    // ---- Ratings, library and playlists -------------------------------------

    /**
     * Ratings this session has set, which win over whatever the library feed
     * last said.
     *
     * Kept apart from the library rather than folded into it because the two
     * answer different questions: Liked Music is what YouTube knew when the
     * page was fetched, and this is what the user has done since. Layering
     * them ([likeStatuses]) means a tap shows immediately without the library
     * having to be re-fetched, and a later refresh can't undo it.
     */
    /** Every rating known for this account: the library's, then this session's. */
    val likeStatuses: StateFlow<Map<String, LikeStatus>> =
        combine(_library, LikeState.overrides, RatingTarget.resolved) { library, overrides, resolved ->
            val liked = (library as? UiState.Success)?.data?.likedSongs
                ?.associate { it.videoId to LikeStatus.LIKE }
                .orEmpty()
            val statuses = liked + overrides
            if (resolved.isEmpty()) return@combine statuses
            // A resolved row shows the rating of the recording it points at:
            // the row has no rating of its own, and the recording is what the
            // heart writes. A row this session has rated keeps its own
            // answer, because that is the newer of the two.
            val next = statuses.toMutableMap()
            resolved.forEach { (rowId, videoId) ->
                val status = statuses[videoId] ?: return@forEach
                if (overrides[rowId] == null) next[rowId] = status
            }
            next
        }
            // Built off Main: the library's liked songs can run to thousands,
            // and this map is rebuilt for every liked-music page that is seeded
            // and every Spotify row that is resolved. Readers of `.value` only
            // need the latest known map; the combine already delivered it
            // after a dispatch before this moved.
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * The session's own rating is read straight from [LikeState] first.
     * [likeStatuses] is built off Main, so for a moment after a tap it can
     * still hold the previous rating; a second tap in that moment would read
     * it and send the same rating again. Overrides already win in the
     * combined map, so once it is current the answer is the same.
     */
    fun likeStatusOf(videoId: String): LikeStatus =
        LikeState.overrides.value[videoId]
            ?: likeStatuses.value[videoId]
            ?: LikeStatus.INDIFFERENT

    /**
     * The rating of [song], for a row that may not be a YouTube row.
     *
     * A Spotify row carries a synthetic id that means nothing to the rating
     * API, so its rating is the rating of the recording it was resolved to.
     * Before it has been resolved there is no rating to show, which is the
     * same as none.
     */
    fun likeStatusOf(song: Song): LikeStatus {
        // Pending ratings first, as in the id overload: the row's own, then
        // the recording it resolved to, which is what the combined map shows.
        val overrides = LikeState.overrides.value
        overrides[song.videoId]?.let { return it }
        val resolved = RatingTarget.videoIdFor(song.videoId)
        if (resolved != null) overrides[resolved]?.let { return it }
        val direct = likeStatuses.value[song.videoId]
        if (direct != null) return direct
        if (resolved == null) return LikeStatus.INDIFFERENT
        return likeStatuses.value[resolved] ?: LikeStatus.INDIFFERENT
    }

    /**
     * Sets (or clears) the thumbs rating on [videoId].
     *
     * Written to the screen first and rolled back if YouTube refuses. A rating
     * is a one-tap, low-stakes action taken while a song is playing; waiting
     * on a round trip before the heart fills reads as the tap not having
     * registered, and people tap again.
     */
    fun setLike(videoId: String, status: LikeStatus) {
        if (!requireSignIn()) return
        val previous = likeStatusOf(videoId)
        if (previous == status) return
        bumpRecordingRating(videoId)
        LikeState.set(videoId, status)
        viewModelScope.launch {
            writeLike(videoId, status, previous)
        }
    }

    /**
     * Writes a rating to YouTube Music and does the housekeeping around it.
     *
     * Shared by the plain path and the Spotify-row path, which differ only in
     * which id is written and which key the screen is watching.
     *
     * @return whether YouTube took it.
     */
    private suspend fun writeLike(
        videoId: String,
        status: LikeStatus,
        previous: LikeStatus,
        // Runs as soon as YouTube accepts the rating, before the library
        // housekeeping below, which can suspend and be cancelled.
        onAccepted: () -> Unit = {},
    ): Boolean =
        YtMusicRepository.rate(videoId, status).fold(
            onSuccess = {
                onAccepted()
                // Liked Music is now out of date either way.
                libraryStale = true
                if (status != LikeStatus.LIKE) dropFromLikedLists(videoId)
                else {
                    prependLikedRow()
                    // Liked Music downloaded whole is a promise about a moving
                    // list: a track liked now belongs on the device now, not at
                    // the next scheduled pass. Adding to an ordinary playlist
                    // already refreshed it here; liking did not, so new likes
                    // were never downloaded at all.
                    com.music.bitchord.download.DownloadedPlaylistSync.refresh(
                        getApplication(),
                        YtMusicRepository.LIKED_MUSIC,
                        force = true,
                    )
                }
                // Clearing the heart means forgetting the song, not
                // demoting it — see [forgetFromLibrary].
                val unliked = previous == LikeStatus.LIKE &&
                    status == LikeStatus.INDIFFERENT
                if (unliked) forgetFromLibrary(videoId)
                true
            },
            onFailure = {
                LikeState.set(videoId, previous)
                false
            },
        )

    /**
     * Takes an un-liked track out of the library as well, and reports whether
     * it did.
     *
     * Liking and saving are two independent flags on YouTube's side, and
     * clearing only the first leaves the song saved — still feeding the
     * Library tab's Artists shelf, still in the library feeds, with nowhere
     * left in this app to reach it and finish the job. Clearing the heart
     * reads as "forget this song", so it clears both.
     *
     * The token is fetched here rather than taken from [songMenu] because the
     * heart in the player never opens a menu, so there is often nothing
     * cached to take. One extra request, on an action nobody performs in bulk.
     * A song that was never saved has no removal token and this is a no-op.
     */
    private suspend fun forgetFromLibrary(videoId: String): Boolean {
        val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return false
        val token = menu.removeFromLibraryToken?.takeIf { menu.inLibrary } ?: return false
        if (YtMusicRepository.setLibraryStatus(token).isFailure) return false
        // The menu may be the one on screen; don't leave it offering a
        // removal that has already happened.
        _songMenu.value = _songMenu.value?.copy(inLibrary = false)
        return true
    }

    /**
     * Takes an un-liked track out of the lists that exist *because* it was
     * liked — the Library tab's Liked Music section, and the Liked Music page
     * itself if it happens to be open.
     *
     * Marking the library stale isn't enough on its own: that only acts when
     * the tab is next opened, and un-liking is nearly always done from inside
     * one of these two lists, looking straight at the row. Leaving it there
     * reads as the tap not having worked — the menu says "Like" again while
     * the song sits in Liked Music.
     *
     * Only ever removes. A track liked from somewhere else doesn't get spliced
     * into a list that YouTube orders for itself; the next fetch places it.
     */
    private suspend fun dropFromLikedLists(videoId: String) {
        withContext(Dispatchers.IO) {
            LikedCache.drop(listenerKey(), videoId)
        }
        val library = (_library.value as? UiState.Success)?.data
        if (library != null && library.likedSongs.any { it.videoId == videoId }) {
            _library.value = UiState.Success(
                library.copy(likedSongs = library.likedSongs.filterNot { it.videoId == videoId }),
            )
        }
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data
            if (page.browseId != YtMusicRepository.LIKED_MUSIC || songs == null) {
                page
            } else {
                page.copy(songs = UiState.Success(songs.filterNot { it.videoId == videoId }))
            }
        }
    }

    /**
     * The catalogue track a video row was matched to.
     *
     * A community playlist's rows are video uploads, and YouTube's own
     * artwork for one is the video's thumbnail — a frame of a music video
     * where the record's cover belongs. Once the app knows the release behind
     * the row, the page is told to wear it, so a list of songs stops
     * advertising a still from a video for tracks that have a sleeve.
     */
    fun noteConvertedTrack(videoId: String, audio: Song) {
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data ?: return@map page
            var changed = false
            val rewritten = songs.map { song ->
                if (song.videoId == videoId && song.thumbnailUrl != audio.thumbnailUrl) {
                    changed = true
                    song.copy(
                        thumbnailUrl = audio.thumbnailUrl,
                        albumId = song.albumId ?: audio.albumId,
                        albumName = song.albumName ?: audio.albumName,
                    )
                } else {
                    song
                }
            }
            if (changed) page.copy(songs = UiState.Success(rewritten)) else page
        }
    }

    /**
     * A fresh like lands on top without a refetch: one first-page read,
     * merged into the cache, the open Liked page and the library list.
     * Next library load would place it anyway; this just skips the wait.
     */
    private suspend fun prependLikedRow() {
        val fresh = YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC)
            .getOrNull()?.songs.orEmpty()
        if (fresh.isEmpty()) return
        withContext(Dispatchers.IO) {
            LikedCache.mergeTop(listenerKey(), fresh)
        }
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != YtMusicRepository.LIKED_MUSIC) return@map page
            val songs = (page.songs as? UiState.Success)?.data.orEmpty()
            val known = songs.mapTo(HashSet()) { it.videoId }
            page.copy(songs = UiState.Success(fresh.filter { known.add(it.videoId) } + songs))
        }
        val library = (_library.value as? UiState.Success)?.data ?: return
        val knownLib = library.likedSongs.mapTo(HashSet()) { it.videoId }
        val top = fresh.filter { knownLib.add(it.videoId) }
        if (top.isNotEmpty()) {
            _library.value = UiState.Success(library.copy(likedSongs = top + library.likedSongs))
        }
    }

    /** The heart: liked becomes neutral, anything else becomes liked. */
    fun toggleLike(videoId: String) = setLike(
        videoId,
        if (likeStatusOf(videoId) == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE,
    )

    /**
     * The heart, for a row that may not be a YouTube row.
     *
     * A Spotify row is rated through the YouTube recording behind it: the
     * rating API takes a YouTube video id, and the row's own id is a
     * synthetic one that the API refuses — which used to leave the heart
     * doing nothing at all on every track found in Spotify's catalogue or
     * through a Spotify search.
     *
     * The row is resolved first, and the answer kept, so the second tap costs
     * nothing. Nothing to write against means nothing is written: the row
     * keeps its rating rather than being given a fake one.
     */
    fun toggleLike(song: Song) {
        // An Apple row is rated in Apple's own ratings, through the installed
        // manifest — the source axis decides which service owns the star.
        // That needs the addon, not a Google account, so it is asked first.
        if (AppSettings.providerAxes.value.source == MusicProvider.APPLE) {
            viewModelScope.launch {
                if (rateAppleRow(song)) return@launch
                rateInYouTubeOrDevice(song)
            }
            return
        }
        rateInYouTubeOrDevice(song)
    }

    /**
     * YouTube's rating when there is an account to hold it and a YouTube
     * recording to rate; otherwise the device's own Favourite Songs, so the
     * star works for local files and for guests too.
     */
    private fun rateInYouTubeOrDevice(song: Song) {
        if (requireSignIn() && song.localUri == null) {
            rateSongInYouTube(song)
            return
        }
        val liked = com.music.bitchord.data.spotify.LocalPlaylistStore.toggleFavourite(
            song,
            text(R.string.favourite_songs),
        )
        LikeState.set(song.videoId, if (liked) LikeStatus.LIKE else LikeStatus.INDIFFERENT)
    }

    /** The heart for a row that is not Apple's: YouTube's own rating. */
    private fun rateSongInYouTube(song: Song) {
        if (!RatingTarget.isRowId(song.videoId)) {
            toggleLike(song.videoId)
            return
        }
        val previous = likeStatusOf(song)
        val target = if (previous == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE
        rateRow(song, target)
    }

    /**
     * Rates an Apple row in Apple, and says whether it did.
     *
     * Two things happen when the heart comes off an Apple row. The rating is
     * taken back, so the row is no longer a favourite — and the row is taken
     * out of Apple's *Favourite Songs* playlist as well. Apple's own app
     * keeps the two in step, and a row that stays in the playlist after the
     * heart has gone is a row the listener can still find in their library
     * and cannot explain.
     *
     * False for a row that is not Apple's, and for an install with no Apple
     * Music manifest — in which case the caller's own path runs.
     */
    private suspend fun rateAppleRow(song: Song): Boolean {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return false
        val parsed = com.music.bitchord.data.sources.SourceRegistry.parseTrackKey(song.videoId)
            ?: return false
        if (parsed.first != handle.configId) return false
        val appleId = parsed.second
        val previous = likeStatusOf(song)
        val liked = previous != LikeStatus.LIKE
        // The heart is written to the screen first and rolled back if Apple
        // refuses, the same as everywhere else.
        LikeState.set(song.videoId, if (liked) LikeStatus.LIKE else LikeStatus.INDIFFERENT)
        val written = com.music.bitchord.data.apple.AppleCatalogue
            .setFavourite(handle.baseUrl, appleId, liked)
            .isSuccess
        if (!written) {
            LikeState.set(song.videoId, previous)
            return true
        }
        if (!liked) {
            // Off the heart, out of Favourite Songs — on screen at once, in
            // the copy the page opens with next, and in Apple.
            dropFromAppleFavouritesPage(handle, song.videoId)
            com.music.bitchord.data.apple.AppleCatalogue
                .removeFromFavourites(handle.baseUrl, listOf(appleId))
        }
        return true
    }

    /**
     * Removes an un-starred row from Favourite Songs wherever the app holds
     * it: an open page of the playlist, and the copy kept to draw it first.
     * Without this the row stayed in the list until the page was read again,
     * and a reopened page drew it from the kept copy.
     */
    private suspend fun dropFromAppleFavouritesPage(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        videoId: String,
    ) {
        val favouritesId = appleFavouritesId ?: com.music.bitchord.data.apple.AppleCatalogue
            .library(handle.baseUrl, "playlists", 0, 100)
            .getOrNull()?.tracks?.firstOrNull { it.isFavorites }?.id
            ?.also { appleFavouritesId = it }
            ?: return
        val browseId = com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + favouritesId
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) return@map page
            val songs = (page.songs as? UiState.Success)?.data ?: return@map page
            page.copy(songs = UiState.Success(songs.filterNot { it.videoId == videoId }))
        }
        com.music.bitchord.data.apple.AppleCatalogue.forgetKeptLibraryTracks(
            handle.baseUrl,
            "playlists",
            favouritesId,
        ) { item -> item.song(handle.configId).videoId == videoId }
    }

    /**
     * One rating at a time per row, in tap order. Without it a quick second
     * tap could finish its lookup and write first, and the older tap would
     * then land on top of it. Rows don't wait on each other. [Mutex] is fair,
     * and each launch reaches the lock before its first suspension, so the
     * queue is the order the taps came in.
     */
    private val rowRatingLocks = ConcurrentHashMap<String, Mutex>()

    /**
     * Per row: the latest tap's number, and the last rating the server took.
     * Main-thread only, like every caller of [rateRow].
     */
    private val rowRatingVersion = HashMap<String, Int>()
    private val rowRatingConfirmed = HashMap<String, LikeStatus>()

    /**
     * Per row with taps in flight: the row's own override before the first of
     * them, or null if it had none. An unconfirmed run settles back to this,
     * not to the fallback the tap toggled from: an unresolved row reads as
     * INDIFFERENT only because its recording isn't known yet, and writing
     * that down would mask the recording's real rating once it resolves.
     */
    private val rowRatingBefore = HashMap<String, LikeStatus?>()

    /** What an in-flight row settles to: the server-confirmed rating, else its state before the taps. */
    private fun settleRow(rowId: String) {
        val confirmed = rowRatingConfirmed.remove(rowId)
        val before = rowRatingBefore.remove(rowId)
        if (confirmed != null) LikeState.set(rowId, confirmed) else LikeState.restore(rowId, before)
    }

    /**
     * Parent of every queued row rating, so that switching listener can cancel
     * them in one go: a tap made as one account must never be written to, or
     * shown for, the next one.
     */
    private var rowRatingJobs = SupervisorJob(viewModelScope.coroutineContext[Job])

    /**
     * Per recording id: bumped by every direct rating of it ([setLike]) and by
     * each row write through it, so a row write that finishes late only
     * updates the recording's heart if nothing has rated it since.
     */
    private val recordingRatingVersion = HashMap<String, Int>()

    /**
     * True while [onWebSession] has installed candidate credentials that have
     * not been validated yet. Row ratings don't write during it: until the
     * candidate is accepted, a write would go to an account that may never
     * become the listener.
     */
    private var credentialsInValidation = false

    private fun cancelRowRatings() {
        // A cancelled tap was never sent: put each row back to what the server
        // has, rather than leave its optimistic heart behind.
        for (rowId in rowRatingBefore.keys.toList()) settleRow(rowId)
        rowRatingJobs.cancel()
        rowRatingJobs = SupervisorJob(viewModelScope.coroutineContext[Job])
        rowRatingLocks.clear()
        rowRatingVersion.clear()
        rowRatingConfirmed.clear()
        rowRatingBefore.clear()
        recordingRatingVersion.clear()
    }

    private fun bumpRecordingRating(videoId: String): Int =
        ((recordingRatingVersion[videoId] ?: 0) + 1).also { recordingRatingVersion[videoId] = it }

    /**
     * Rates a row that is rated through the recording behind it.
     *
     * The heart shows [target] at once, under the row's own id, so it fills on
     * the tap rather than after the lookup. Only the latest tap's completion
     * touches the screen: an older one finishing while a newer tap is still
     * queued would otherwise put back a rating the user already tapped past,
     * and the next tap would toggle from the wrong state. When the latest
     * finishes, the heart shows the last rating the server confirmed, or, if
     * none got through, the row's own state before the first tap (see
     * [rowRatingBefore]).
     */
    private fun rateRow(song: Song, target: LikeStatus) {
        val rowId = song.videoId
        val listener = listenerKey()
        val version = (rowRatingVersion[rowId] ?: 0) + 1
        // The first tap of a run: what the screen shows is what the server has.
        if (version == 1) rowRatingBefore[rowId] = LikeState.overrides.value[rowId]
        rowRatingVersion[rowId] = version
        LikeState.set(rowId, target)
        viewModelScope.launch(rowRatingJobs) {
            rowRatingLocks.getOrPut(rowId) { Mutex() }.withLock {
                // No YouTube recording behind the row means nothing to rate,
                // and nothing written: the confirmed rating stands.
                val videoId = RatingTarget.resolve(song)
                // Checked again after each suspension: the listener can change
                // while the lookup or the request is out.
                if (listenerKey() != listener) return@withLock
                // Held off during sign-in validation: not sent, and settled
                // below like any other unwritten tap.
                val sendable = videoId != null && !credentialsInValidation
                val recordingVersion = if (sendable) bumpRecordingRating(videoId!!) else null
                // Confirmed the moment YouTube accepts it, so a cancel during
                // the housekeeping that follows settles to it, not to the
                // pre-tap state.
                val written = sendable && writeLike(videoId!!, target, likeStatusOf(videoId)) {
                    rowRatingConfirmed[rowId] = target
                }
                if (listenerKey() != listener) return@withLock
                // The recording carries the rating too: other rows and players
                // read it by its own id, and the next unlike reads its previous
                // state from here to know whether to forget it from the library.
                // Only if nothing rated the recording directly while this write
                // was out: that later rating is the one the server kept.
                if (written && videoId != null && recordingRatingVersion[videoId] == recordingVersion) {
                    LikeState.set(videoId, target)
                }
                if (rowRatingVersion[rowId] == version) {
                    rowRatingVersion.remove(rowId)
                    settleRow(rowId)
                }
            }
        }
    }

    /** As [toggleLike], for the thumb-down. */
    fun toggleDislike(videoId: String): LikeStatus? {
        if (!requireSignIn()) return null
        val previous = likeStatusOf(videoId)
        setLike(
            videoId,
            if (previous == LikeStatus.DISLIKE) {
                LikeStatus.INDIFFERENT
            } else {
                LikeStatus.DISLIKE
            },
        )
        return previous
    }

    /**
     * The thumb-down, for a row that may not be a YouTube row.
     *
     * The same arrangement as [toggleLike]: a Spotify row is rated through
     * the YouTube recording behind it, because the rating API takes a YouTube
     * video id and the row's own id is a synthetic one.
     */
    fun toggleDislike(song: Song): LikeStatus? {
        if (!requireSignIn()) return null
        if (!RatingTarget.isRowId(song.videoId)) return toggleDislike(song.videoId)
        val previous = likeStatusOf(song)
        val target = if (previous == LikeStatus.DISLIKE) LikeStatus.INDIFFERENT else LikeStatus.DISLIKE
        rateRow(song, target)
        return previous
    }

    /**
     * Resolves a Spotify row to the recording behind it, before the heart is
     * asked about.
     *
     * The resolution is the one thing the heart needs and the row does not
     * carry: without it the heart cannot show the rating of a recording that
     * was liked earlier, and the first tap pays for a lookup the player has
     * usually already made.
     */
    fun prepareRatingTarget(song: Song) {
        if (!RatingTarget.isRowId(song.videoId)) return
        if (RatingTarget.videoIdFor(song.videoId) != null) return
        viewModelScope.launch { RatingTarget.resolve(song) }
    }

    /**
     * Saves the album or playlist [browseId] to the library, or takes it out.
     *
     * Written to the screen first and rolled back if YouTube refuses, for the
     * same reason [setLike] is: it is one tap on a page the user is looking at,
     * and a control that waits on a round trip before it changes reads as a tap
     * that missed.
     *
     * A page with no [DetailPage.library] is one YouTube never offered to save
     * — a local page, an auto-playlist, a generated mix — and the UI has no
     * control on it to have been tapped, so this is a no-op rather than a guess.
     */
    fun toggleLibrary(browseId: String) {
        if (!requireSignIn()) return
        val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
        val target = !current.saved
        setSavedOnPage(browseId, target)
        viewModelScope.launch {
            if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
                // The Library tab's Albums/Playlists shelf is now out of date.
                libraryStale = true
            } else {
                setSavedOnPage(browseId, current.saved)
            }
        }
    }

    /** Removes one recording from an Apple library playlist and reloads it. */
    fun removeApplePlaylistSong(browseId: String, song: Song) {
        val trackId = com.music.bitchord.data.sources.SourceTrackKeys.parse(song.videoId)?.second
            ?: return
        val playlistId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX)
        if (playlistId.isBlank()) return
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            com.music.bitchord.data.apple.AppleSources.removeFromPlaylist(
                handle = handle,
                playlistId = playlistId,
                songIds = listOf(trackId),
            ).onSuccess {
                val rows = com.music.bitchord.data.apple.AppleSources.libraryTracks(
                    handle = handle,
                    collection = "playlists",
                    collectionId = playlistId,
                )
                setApplePage(
                    browseId = browseId,
                    songs = rows.fold(
                        onSuccess = { items -> UiState.Success(items.map { it.song(handle.configId) }) },
                        onFailure = { failure -> UiState.Error(failure.friendly()) },
                    ),
                )
            }
        }
    }

    /** Renames one of the listener's own Apple library playlists. */
    fun renameApplePlaylist(browseId: String, name: String) {
        val playlistId = browseId.removePrefix(
            com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX,
        )
        if (!playlistId.startsWith("p.") || name.isBlank()) return
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            com.music.bitchord.data.apple.AppleSources.updatePlaylist(
                handle = handle,
                playlistId = playlistId,
                name = name,
            ).onSuccess {
                _detailStack.value = _detailStack.value.map { page ->
                    if (page.browseId == browseId) page.copy(title = name) else page
                }
            }
        }
    }

    /**
     * Saves a real image as the playlist's Auris cover.
     *
     * Apple's cloud artwork path needs a store-enrolled account. Until that
     * covers this slot, the addon stores the image and serves it in playlist
     * metadata; the result says "Saved in Auris only" rather than claiming a
     * sync Apple did not perform.
     */
    private val _appleCoverUpdate = MutableStateFlow<AppleCoverUpdate?>(null)
    val appleCoverUpdate: StateFlow<AppleCoverUpdate?> = _appleCoverUpdate.asStateFlow()

    fun setApplePlaylistCover(
        playlistId: String,
        imageBytes: ByteArray,
        contentType: String,
    ) {
        if (!playlistId.startsWith("p.") || imageBytes.isEmpty()) return
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            com.music.bitchord.data.apple.AppleSources.setPlaylistCover(
                handle = handle,
                playlistId = playlistId,
                imageBytes = imageBytes,
                contentType = contentType,
            ).fold(
                onSuccess = { result ->
                    applyAppleCover(playlistId, result.url)
                    _appleCoverUpdate.value = AppleCoverUpdate(
                        playlistId = playlistId,
                        ok = true,
                        message = result.message.ifBlank { "Saved in Appix only" },
                        url = result.url,
                    )
                },
                onFailure = { failure ->
                    _appleCoverUpdate.value = AppleCoverUpdate(
                        playlistId = playlistId,
                        ok = false,
                        message = failure.friendly(),
                    )
                },
            )
        }
    }

    fun resetApplePlaylistCover(playlistId: String) {
        if (!playlistId.startsWith("p.")) return
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            com.music.bitchord.data.apple.AppleSources.resetPlaylistCover(handle, playlistId)
                .fold(
                    onSuccess = { result ->
                        applyAppleCover(playlistId, "")
                        _appleCoverUpdate.value = AppleCoverUpdate(
                            playlistId = playlistId,
                            ok = true,
                            message = result.message.ifBlank { "Cover reset in Appix" },
                        )
                    },
                    onFailure = { failure ->
                        _appleCoverUpdate.value = AppleCoverUpdate(
                            playlistId = playlistId,
                            ok = false,
                            message = failure.friendly(),
                        )
                    },
                )
        }
    }

    fun clearAppleCoverUpdate() {
        _appleCoverUpdate.value = null
    }

    private fun applyAppleCover(playlistId: String, url: String) {
        val browseId = com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + playlistId
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId == browseId) {
                page.copy(thumbnailUrl = url.takeIf { it.isNotBlank() })
            } else {
                page
            }
        }
        libraryStale = true
        loadAppleLibrary()
    }

    /**
     * Every song of one of the listener's own Apple playlists, for the
     * rearrange screen: read from Apple, not from the page, which may still be
     * loading its tail. Each entry is numbered, since a song may be in the
     * playlist twice.
     */
    fun loadApplePlaylistEntries(browseId: String, onResult: (Result<List<Song>>) -> Unit) {
        val playlistId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX)
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
                ?: return@launch onResult(Result.failure(IllegalStateException("no addon")))
            onResult(
                com.music.bitchord.data.apple.AppleSources.libraryTracks(
                    handle = handle,
                    collection = "playlists",
                    collectionId = playlistId,
                ).map { items ->
                    items.mapIndexed { index, item ->
                        item.song(handle.configId).copy(setVideoId = "entry-$index")
                    }
                },
            )
        }
    }

    /** Saves the order the listener arranged one of their own Apple playlists in. */
    fun reorderApplePlaylist(browseId: String, reordered: List<Song>, onResult: (Boolean) -> Unit) {
        val playlistId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX)
        val order = reordered.mapNotNull { row ->
            com.music.bitchord.data.sources.SourceTrackKeys.parse(row.videoId)?.second
        }
        if (!playlistId.startsWith("p.") || order.size != reordered.size) return onResult(false)
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch onResult(false)
            com.music.bitchord.data.apple.AppleSources.reorderPlaylist(
                handle = handle,
                playlistId = playlistId,
                order = order,
            ).fold(
                onSuccess = { newId ->
                    libraryStale = true
                    // An older addon wrote the order as a new playlist.
                    val newBrowseId = newId?.takeIf { it.isNotBlank() && it != playlistId }
                        ?.let { com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX + it }
                        ?: browseId
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != browseId || page.songs !is UiState.Success) {
                            page
                        } else {
                            page.copy(
                                browseId = newBrowseId,
                                songs = UiState.Success(reordered.map { it.copy(setVideoId = null) }),
                            )
                        }
                    }
                    onResult(true)
                },
                onFailure = { onResult(false) },
            )
        }
    }

    private suspend fun reloadAppleLibraryPlaylist(browseId: String, playlistId: String) {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return
        val rows = com.music.bitchord.data.apple.AppleSources.libraryTracks(
            handle = handle,
            collection = "playlists",
            collectionId = playlistId,
        )
        setApplePage(
            browseId = browseId,
            songs = rows.fold(
                onSuccess = { items -> UiState.Success(items.map { it.song(handle.configId) }) },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            ),
        )
    }

    /**
     * Saves an Apple album or playlist to the listener's Apple Music library,
     * or takes it back out. Optimistic like [toggleLibrary], and rolled back
     * when the addon refuses the write.
     */
    fun toggleAppleLibrary(browseId: String) {
        val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
        val target = !current.saved
        val kind = when {
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX) -> "albums"
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.LIB_ALBUM_PREFIX) -> "albums"
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CPAGE_PREFIX) -> "playlists"
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX) -> "playlists"
            else -> return
        }
        val id = browseId.substringAfterLast(':')
        if (id.isBlank()) return
        setSavedOnPage(browseId, target)
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            val ok = handle != null &&
                com.music.bitchord.data.apple.AppleSources.setLibrary(handle, kind, id, target).isSuccess
            if (ok) {
                libraryStale = true
                if (target) {
                    // The library page now has one more row; reload it lazily.
                    loadAppleLibrary()
                }
            } else {
                setSavedOnPage(browseId, current.saved)
            }
        }
    }

    /**
     * Subscribes to the artist page [browseId]'s channel, or unsubscribes.
     *
     * The release equivalent is [toggleLibrary], and this behaves the same way:
     * optimistic, rolled back on refusal, and a no-op on a page whose header
     * never offered a subscribe button — a signed-out response among them.
     */
    fun toggleSubscription(browseId: String) {
        if (!requireSignIn()) return
        val current = _detailStack.value
            .firstOrNull { it.browseId == browseId }?.subscription ?: return
        val target = !current.subscribed
        setSubscribedOnPage(browseId, target)
        viewModelScope.launch {
            if (YtMusicRepository.setSubscribed(current.channelId, target).isSuccess) {
                // The Library tab's Subscriptions shelf is now out of date.
                libraryStale = true
            } else {
                setSubscribedOnPage(browseId, current.subscribed)
            }
        }
    }

    /** As [setSavedOnPage], for the artist header's subscribe button. */
    private fun setSubscribedOnPage(browseId: String, subscribed: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val subscription = page.subscription
            if (page.browseId != browseId || subscription == null) {
                page
            } else {
                page.copy(subscription = subscription.copy(subscribed = subscribed))
            }
        }
    }

    /**
     * Restates whether a page is saved. By id rather than by index: the user may
     * have pushed or popped pages while the write was in flight.
     */
    private fun setSavedOnPage(browseId: String, saved: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val library = page.library
            if (page.browseId != browseId || library == null) {
                page
            } else {
                page.copy(library = library.copy(saved = saved))
            }
        }
    }

    /**
     * The open track menu's account state, or null while it is still being
     * fetched. Only one menu can be open at a time, so one slot is enough.
     */
    private val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    private var songMenuJob: Job? = null

    /** In-flight liked-library continuation sync — see [syncLikedMusic]. */
    private var likedSyncJob: Job? = null

    /**
     * Loads the account state behind an opening track menu — the library
     * tokens, and any rating the response happens to state.
     *
     * The rating is only ever taken when it *adds* something: a LIKE or a
     * DISLIKE the library couldn't have told us, such as a disliked track or
     * one liked past the tenth page of Liked Music. An INDIFFERENT is
     * discarded.
     *
     * That asymmetry is not fussiness. This lookup reads a watch queue, and a
     * watch queue routinely renders a liked track with no rating on it at all;
     * believing that silence downgraded songs sitting in Liked Music to
     * "not liked" a beat after their menu opened — the label changing under
     * the user, with no request sent and nothing removed.
     */
    fun loadSongMenu(videoId: String?) {
        songMenuJob?.cancel()
        _songMenu.value = null
        if (videoId == null || !_signedIn.value) return
        songMenuJob = viewModelScope.launch {
            val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return@launch
            _songMenu.value = menu
            LikeState.rememberStated(videoId, menu.likeStatus)
        }
    }

    /** The account's own playlists, for the picker and the library tab. */
    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    /** Re-fetched rather than cached for the session: playlists are edited here. */
    fun loadPlaylists() {
        if (!_signedIn.value || _playlistsLoading.value) return
        val identity = listenerKey()
        _playlistsLoading.value = true
        viewModelScope.launch {
            YtMusicRepository.userPlaylists().onSuccess { if (identity == listenerKey()) _playlists.value = it }
            if (identity == listenerKey()) _playlistsLoading.value = false
        }
    }

    /**
     * The library feed's Playlists shelf, rewritten by [edit].
     *
     * Every playlist edit has to do this by hand, because the library tab reads
     * `_library` and nothing else — [playlists] is the picker's list, not the
     * tab's — so a rename that only updated that list left the card on screen
     * still bearing the old name.
     *
     * Re-fetching instead is what this replaces, and it did not work: YouTube's
     * `FEmusic_liked_playlists` is eventually consistent, and a fetch fired the
     * moment an edit returns reliably answers with the state from *before* it.
     * So the edit was applied, the feed denied it, and the denial is what
     * reached the screen — the bug this exists to fix. The re-fetch still
     * happens, via [libraryStale], once the tab is next opened and the feed has
     * caught up.
     *
     * A shelf that isn't there yet is created by [edit] returning rows for it
     * (a first playlist has no shelf to add to), and one left empty is dropped —
     * see [LibraryScreen], which draws the create tile with or without a shelf.
     */
    private fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (_library.value as? UiState.Success)?.data ?: return
        val existing = page.shelves.firstOrNull { it.title == YtMusicRepository.PLAYLISTS_SHELF }
        val items = edit(existing?.items.orEmpty())
        if (items == existing?.items) return
        val shelves = when {
            existing == null && items.isEmpty() -> return
            // No shelf yet: this is the account's first playlist, so the feed
            // has never had one to send. Leads the page, as the feed orders it.
            existing == null ->
                listOf(HomeShelf(YtMusicRepository.PLAYLISTS_SHELF, items)) + page.shelves
            // Emptied by deleting the last playlist. Dropped rather than left as
            // a heading over nothing; the create tile is drawn either way.
            items.isEmpty() -> page.shelves.filterNot { it === existing }
            else -> page.shelves.map { if (it === existing) existing.copy(items = items) else it }
        }
        _library.value = UiState.Success(page.copy(shelves = shelves))
    }

    /**
     * Restates a playlist's name everywhere it is currently drawn: its card in
     * the library, the picker's list, and its own open page — header and top
     * bar both, which read [DetailPage.title].
     */
    private fun setPlaylistTitle(playlist: UserPlaylist, title: String) {
        _playlists.value = _playlists.value.map {
            if (it.playlistId == playlist.playlistId) it.copy(title = title) else it
        }
        editPlaylistShelf { items ->
            items.map { if (it.browseId == playlist.browseId) it.copy(title = title) else it }
        }
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == playlist.browseId) it.copy(title = title) else it
        }
    }

    /**
     * Renames a collection of the listener's own — a folder — and says so
     * everywhere it is named, its open page most of all.
     *
     * The store does the naming; this restates it on the page, which reads
     * [DetailPage.title] and would otherwise keep the old one.
     */
    fun renameLocalCollection(browseId: String, title: String) {
        val name = title.trim()
        if (name.isBlank()) return
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == browseId) it.copy(title = name) else it
        }
    }

    /**
     * Closes the page of a collection that is gone — a folder that was
     * deleted, which has nothing left to show.
     */
    fun closeLocalCollection(browseId: String) {
        _detailStack.value = _detailStack.value.filterNot { it.browseId == browseId }
    }

    /**
     * Adds [song] to every playlist in [playlists] — the picker's ticked rows —
     * and reports how each went, once, when they all have.
     *
     * Not optimistic, unlike a rating: the picker closes on the tap and there is
     * nothing left of it to update, and a playlist that shows a track it turned
     * out not to have taken is worse than one that shows it a moment late. The
     * playlist's own page is the exception — see [addOne].
     *
     * YouTube itself has no objection to a duplicate row, so whether the track
     * is already there is checked here, against the playlist's open page or a
     * fresh fetch of it, and a real duplicate is never sent.
     *
     * One at a time rather than all at once: each check reads the playlist it
     * is about, and a burst of parallel edits is exactly what YouTube answers
     * with a rate limit. The duplicate check is per playlist, so a track
     * already in one of them is skipped there and still added to the rest.
     */
    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) {
        if (!requireSignIn() || playlists.isEmpty()) return
        viewModelScope.launch {
            val outcomes = playlists.map { addOne(it, song) }
            onResult(
                outcomes.count { it == AddOutcome.ADDED },
                outcomes.count { it == AddOutcome.ALREADY_THERE },
                outcomes.count { it == AddOutcome.FAILED },
            )
        }
    }

    private enum class AddOutcome { ADDED, ALREADY_THERE, FAILED }

    // ---- Add to Playlist: Spotify, and YouTube for any row ----

    /** The listener's Spotify playlists, for the Add to Playlist picker. */
    private val _spotifyPlaylists =
        MutableStateFlow<UiState<List<com.music.bitchord.data.spotify.SpotifyPlaylist>>>(UiState.Loading)
    val spotifyPlaylists: StateFlow<UiState<List<com.music.bitchord.data.spotify.SpotifyPlaylist>>> =
        _spotifyPlaylists.asStateFlow()

    fun loadSpotifyPlaylists() {
        if (AppSettings.spotifySpdcToken.value.isBlank()) {
            _spotifyPlaylists.value = UiState.Error("Sign in to Spotify in Settings to add to its playlists")
            return
        }
        if (_spotifyPlaylists.value !is UiState.Success) _spotifyPlaylists.value = UiState.Loading
        viewModelScope.launch {
            val answer = runCatching { com.music.bitchord.data.spotify.SpotifyLibrary.playlists() }
            _spotifyPlaylists.value = answer.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.message ?: text(R.string.failed)) },
            )
        }
    }

    /**
     * Files [songs] into a Spotify playlist: each is found on Spotify (its
     * own id when it is a Spotify row, else by ISRC, else by name, with the
     * same matcher playback uses). Reports how many went in and how many
     * Spotify does not have.
     */
    fun addToSpotifyPlaylist(
        playlistId: String,
        songs: List<Song>,
        onResult: (added: Int, missing: Int, ok: Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) { songs.map { spotifyTrackIdFor(it) } }
            val found = ids.filterNotNull().distinct()
            val ok = found.isEmpty() ||
                com.music.bitchord.data.spotify.SpotifyWebApi.addToPlaylist(playlistId, found)
            if (ok) {
                com.music.bitchord.data.spotify.KeptPlaylistSongs.add(
                    playlistId, songs.filterIndexed { index, _ -> ids[index] == null },
                )
            }
            onResult(if (ok) found.size else 0, ids.count { it == null }, ok)
        }
    }

    private suspend fun spotifyTrackIdFor(song: Song): String? {
        val id = song.videoId
        for (prefix in listOf(
            com.music.bitchord.data.model.SPOTIFY_ROW_PREFIX,
            com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX,
            com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX,
        )) {
            if (id.startsWith(prefix)) {
                val rest = id.removePrefix(prefix).removePrefix("track:")
                if (rest.isNotBlank() && ':' !in rest) return rest
            }
        }
        val api = com.music.bitchord.data.spotify.SpotifyWebApi
        song.isrc?.takeIf { it.isNotBlank() }?.let { isrc ->
            api.searchTracks("isrc:$isrc", 3).firstOrNull()?.let { return it.id }
        }
        val target = com.music.bitchord.data.sources.TrackMatcher.targetOf(song)
        if (target.title.isBlank()) return null
        for (query in com.music.bitchord.data.sources.TrackMatcher.queries(target)) {
            val candidates = api.searchTracks(query, 10)
                .map { com.music.bitchord.data.spotify.SpotifyHomeSource.songFor(it) }
            com.music.bitchord.data.sources.TrackMatcher.bestOrSameArtist(candidates, target)?.let {
                return it.videoId.removePrefix(com.music.bitchord.data.model.SPOTIFY_ROW_PREFIX)
            }
        }
        return null
    }

    /**
     * [songs] as YouTube Music rows, for a YouTube playlist: an Apple, Spotify
     * or device row is found on YouTube by name. Rows YouTube does not have
     * are handed back beside them.
     */
    fun songsForYouTube(songs: List<Song>, onDone: (rows: List<Song>, missing: List<Song>) -> Unit) {
        viewModelScope.launch {
            val ids = withContext(Dispatchers.IO) { songs.map { youtubeIdFor(it) } }
            val rows = songs.zip(ids).mapNotNull { (song, id) ->
                id?.let { song.copy(videoId = it, setVideoId = null, localUri = null, localPath = null) }
            }
            onDone(rows, songs.filterIndexed { index, _ -> ids[index] == null })
        }
    }

    private suspend fun youtubeIdFor(song: Song): String? {
        if (song.localUri == null && YOUTUBE_ID.matches(song.videoId)) return song.videoId
        if (com.music.bitchord.data.RatingTarget.isRowId(song.videoId)) {
            return com.music.bitchord.data.RatingTarget.resolve(song)
        }
        val target = com.music.bitchord.data.sources.TrackMatcher.targetOf(song)
        if (target.title.isBlank()) return null
        for (query in com.music.bitchord.data.sources.TrackMatcher.queries(target)) {
            val candidates = YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
                .mapNotNull { it.songOrNull() }
            com.music.bitchord.data.sources.TrackMatcher.bestOrSameArtist(candidates, target)?.let { return it.videoId }
        }
        return null
    }

    /**
     * Adds every track of a release — an album, a playlist — to the playlists
     * the picker ticked.
     *
     * A release is a hundred tracks at a time, and YouTube's edit endpoint
     * takes them in batches of fifty, so a long release is sent in several
     * batches. One playlist at a time: a burst of parallel edits is exactly
     * what the endpoint answers with a rate limit.
     *
     * The tracks the playlist already has are left out. YouTube has no
     * objection to a duplicate row, and a copy of one playlist inside another
     * is not what anyone meant.
     */
    fun addSongsToPlaylists(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (playlistsAdded: Int, tracksAdded: Int, alreadyThere: Int, failed: Int) -> Unit =
            { _, _, _, _ -> },
    ) {
        if (!requireSignIn() || playlists.isEmpty() || songs.isEmpty()) return
        viewModelScope.launch {
            val outcomes = playlists.map { addReleaseTo(it, songs) }
            onResult(
                outcomes.count { it.first == AddOutcome.ADDED },
                outcomes.sumOf { it.second },
                outcomes.count { it.first == AddOutcome.ALREADY_THERE },
                outcomes.count { it.first == AddOutcome.FAILED },
            )
        }
    }

    /**
     * Files a release into one playlist, and says how many tracks went in.
     */
    private suspend fun addReleaseTo(playlist: UserPlaylist, songs: List<Song>): Pair<AddOutcome, Int> {
        val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
            ?.songs as? UiState.Success)?.data
        val known = openSongs
            ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
        val existing = known?.mapNotNull { it.videoId }?.toSet()
        val ids = songs.mapNotNull { it.videoId }
            .filter { id -> existing == null || id !in existing }
            .distinct()
        if (ids.isEmpty()) return AddOutcome.ALREADY_THERE to 0
        var failed = false
        val addedIds = mutableListOf<String>()
        ids.chunked(ADD_TO_PLAYLIST_BATCH).forEach { batch ->
            val result = YtMusicRepository.addToPlaylist(playlist.playlistId, batch)
            if (result.isFailure) {
                failed = true
            } else {
                addedIds += batch
            }
        }
        libraryStale = true
        // The playlist's own page may be open behind the picker.
        appendToOpenPlaylist(
            playlist.browseId,
            songs.filter { it.videoId in addedIds.toSet() },
        )
        // A playlist that was downloaded whole is a promise about a moving
        // thing: these tracks are now part of it, so they belong on the device
        // too.
        com.music.bitchord.download.DownloadedPlaylistSync.refresh(
            getApplication(),
            playlist.browseId,
            force = true,
        )
        return (if (failed) AddOutcome.FAILED else AddOutcome.ADDED) to addedIds.size
    }

    private suspend fun addOne(playlist: UserPlaylist, song: Song): AddOutcome {
        val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
            ?.songs as? UiState.Success)?.data
        val known = openSongs
            ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
        if (known?.any { it.videoId == song.videoId } == true) return AddOutcome.ALREADY_THERE
        return YtMusicRepository.addToPlaylist(playlist.playlistId, listOf(song.videoId)).fold(
            onSuccess = { added ->
                libraryStale = true
                // The playlist's page may be open behind the picker — it is
                // reachable from a row's own menu on it — so the track goes
                // into it for the same reason [addSuggestedSong] does.
                appendToOpenPlaylist(playlist.browseId, song, added[song.videoId])
                // A playlist that was downloaded whole is a promise about a
                // moving thing: this track is now part of it, so it belongs on
                // the device too. Looked at now rather than at the next
                // scheduled pass, because this is the moment the listener
                // knows it happened.
                com.music.bitchord.download.DownloadedPlaylistSync.refresh(
                    getApplication(),
                    playlist.browseId,
                    force = true,
                )
                AddOutcome.ADDED
            },
            onFailure = { AddOutcome.FAILED },
        )
    }

    /**
     * Creates a playlist, seeded with [song] when the flow started from a
     * track's menu — one request, so it can't half-succeed into an empty
     * playlist the user has to add to again.
     */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) {
        if (!requireSignIn()) return
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        viewModelScope.launch {
            YtMusicRepository.createPlaylist(
                title = name,
                privacy = privacy,
                videoIds = listOfNotNull(song?.videoId),
            ).fold(
                onSuccess = { playlistId ->
                    // Nothing to look up for a playlist this account has just
                    // made: it is the owner by construction, so its card is
                    // editable the moment it appears rather than one request
                    // after someone holds it.
                    setPlaylistOwned("VL$playlistId", true)
                    libraryStale = true
                    val created = UserPlaylist(
                        playlistId = playlistId,
                        title = name,
                        // Only what this request itself establishes. Both
                        // surfaces that draw it leave a blank one out, so an
                        // unseeded playlist gets a card of just its name rather
                        // than a guess at what the feed will call it.
                        subtitle = if (song != null) "1 song" else "",
                        thumbnailUrl = song?.thumbnailUrl,
                    )
                    // Drawn from what was just sent rather than waited for: the
                    // library feed does not have this playlist yet, and the
                    // fetch that used to run here answered without it — see
                    // [editPlaylistShelf]. Leads the shelf because it is the
                    // newest, which is the order the feed itself comes in.
                    _playlists.value = listOf(created) +
                        _playlists.value.filterNot { it.playlistId == created.playlistId }
                    editPlaylistShelf { items ->
                        listOf(
                            ShelfItem(
                                title = created.title,
                                subtitle = created.subtitle,
                                thumbnailUrl = created.thumbnailUrl,
                                videoId = null,
                                browseId = created.browseId,
                            ),
                        ) + items.filterNot { it.browseId == created.browseId }
                    }
                },
                onFailure = {},
            )
        }
    }

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** [savedLocally] is true when the playlist went to this device, not YouTube Music. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        viewModelScope.launch {
            if (authStore.isSignedIn) {
                val initialBatch = videoIds.take(50)
                YtMusicRepository.createPlaylist(
                    title = name,
                    privacy = privacy,
                    videoIds = initialBatch,
                ).fold(
                    onSuccess = { playlistId ->
                        if (videoIds.size > 50) {
                            videoIds.drop(50).chunked(50).forEach { chunk ->
                                YtMusicRepository.addToPlaylist(playlistId, chunk)
                            }
                        }
                        setPlaylistOwned("VL$playlistId", true)
                        libraryStale = true
                        val created = UserPlaylist(
                            playlistId = playlistId,
                            title = name,
                            subtitle = "${videoIds.size} songs",
                            thumbnailUrl = null,
                        )
                        _playlists.value = listOf(created) +
                            _playlists.value.filterNot { it.playlistId == created.playlistId }
                        editPlaylistShelf { items ->
                            listOf(
                                ShelfItem(
                                    title = created.title,
                                    subtitle = created.subtitle,
                                    thumbnailUrl = created.thumbnailUrl,
                                    videoId = null,
                                    browseId = created.browseId,
                                ),
                            ) + items.filterNot { it.browseId == created.browseId }
                        }
                        onResult?.invoke(created.browseId, created.title, false)
                    },
                    onFailure = {
                        val local = com.music.bitchord.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
                        onResult?.invoke(local.browseId, local.title, true)
                    },
                )
            } else {
                val local = com.music.bitchord.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
                onResult?.invoke(local.browseId, local.title, true)
            }
        }
    }

    /**
     * Drops [song] from the playlist page it is being read on, and takes the
     * row out from under the reader rather than waiting for a re-fetch.
     */
    fun removeFromPlaylist(browseId: String, song: Song) {
        val setVideoId = song.setVideoId ?: return
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        viewModelScope.launch {
            YtMusicRepository.removeFromPlaylist(
                playlistId,
                listOf(setVideoId to song.videoId),
            ).fold(
                onSuccess = {
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        val songs = (page.songs as? UiState.Success)?.data
                        if (page.browseId != browseId || songs == null) {
                            page
                        } else {
                            page.copy(
                                songs = UiState.Success(
                                    songs.filterNot { it.setVideoId == setVideoId },
                                ),
                            )
                        }
                    }
                },
                onFailure = {},
            )
        }
    }

    /**
     * Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested
     * for: out of that section, and into the track list above it.
     *
     * Both halves, because either alone is a worse answer than doing nothing.
     * Only removing it — which is what this used to do — reads as the track
     * having been discarded rather than added: it leaves the Suggested list and
     * turns up nowhere, and the playlist it was added to looks unchanged until
     * the page is closed and reopened. Only adding it would leave YouTube still
     * suggesting a track that is now in the playlist.
     *
     * The row goes in complete, per-entry id included, because
     * [YtMusicRepository.addToPlaylist] reports the one it was just filed
     * under — so "Remove from this playlist" works on it immediately rather
     * than after a re-fetch. A response that named no id still adds the row;
     * it just can't offer to take it back out yet.
     */
    fun addSuggestedSong(browseId: String, song: Song) {
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        viewModelScope.launch {
            YtMusicRepository.addToPlaylist(playlistId, listOf(song.videoId)).fold(
                onSuccess = { added ->
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != browseId) {
                            page
                        } else {
                            page.copy(
                                suggestedSongs = page.suggestedSongs
                                    .filterNot { it.videoId == song.videoId },
                            )
                        }
                    }
                    appendToOpenPlaylist(browseId, song, added[song.videoId])
                    // Same promise as the picker above: a playlist downloaded
                    // whole keeps up with what is added to it.
                    com.music.bitchord.download.DownloadedPlaylistSync.refresh(
                        getApplication(),
                        browseId,
                        force = true,
                    )
                },
                onFailure = {},
            )
        }
    }

    /**
     * Puts [song] at the end of the playlist page at [browseId], if that page
     * is open — where YouTube itself puts it, so the order survives the next
     * fetch.
     *
     * An empty playlist counts as open: it renders as an empty-state message, and the
     * first track added to one has to replace that message rather than be
     * dropped for want of a list to join. Only that message, though — any other
     * error is a page that failed to load, whose real contents are unknown, and
     * answering it with a one-track listing would be a playlist invented out of
     * a network failure. A page still loading is left alone too: the fetch in
     * flight is newer than this and will land with the addition already in it.
     */
    private fun appendToOpenPlaylist(browseId: String, song: Song, setVideoId: String?) {
        appendToOpenPlaylist(browseId, listOf(song.copy(setVideoId = setVideoId)))
    }

    /**
     * Puts tracks into the playlist's page if it is open, so the page behind
     * the picker shows what the picker just did.
     */
    private fun appendToOpenPlaylist(browseId: String, added: List<Song>) {
        if (added.isEmpty()) return
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) return@map page
            val songs = when (val state = page.songs) {
                is UiState.Success -> state.data
                is UiState.Error -> if (state.message == text(R.string.no_tracks_here)) emptyList() else return@map page
                UiState.Loading -> return@map page
            }
            // Already there — a track added twice is two real entries on
            // YouTube's side, but a duplicate row from a double tap is not
            // something the user asked for.
            val fresh = added.filter { song -> songs.none { it.videoId == song.videoId } }
            if (fresh.isEmpty()) return@map page
            page.copy(
                songs = UiState.Success(
                    songs + fresh.map { song ->
                        song.copy(thumbnailUrl = song.thumbnailUrl ?: page.thumbnailUrl)
                    },
                ),
            )
        }
    }

    /**
     * Renames a playlist, and says so everywhere it is named — see
     * [setPlaylistTitle]. Renaming is nearly always done from the playlist's
     * own page or its card, so there is always something on screen still
     * showing the old name.
     */
    fun renamePlaylist(playlist: UserPlaylist, title: String) {
        if (!requireSignIn()) return
        val name = title.trim()
        if (name.isBlank() || name == playlist.title) return
        viewModelScope.launch {
            YtMusicRepository.renamePlaylist(playlist.playlistId, name).fold(
                onSuccess = {
                    setPlaylistTitle(playlist, name)
                    libraryStale = true
                },
                onFailure = {},
            )
        }
    }

    /**
     * The playlist's entries as they stand on YouTube, for the reorder sheet —
     * see [YtMusicRepository.playlistEntries] for why not the open page's list.
     */
    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) {
        if (!requireSignIn()) return onResult(Result.failure(IllegalStateException("signed out")))
        viewModelScope.launch {
            onResult(YtMusicRepository.playlistEntries(playlist.browseId))
        }
    }

    /**
     * Saves a new running order for [playlist], sent as the fewest moves that
     * get from [original] to [reordered], and puts the open page — if this
     * playlist's is — into that order straight away rather than after a
     * re-fetch the feed may answer with the old order.
     */
    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!requireSignIn()) return onResult(false)
        viewModelScope.launch {
            YtMusicRepository.reorderPlaylist(
                playlist.playlistId,
                current = original.mapNotNull { it.setVideoId },
                target = reordered.mapNotNull { it.setVideoId },
            ).fold(
                onSuccess = {
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != playlist.browseId || page.songs !is UiState.Success) {
                            page
                        } else {
                            page.copy(songs = UiState.Success(reordered.withArtwork(page.thumbnailUrl)))
                        }
                    }
                    onResult(true)
                },
                onFailure = { onResult(false) },
            )
        }
    }

    fun deletePlaylist(playlist: UserPlaylist) {
        if (!requireSignIn()) return
        viewModelScope.launch {
            YtMusicRepository.deletePlaylist(playlist.playlistId).fold(
                onSuccess = {
                    _playlists.value = _playlists.value
                        .filterNot { it.playlistId == playlist.playlistId }
                    // The card in the library tab, which is the surface the
                    // deletion was almost certainly ordered from — and which the
                    // re-fetch that used to stand in for this left in place; see
                    // [editPlaylistShelf].
                    editPlaylistShelf { items ->
                        items.filterNot { it.browseId == playlist.browseId }
                    }
                    // Its page may be the one open; a deleted playlist has
                    // nothing left to show.
                    _detailStack.value = _detailStack.value
                        .filterNot { it.browseId == playlist.browseId }
                    libraryStale = true
                },
                onFailure = {},
            )
        }
    }

    /**
     * Whether [browseId] is a playlist this account can be asked to edit.
     *
     * Only ever yes for a playlist [playlistOwned] has confirmed the account
     * made. "In this account's library" is not the same thing and cannot stand
     * in for it: `FEmusic_liked_playlists` lists a playlist saved from someone
     * else in exactly the shape it lists one this account created, so a lookup
     * in [playlists] alone called a stranger's playlist editable and the menus
     * offered Rename and Delete on it — neither of which YouTube would have
     * honoured.
     *
     * Strict rather than permissive-until-proven, so that every surface gives
     * the same answer for the same playlist. The permissive version was right on
     * a playlist's own page — where the page load supplies the answer — and
     * wrong on a card until that page had been opened once, which is a menu that
     * changes its mind about what a playlist is depending on where it is held.
     */
    fun editablePlaylist(browseId: String?): UserPlaylist? {
        if (browseId == null || _playlistOwned.value[browseId] != true) return null
        return _playlists.value.firstOrNull { it.browseId == browseId }
    }

    /**
     * Which playlists in this account's library the account actually made, by
     * browse id — see
     * [com.music.bitchord.data.innertube.InnertubeParser.parsePlaylistOwned].
     * An id absent from the map is one nothing has asked about yet, which is not
     * the same as a no.
     *
     * Observable, because the answer routinely arrives after whatever wanted it
     * is already on screen: a card's menu opens with nothing fetched, and the
     * rows that depend on this appear as [resolvePlaylistOwnership] answers.
     */
    private val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    /**
     * Finds out who made the playlist at [browseId], if it isn't already known.
     *
     * Only the playlist's own page states this, so a surface that has no page —
     * a card in the library, a search result — has to ask for one. Which is why
     * this is on demand rather than swept up front: the alternative is a request
     * per playlist every time the library loads, for a question most of them
     * will never be asked.
     *
     * Silent about anything that isn't a playlist in this account's library.
     * Nothing else can be renamed or deleted whatever the answer, so asking
     * would be a request spent to rule out what was never on offer.
     */
    fun resolvePlaylistOwnership(browseId: String?) {
        if (!_signedIn.value || browseId == null) return
        if (browseId in _playlistOwned.value || browseId in ownershipInFlight) return
        if (_playlists.value.none { it.browseId == browseId }) return
        ownershipInFlight += browseId
        viewModelScope.launch {
            YtMusicRepository.playlistOwned(browseId).onSuccess { owned ->
                if (owned != null) setPlaylistOwned(browseId, owned)
            }
            // Released either way. A failed lookup that stayed marked would
            // never be retried, leaving Rename off the user's own playlist for
            // the rest of the session over one dropped request.
            ownershipInFlight -= browseId
        }
    }

    /** Guards against a second lookup while the first is still out. */
    private val ownershipInFlight = mutableSetOf<String>()

    private fun setPlaylistOwned(browseId: String, owned: Boolean) {
        _playlistOwned.value = _playlistOwned.value + (browseId to owned)
    }


    /**
     * Guards every account write. All of them are signed-in-only, and the UI
     * hides them for guests — this is the backstop for a session that expired
     * between the menu opening and the tap.
     */
    private fun requireSignIn(): Boolean = _signedIn.value

    /**
     * Whether the library needs re-fetching. Set by every write above and
     * acted on when the tab is next opened, for the same reason [homeStale]
     * exists: rearranging a page under whoever is reading it is worse than
     * showing it a moment out of date.
     */
    private var libraryStale = false

    /** Call when the library tab becomes visible. */
    fun onLibraryShown() {
        // With Apple in the provider combination the page is Apple's library:
        // the listener's own playlists, read through the installed manifest.
        if (AppSettings.appleSourceSelected) {
            val needed = libraryStale || _appleLibrary.value !is UiState.Success
            if (needed) {
                libraryStale = false
                loadAppleLibrary()
            }
            return
        }
        loadPlaylists()
        if (!libraryStale) return
        libraryStale = false
        if (_library.value is UiState.Success) refresh(Feed.LIBRARY)
    }

    /**
     * Apple's pages, asked for again whenever the app comes back.
     *
     * Apple Music re-queries Listen Now each time its page comes up, showing
     * the copy it has while the new one arrives (ListenNowViewModel,
     * shouldEmitExpiredResponse). Here a page read hours ago stayed exactly
     * as it was until pulled down, so Apple's changes (a new feature card, a
     * reordered shelf) never showed. Pages already open are refreshed in
     * place; the addon's own cache (ten minutes at most, and Apple's next
     * update time for Home) decides whether anything new is fetched.
     */
    private var lastForegroundRefresh = 0L
    private val foregroundRefresh = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
            val now = android.os.SystemClock.elapsedRealtime()
            val first = lastForegroundRefresh == 0L
            if (!first && now - lastForegroundRefresh < FOREGROUND_REFRESH_GAP_MS) return
            lastForegroundRefresh = now
            // The first start is the app opening: every page loads anyway.
            if (first) return
            if (AppSettings.providerAxes.value.ui != MusicProvider.APPLE) return
            if (_home.value is UiState.Success) refresh(Feed.HOME)
            if (_appleBrowse.value is UiState.Success) loadAppleBrowse()
            if (_appleRadio.value is UiState.Success) refresh(Feed.EXPLORE)
        }
    }

    init {
        com.music.bitchord.util.MemoryPressure.register(onMemoryPressure)
        // Absent in plain JVM tests, which have no app process to watch.
        runCatching { androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(foregroundRefresh) }
    }

    override fun onCleared() {
        com.music.bitchord.util.MemoryPressure.unregister(onMemoryPressure)
        runCatching { androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.removeObserver(foregroundRefresh) }
        super.onCleared()
    }


    init {
        // A Spotify session opens on Spotify's catalogue. The listener chose
        // that provider, and the search tab answering from another catalogue
        // is a surprise; the switcher is still there to pick another.
        if (AppSettings.homeProvider.value == HomeProvider.SPOTIFY) {
            _searchSource.value = SearchSource.SPOTIFY
        }
        // The same for Apple: the source axis points at Apple's catalogue, so
        // the search tab opens on Apple's too. The others stay reachable from
        // the switcher, and Apple's own manifest decides whether it can answer
        // at all — a manifest that is not installed says so rather than
        // answering from somewhere else.
        if (AppSettings.providerAxes.value.source == MusicProvider.APPLE) {
            _searchSource.value = SearchSource.APPLE
        }
        // Moving Source off Apple in Providers takes the search tab off Apple
        // with it: Apple is searched only while it is the chosen source.
        viewModelScope.launch {
            AppSettings.providerAxes.collect {
                if (_searchSource.value == SearchSource.APPLE && !AppSettings.appleSourceSelected) {
                    setSearchSource(SearchSource.APPLE)
                }
            }
        }
        startSearchPipeline()
        startSuggestPipeline()
        startTypeaheadMediaPipeline()
        startLiveCataloguePipeline()
        startAppleTypingTopPipeline()
        startSearchCoversAhead()
        watchHomeShelfSettings()
        loadHome()
        // The podcasts page's own shelves, from the last launch, published
        // before the tab is even opened — so the page has something on it the
        // moment it is looked at. The catalogue is refreshed on every launch
        // all the same; this is only what the page is drawn from until the
        // fresh answer lands. See [PodcastShelfCache].
        publishCachedPodcastSections()
        // And refreshed, on every launch, whether or not the tab is opened.
        ensurePodcastSectionsFetched()
        // Explore is fetched when its tab (or Radio, which is built from the
        // same mood/genre page) is first shown. Loading it here put a second
        // network page and its artwork lookups on the wire before the home
        // feed had landed — for a page the listener might never open.
        if (_signedIn.value) {
            viewModelScope.launch {
                // With Apple as the source these YouTube reads are not what is
                // on screen, so Home and the first song go first.
                if (AppSettings.appleSourceSelected) delay(YOUTUBE_SIDE_LOADS_DELAY_MS)
                if (!_signedIn.value) return@launch
                loadLibrary()
                loadAccount()
                loadPlaylists()
            }
        }
        viewModelScope.launch {
            // drop(1): the current value is just the count so far, not a play.
            PlaybackTracker.registeredPlays.drop(1).collect { homeStale = true }
        }
        viewModelScope.launch {
            // Another Spotify session is another listener's Spotify home: the
            // page on screen (or a cached one still being read) is the last
            // session's, so the load is started again, which also retires any
            // restore or request still in flight for the old one. The chip goes
            // with it, since chips are the session's own.
            AppSettings.spotifySpdcToken.drop(1).collect {
                if (AppSettings.homeProvider.value == HomeProvider.SPOTIFY) {
                    homeFacet.value = ""
                    // loadHome keeps the header across a reload of the same
                    // session (the chips are the way back); this is another
                    // session, and the greeting and tiles were the last one's.
                    _homeHeader.value = null
                    loadHome()
                }
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == "local:all" }) {
                    reloadLocalDetail("local:all")
                }
            }
        }
        viewModelScope.launch {
            // Emptied from Settings while the folder sits open underneath.
            AudioCache.contentsChanged.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == CACHE_FOLDER_BROWSE_ID }) {
                    reloadLocalDetail(CACHE_FOLDER_BROWSE_ID)
                }
            }
        }
        viewModelScope.launch {
            AppSettings.webdavUrl.drop(1).collect {
                reloadRemoteDetail(com.music.bitchord.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
        viewModelScope.launch {
            combine(
                AppSettings.smbHost,
                AppSettings.smbShare,
                AppSettings.smbBasePath,
                AppSettings.smbUsername,
                AppSettings.smbPassword,
            ) { fields -> fields.toList() }
                .drop(1)
                .debounce(300)
                .collect { reloadRemoteDetail(com.music.bitchord.data.smb.SmbConfig.BROWSE_ID) }
        }
        viewModelScope.launch {
            // A leftover APK only means "Install Now" for the session that
            // downloaded it — see AppUpdateChecker.clearCache.
            AppUpdateChecker.clearCache(getApplication())
            // The first feed is the reason the app was opened; let it have the
            // network to itself rather than racing a release lookup.
            delay(3_000)
            // Releases are published on the public Appix-releases repository.
            // A phone that updates itself in the background ([AutoUpdater])
            // is never asked; only one that cannot gets the pop-up.
            // The update check itself runs on every start of the app; see
            // BitChordApp's start effect.
            // After the update lookup, so the update popup is the one that
            // lands first when both are due; the announcement waits for it.
            delay(2_500)
            AppAnnouncements.check(getApplication())
        }
    }

    /**
     * Whether a play has been registered since the home feed was last fetched.
     *
     * The feed leads with listening history, so it's out of date the moment a
     * track starts — but re-fetching there would rearrange the page under
     * whoever is reading it, and the tab is usually in the background anyway.
     * It's re-fetched when the tab is next opened instead.
     */
    private var homeStale = false

    /** Call when the home tab becomes visible. */
    fun onHomeShown() {
        if (!homeStale) return
        homeStale = false
        // A first load already in flight will pick the new play up by itself.
        if (_home.value is UiState.Success) refreshHomeRecents()
    }

    /**
     * Re-fetches only the Recents shelf, swapping it in place.
     *
     * The rest of Home stays exactly as it was, so a shelf someone was eyeing
     * doesn't vanish because a track started playing — and the whole feed
     * isn't fetched and parsed again to move one shelf.
     */
    private fun refreshHomeRecents() {
        // Apple's Recently Played shelf arrives inside Listen Now. Never prepend
        // a YouTube shelf to Apple's page or reorder it after a playback event.
        if (AppSettings.providerAxes.value.ui == MusicProvider.APPLE) return
        if (!_signedIn.value) return
        val identity = listenerKey()
        val generation = homeLoadGeneration.get()
        viewModelScope.launch {
            YtMusicRepository.homeRecentlyPlayed().onSuccess { shelf ->
                // A full load that started meanwhile fetches Recents itself.
                if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
            }
        }
    }

    private fun loadAccount() {
        val identity = listenerKey()
        viewModelScope.launch {
            val account = YtMusicRepository.account().getOrNull()
            if (identity != listenerKey()) return@launch
            _account.value = account
            // A channel picked in the in-app browser arrives as ids and nothing
            // else — the page's `ytcfg` never says what the channel is called.
            // The account menu, asked *as* that channel, answers with its name,
            // which is what the settings row needs to show.
            if (account != null && _selectedChannelKey.value != null) {
                _selectedChannelName.value = account.name
                val accountId = _activeAccountId.value
                val profileId = _activeProfileId.value
                val session = accountId?.let { id -> authStore.sessions.firstOrNull { it.accountId == id } }
                val updated = session?.let { saved -> saved.copy(
                    name = account.name, email = account.email,
                    profiles = saved.profiles.map { profile ->
                        if (profile.profileId == profileId) profile.copy(
                            name = account.name, handle = account.email, avatar = account.thumbnailUrl,
                        ) else profile
                    },
                ) }
                if (updated != null) {
                    authStore.upsertSession(updated, activate = false)
                    _googleAccounts.value = authStore.sessions
                }
            }
        }
    }

    /**
     * A feed that can be pulled down to refresh. Tracked per feed rather than
     * as one flag: a pull on Library while Home is still refreshing in the
     * background shouldn't leave the wrong tab showing a loader.
     */
    enum class Feed { HOME, EXPLORE, LIBRARY, PODCASTS }

    private val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    /**
     * Re-fetches [feed] in place. Unlike the `load*` entry points this leaves
     * the current content on screen rather than dropping back to the loading
     * state — a refresh that swapped the page for a spinner would be a worse
     * experience than the stale content it replaces.
     */
    fun refresh(feed: Feed) {
        if (feed in _refreshing.value) return
        val appleLibrary = feed == Feed.LIBRARY && AppSettings.appleSourceSelected
        // Google auth belongs to YouTube Library, not to an Apple addon session.
        if (feed == Feed.LIBRARY && !appleLibrary && !_signedIn.value) return
        val identity = listenerKey()
        if (feed == Feed.EXPLORE) exploreRequested = true
        _refreshing.value = _refreshing.value + feed
        viewModelScope.launch {
            try {
                when (feed) {
                    Feed.HOME -> refreshWholeApp(identity)
                    Feed.EXPLORE -> if (AppSettings.providerAxes.value.ui == MusicProvider.APPLE) {
                        fetchAppleRadio(refresh = true)
                    } else {
                        fetchExplore()
                    }
                    Feed.LIBRARY -> if (appleLibrary) {
                        refreshAppleLibrary()
                    } else {
                        fetchLibrary(identity, force = true)
                    }
                    Feed.PODCASTS -> {
                        fetchPodcasts()
                        ensurePodcastSectionsFetched(force = true)
                    }
                }
            } finally {
                _refreshing.value = _refreshing.value - feed
            }
        }
    }

    /**
     * Home pulled down reloads the app, not only Home (user, 2026-12-15): New,
     * Radio, Library, the stars and the search page are read again beside it,
     * each replacing what it shows as it lands. The circle turns until all of
     * them are in. A page that fails keeps what it had.
     */
    private suspend fun refreshWholeApp(identity: String?) = kotlinx.coroutines.supervisorScope {
        searchCache.evictAll()
        val apple = AppSettings.providerAxes.value.ui == MusicProvider.APPLE
        launch { refreshHome(identity) }
        if (apple) {
            launch { fetchAppleBrowse(refresh = true) }
            launch { fetchAppleRadio(refresh = true) }
            loadAppleGenres()
        } else if (exploreRequested) {
            launch { fetchExplore() }
        }
        if (AppSettings.appleSourceSelected) {
            launch { refreshAppleLibrary() }
            refreshAppleFavourites(force = true)
        } else if (_signedIn.value) {
            launch { fetchLibrary(identity, force = true) }
        }
        if (podcastsRequested) launch { fetchPodcasts() }
    }

    fun loadExplore() {
        exploreRequested = true
        _explore.value = UiState.Loading
        viewModelScope.launch { fetchExplore() }
    }

    /**
     * The Radio page's own load, under Apple's look.
     *
     * Apple's stations are read when the tab is first shown, the same way
     * YouTube's explore page is — a network page nobody may open should not
     * be on the wire before the home feed has landed.
     */
    fun loadRadio() {
        if (AppSettings.providerAxes.value.ui == MusicProvider.APPLE) {
            loadAppleRadio()
            return
        }
        loadExplore()
    }

    /**
     * Loads the radio page once, the first time the tab becomes visible.
     *
     * A later failure is left to the page's own Retry rather than re-read on
     * every tab switch — the same rule the explore page follows.
     */
    fun ensureRadioLoaded() {
        if (radioRequested) return
        radioRequested = true
        loadRadio()
    }

    private var radioRequested = false

    /** Loads the podcast feed, once; later failures wait for the page's Retry. */
    fun ensurePodcastsLoaded() {
        if (podcastsRequested) return
        loadPodcasts()
    }

    /** Re-reads the podcast feed from scratch, dropping the old shows. */
    fun loadPodcasts() {
        podcastsRequested = true
        _podcasts.value = UiState.Loading
        viewModelScope.launch {
            fetchPodcasts()
        }
        // The catalogue's own shelves, from the cache until the fresh answer
        // lands. Fetched at launch already, so this is usually a no-op.
        ensurePodcastSectionsFetched()
    }

    /**
     * The discoverable shelves as they were last read, off the disk.
     *
     * Published before anything is fetched, so the podcasts page has its
     * shelves from the first frame rather than after thirteen round trips to
     * Apple's catalogue. See [PodcastShelfCache] for why they are kept.
     */
    private fun publishCachedPodcastSections() {
        // Read and parsed on IO. This runs from the view model's init, which is
        // the app's first composition, and the cache is a JSON file of every
        // shelf and show: on the main thread it was a file read and a parse
        // ahead of the first frame, for a tab nobody has opened yet.
        viewModelScope.launch(Dispatchers.IO) {
            val cached = PodcastShelfCache.load(getApplication()) ?: return@launch
            // putIfAbsent: a show the fresh fetch has already stored is newer.
            cached.forEach { shelf -> shelf.shows.forEach { itunesShows.putIfAbsent(it.collectionId, it) } }
            val shelves = cached.toHomeShelves()
            if (shelves.isEmpty()) return@launch
            // Only into a page still waiting. The fresh fetch is started beside
            // this and publishes as each shelf lands; last launch's copy must
            // never overwrite one that already has.
            _podcastSections.compareAndSet(UiState.Loading, UiState.Success(shelves))
        }
    }

    private var podcastsRequested = false

    /** Whether the catalogue has already been asked for this launch. */
    private var podcastSectionsRequested = false

    /**
     * Reads the discoverable shelves from Apple's catalogue, once per launch
     * unless a refresh asks for them again.
     *
     * Started at launch rather than when the tab is opened, so the catalogue
     * is current by the time anybody looks at it — and so the page is never
     * waiting on thirteen searches while it is being read.
     */
    private fun ensurePodcastSectionsFetched(force: Boolean = false) {
        if (podcastSectionsRequested && !force) return
        podcastSectionsRequested = true
        viewModelScope.launch(Dispatchers.IO) { fetchPodcastSections() }
    }

    /** The title being looked for, or null for the whole catalogue. */
    private var audiobookQuery: String? = null

    /** Loads the catalogue, or narrows it to a title search. */
    fun loadAudiobooks(query: String? = null) {
        audiobookQuery = query?.takeIf { it.isNotBlank() }
        _audiobooks.value = UiState.Loading
        viewModelScope.launch {
            val state = runCatching { LibriVox.books(title = audiobookQuery) }.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.friendly()) },
            )
            _audiobooks.value = state
        }
    }

    /** Opens a book: its chapters, fetched from the same feed. */
    fun openAudiobook(book: Audiobook) {
        _audiobookChapters.value = UiState.Loading
        viewModelScope.launch {
            val state = runCatching { LibriVox.chapters(book.id) }.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.friendly()) },
            )
            _audiobookChapters.value = state
        }
    }

    /** Re-reads the chapters of the open book. */
    fun reloadAudiobookChapters(bookId: String) {
        openAudiobook(Audiobook(id = bookId, title = "", author = "", coverUrl = null, language = null, totalSeconds = null, sectionCount = 0, genres = emptyList()))
    }

    private suspend fun fetchPodcasts() {
        val state = YtMusicRepository.podcastShows().fold(
            onSuccess = { UiState.Success(it) },
            onFailure = { UiState.Error(it.friendly()) },
        )
        _podcasts.value = state
    }

    /**
     * Builds the discoverable shelves for the podcasts page: a "Recommended"
     * shelf plus one shelf per browse category, each filled with the top
     * shows the Apple Podcasts catalogue returns for that category.
     *
     * All thirteen searches run at once rather than one after another. They
     * are independent — a category shelf does not need the recommendation
     * shelf's answer — and running them in a line meant the last shelf waited
     * for twelve round trips before it could be drawn, which read as a page
     * that had nothing on it. Each shelf is published the moment its own
     * search lands, so the page fills in as the answers arrive.
     *
     * What comes back is kept for the next launch: see [PodcastShelfCache].
     */
    private suspend fun fetchPodcastSections() {
        // The shelves already on screen stay there until a new one replaces
        // them. A refresh that empties the page first is worse than the stale
        // content it replaces.
        val searches = buildList {
            add("Recommended podcasts" to "podcast")
            ItunesPodcasts.CATEGORIES.forEach { (label, term) -> add(label to "$term podcast") }
        }
        val shelves = LinkedHashMap<String, List<ItunesShow>>()
        val lock = Mutex()
        coroutineScope {
            searches.forEach { (label, term) ->
                launch(Dispatchers.IO) {
                    val limit = if (label == "Recommended podcasts") 30 else 20
                    val shows = runCatching { ItunesPodcasts.search(term, limit = limit) }
                        .getOrDefault(emptyList())
                    if (shows.isEmpty()) return@launch
                    shows.forEach { itunesShows[it.collectionId] = it }
                    lock.withLock {
                        shelves[label] = shows
                        // Published as each shelf lands, in the order the
                        // shelves are declared — not in the order the answers
                        // happen to arrive.
                        _podcastSections.value = UiState.Success(
                            searches.mapNotNull { (name, _) ->
                                shelves[name]?.let { PodcastShelfCache.Shelf(name, it) }
                            }.toHomeShelves(),
                        )
                    }
                }
            }
        }
        PodcastShelfCache.save(
            getApplication(),
            shelves.map { (title, shows) -> PodcastShelfCache.Shelf(title, shows) },
        )
    }

    /** A show as a card on the podcasts page. */
    private fun ItunesShow.toShelfItem() = ShelfItem(
        title = name,
        subtitle = artist,
        thumbnailUrl = artworkUrl,
        videoId = null,
        browseId = "itunes:$collectionId",
    )

    private fun ItunesShow.toPodcastBrowse() = SearchResult.Browse(
        BrowseItem(            browseId = "itunes:$collectionId",
            title = name,
            subtitle = artist.ifBlank { genre.orEmpty() },
            thumbnailUrl = artworkUrl,
            type = BrowseType.PODCAST,
        )
    )

    /**
     * Fetches Explore once, the first time a tab that shows it becomes
     * visible. A later failure is left to the page's own Retry rather than
     * re-fetched on every tab switch.
     */
    fun ensureExploreLoaded() {
        if (exploreRequested) return
        loadExplore()
    }

    private var exploreRequested = false

    private suspend fun fetchExplore() {
        val state = YtMusicRepository.moodAndGenres().fold(
            onSuccess = { sections ->
                if (sections.isEmpty()) {
                    UiState.Error(text(R.string.nothing_to_explore))
                } else {
                    UiState.Success(sections)
                }
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
        _explore.value = state
        (state as? UiState.Success)?.data?.let(::loadMoodGenreArtwork)
    }

    /**
     * Category buttons do not carry thumbnails themselves. Resolve a small
     * number at a time from the shelves they open, so the grid gains real art
     * without saturating the browse client or delaying the category list.
     */
    private fun loadMoodGenreArtwork(sections: List<MoodGenreSection>) {
        viewModelScope.launch {
            val limiter = Semaphore(4)
            coroutineScope {
                sections.flatMap(MoodGenreSection::items).forEach { item ->
                    launch {
                        val artwork = limiter.withPermit {
                            YtMusicRepository.moodGenreArtwork(item.browseId, item.params).getOrNull()
                        } ?: return@launch
                        val current = (_explore.value as? UiState.Success)?.data ?: return@launch
                        _explore.value = UiState.Success(current.map { section ->
                            section.copy(items = section.items.map { currentItem ->
                                if (currentItem.browseId == item.browseId && currentItem.params == item.params) {
                                    currentItem.copy(thumbnailUrl = artwork)
                                } else {
                                    currentItem
                                }
                            })
                        })
                    }
                }
            }
        }
    }

    fun openMoodGenre(item: MoodGenre) {
        _selectedMoodGenre.value = item
        _moodGenreShelves.value = UiState.Loading
        viewModelScope.launch {
            _moodGenreShelves.value = YtMusicRepository.moodGenreShelves(item.browseId, item.params).fold(
                onSuccess = { shelves ->
                    if (shelves.isEmpty()) UiState.Error(text(R.string.nothing_to_explore))
                    else UiState.Success(shelves)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
        }
    }

    fun closeMoodGenre(): Boolean {
        if (_selectedMoodGenre.value == null) return false
        _selectedMoodGenre.value = null
        return true
    }

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() {
        if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
    }

    init {
        // The network coming back is the other moment the Apple pages may be
        // short of their catalogue: at launch the addon is often asked before
        // Wi-Fi is up, the lookup fails, and Home drew only what was on the
        // device. Retry whatever was drawn without Apple's answer.
        viewModelScope.launch {
            AppSettings.networkRecovered.collect {
                val locator = com.music.bitchord.data.apple.AppleManifestLocator
                locator.recheck()
                if (locator.isInstalledKnown() == true && _home.value !is UiState.Error) return@collect
                locator.invalidate()
                if (!locator.isInstalled()) return@collect
                loadHome()
                if (_appleLibrary.value is UiState.Error) loadAppleLibrary()
                if (_appleRadio.value is UiState.Error) loadAppleRadio()
                if (_appleBrowse.value is UiState.Error) loadAppleBrowse(refresh = true)
            }
        }
        // Adding (or switching on) the Apple Music addon used to leave Home,
        // Library, Radio and New on "Install an Apple Music manifest" until
        // Retry was tapped. A change to the enabled addons now clears the
        // manifest lookup and reloads whichever Apple page had given up.
        viewModelScope.launch {
            com.music.bitchord.data.sources.SourceRegistry.configs
                .map { configs ->
                    configs.filter { it.enabled && it.baseUrl.isNotBlank() }.map { it.baseUrl }.toSet()
                }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
                    if (_home.value is UiState.Error) loadHome()
                    if (_appleLibrary.value is UiState.Error) loadAppleLibrary()
                    if (_appleRadio.value is UiState.Error) loadAppleRadio()
                    if (_appleBrowse.value is UiState.Error) loadAppleBrowse(refresh = true)
                }
        }
    }

    fun loadHome() {
        val identity = listenerKey()
        val generation = homeLoadGeneration.incrementAndGet()
        val appleHome = AppSettings.providerAxes.value.ui == MusicProvider.APPLE
        // Apple reloads are atomic: the last valid page stays visible until a
        // nonempty replacement arrives. Other providers retain their existing
        // progressive-loading lifecycle.
        if (!appleHome || _home.value !is UiState.Success) _home.value = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        if (!appleHome) {
            _homeShelfTitles.value = emptyList()
            _homeQuickPicksItems.value = emptyList()
            _homeRaw.value = emptyList()
            homeCachedRaw = null
            _homeShowingCached.value = false
        }
        // The header is *kept* while the page reloads. The chips in it are the
        // way back to the whole feed: a page that hid them while it loaded —
        // and again when the load failed — left a listener who had narrowed the
        // page stuck in the narrowed page. Only a change of provider clears
        // it, because only then is it another provider's header.
        if (AppSettings.homeProvider.value != HomeProvider.SPOTIFY) {
            _homeHeader.value = null
        }
        _homeLoadingMore.value = false
        _homeRecentlyPlayedLoading.value = _signedIn.value
        // The core feed plus one browse per supplement. Recently played is left
        // out: it has its own skeleton at the head of the page rather than the
        // one at the tail.
        _homePendingShelves.value = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size

        // The catalogue decides what the page *is*: Spotify's own rows when
        // Spotify is chosen, YouTube Music's feed when it is. The YouTube
        // fan-out below is not something to run and then discard — a Spotify
        // home is built from Spotify's own rows, matched to playable tracks,
        // and pages no further. The two above counters are set for requests
        // this path never makes, so they are cleared rather than left to draw
        // skeletons that never fill.
        //
        // What plays next is not decided here: Flow, AutoPlay and "more like
        // this" are YouTube Music's whichever catalogue is chosen.
        // Last launch's page first, while this one is fetched. Only for the
        // whole page: a chip is a different question to Spotify, and the
        // whole page is not its answer.
        val cacheOwner = homeCacheOwner(identity)
        if (homeFacet.value.isEmpty()) restoreHomeCache(identity, generation, cacheOwner)
        // Apple's own recommendations, when the recommendation axis points at
        // Apple. This is the *algorithm* axis: Apple's rows are what Home
        // suggests, and they may still be played from any source — the source
        // axis is a separate question, answered separately.
        //
        // It is asked first, before the older single-catalogue setting: an
        // axis that names Apple is a newer promise than a setting that was
        // left on Spotify, and the page must not be Spotify's while the axes
        // say Apple's.
        if (appleHome) {
            _homePendingShelves.value = 0
            _homeRecentlyPlayedLoading.value = false
            loadAppleHome(identity, generation, cacheOwner)
            return
        }
        if (AppSettings.homeProvider.value == HomeProvider.SPOTIFY) {
            _homePendingShelves.value = 0
            _homeRecentlyPlayedLoading.value = false
            loadSpotifyHome(identity, generation, cacheOwner)
            return
        }
        // When the cached page gives way to the fresh one: once the core feed
        // is in, and Recents too when there is one coming, so the swap lands
        // a page with its lead shelf rather than one waiting on a skeleton.
        // A core feed that fails leaves the cached page up; a pull to refresh
        // is still there to try again. All of this runs on the main thread.
        var coreLanded = false
        var recentPending = _signedIn.value
        fun releaseWhenReady() {
            if (coreLanded && !recentPending) releaseHomeCache(identity, generation)
        }
        // Kept for the next launch once every first-page request has settled,
        // and only a page with the core feed in it: the supplements alone are
        // not the page the listener would want to open on.
        var outstanding = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size + (if (recentPending) 1 else 0)
        fun settled() {
            if (--outstanding == 0 && coreLanded) keepHomeCache(identity, generation, cacheOwner)
        }
        viewModelScope.launch {
            launch {
                try {
                    YtMusicRepository.home()
                        .onSuccess { feed ->
                            if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                            homeContinuation = feed.continuation
                            publishHomeShelves(feed.shelves)
                            coreLanded = true
                            releaseWhenReady()
                        }
                        .onFailure { failure ->
                            if (isCurrentHomeLoad(identity, generation) && _home.value !is UiState.Success) {
                                _home.value = UiState.Error(failure.friendly())
                            }
                        }
                } finally {
                    homeShelfRequestSettled(identity, generation)
                    settled()
                }
            }
            if (recentPending) {
                launch {
                    try {
                        YtMusicRepository.homeRecentlyPlayed()
                            .onSuccess { shelf ->
                                if (isCurrentHomeLoad(identity, generation)) {
                                    _homeRecentlyPlayedLoading.value = false
                                    shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
                                }
                            }
                            .onFailure {
                                if (isCurrentHomeLoad(identity, generation)) _homeRecentlyPlayedLoading.value = false
                            }
                    } finally {
                        recentPending = false
                        releaseWhenReady()
                        settled()
                    }
                }
            }
            YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                launch {
                    try {
                        YtMusicRepository.homeSupplement(browseId).onSuccess { shelves ->
                            if (isCurrentHomeLoad(identity, generation)) publishHomeShelves(shelves)
                        }
                    } finally {
                        homeShelfRequestSettled(identity, generation)
                        settled()
                    }
                }
            }
        }
    }

    /** The catalogue's name for [HomeFeedCache]: one kept page each. */
    private fun homeCatalogue(): String = when (AppSettings.providerAxes.value.ui) {
        MusicProvider.APPLE -> MusicProvider.APPLE.name
        MusicProvider.SPOTIFY -> HomeProvider.SPOTIFY.name
        MusicProvider.YOUTUBE -> HomeProvider.YOUTUBE.name
    }

    /**
     * Whose page a kept home page is: the listener, and on Spotify the Spotify
     * session as well, since a Spotify home is that account's whatever the
     * Google side is. [HomeFeedCache] stores only a hash of this, so the
     * cookie is never written down. Captured when a load starts, so a page is
     * kept under the session it was read with.
     */
    private fun homeCacheOwner(identity: String?): String {
        val listener = identity ?: "guest"
        if (AppSettings.providerAxes.value.ui != MusicProvider.SPOTIFY) return listener
        val spotify = AppSettings.spotifySpdcToken.value.ifBlank { "visitor" }
        return "$listener|spotify:$spotify"
    }

    /**
     * Draws last launch's page for this catalogue and listener, if one was kept.
     *
     * Read and parsed off the main thread. It is drawn only into a page that
     * is still this load's and still empty: a fresh answer that beat the disk
     * is newer, and must never be covered by an older one.
     */
    private fun restoreHomeCache(identity: String?, generation: Long, cacheOwner: String) {
        val catalogue = homeCatalogue()
        viewModelScope.launch {
            val kept = withContext(Dispatchers.IO) {
                HomeFeedCache.load(getApplication(), catalogue, cacheOwner)
            } ?: return@launch
            if (!isCurrentHomeLoad(identity, generation)) return@launch
            if (catalogue != homeCatalogue() || homeFacet.value.isNotEmpty()) return@launch
            // A fresh page is newer and must not be covered. Apple's valid
            // snapshot may still replace an early network error: stale content
            // is more useful than losing Home while no replacement is available.
            val appleError = AppSettings.providerAxes.value.ui == MusicProvider.APPLE &&
                _home.value is UiState.Error
            if ((_home.value !is UiState.Loading && !appleError) || _homeRaw.value.isNotEmpty()) {
                return@launch
            }
            val shelves = kept.shelves.withoutBlockedArtists()
            if (shelves.isEmpty()) return@launch
            homeCachedRaw = shelves
            _homeShowingCached.value = true
            if (AppSettings.homeProvider.value == HomeProvider.SPOTIFY) {
                kept.header?.let { _homeHeader.value = it }
            }
            publishHome()
        }
    }

    /**
     * Swaps the cached page for the fresh one, in one go.
     *
     * Not when nothing fresh has arrived: a page of last launch's shelves is
     * still better than an empty one.
     */
    private fun releaseHomeCache(identity: String?, generation: Long) {
        if (!isCurrentHomeLoad(identity, generation)) return
        if (homeCachedRaw == null || _homeRaw.value.isEmpty()) return
        homeCachedRaw = null
        _homeShowingCached.value = false
        publishHome()
    }

    /** Keeps the fresh page for the next launch, written off the main thread. */
    private fun keepHomeCache(identity: String?, generation: Long, cacheOwner: String) {
        if (!isCurrentHomeLoad(identity, generation)) return
        if (homeCachedRaw != null || homeFacet.value.isNotEmpty()) return
        val shelves = _homeRaw.value.takeIf { it.isNotEmpty() } ?: return
        val catalogue = homeCatalogue()
        val header = _homeHeader.value.takeIf { AppSettings.homeProvider.value == HomeProvider.SPOTIFY }
        viewModelScope.launch(Dispatchers.IO) {
            HomeFeedCache.save(getApplication(), catalogue, cacheOwner, HomeFeedCache.Snapshot(shelves, header))
        }
    }

    /**
     * [loadHome]'s Spotify half.
     *
     * Not a branch inside the YouTube fan-out, because the two catalogues
     * share none of it — not a request, not a continuation, not a shelf shape.
     * What they do share is the *page*: [publishHomeShelves] and everything
     * under it draw both, so a Spotify home gets the same skeleton, the same
     * blocked-artist filtering and the same cards as a YouTube one.
     *
     * Nothing here pages. YouTube's home is an endless continuation; Spotify's
     * is a fixed set of rows read once, so [homeContinuation] stays null and
     * scrolling to the bottom simply stops.
     */
    private fun loadSpotifyHome(identity: String?, generation: Long, cacheOwner: String) {
        homeContinuation = null
        val facet = homeFacet.value
        viewModelScope.launch {
            val outcome = runCatching { SpotifyHomeSource.page(facet) }.getOrNull()
            if (!isCurrentHomeLoad(identity, generation)) return@launch
            if ((outcome == null || outcome.isEmpty) && homeCachedRaw != null) {
                // Last launch's page is up, and it stays up: it is a page of
                // music, which the reason would not be. A pull to refresh asks
                // again.
                return@launch
            }
            if (outcome == null || outcome.isEmpty) {
                // The catalogue's own words for it. An empty Spotify home has
                // several unrelated causes — no token, a refused endpoint, a
                // feed read and found to hold no cards — and they need opposite
                // fixes, so the message names the one that happened instead of
                // saying "nothing to show" to all of them.
                _home.value = UiState.Error(outcome?.reason ?: "Spotify returned nothing to show")
                return@launch
            }
            _homeHeader.value = outcome.header
            // Spotify's page comes in one answer, so it replaces the cached one
            // whole, header and all — even a page that is all header.
            homeCachedRaw = null
            _homeShowingCached.value = false
            publishHomeShelves(outcome.shelves)
            if (outcome.shelves.isEmpty()) publishHeaderOnlyHome()
            keepHomeCache(identity, generation, cacheOwner)
        }
    }

    /**
     * Apple's own recommendations, as the home page.
     *
     * Apple's home is a fixed set of shelves read once — it does not page —
     * so nothing here waits for a continuation. Without an installed Apple
     * Music manifest there is no Apple catalogue to read, and the page says
     * so rather than showing another catalogue's rows under Apple's heading.
     */
    private fun loadAppleHome(identity: String?, generation: Long, cacheOwner: String) {
        homeContinuation = null
        viewModelScope.launch { readAppleHome(identity, generation, cacheOwner) }
    }

    /** Reads and atomically publishes Apple's complete Home page. */
    private suspend fun readAppleHome(
        identity: String?,
        generation: Long,
        cacheOwner: String,
        refresh: Boolean = false,
    ) {
        val handle = com.music.bitchord.data.apple.AppleSources.handle()
        if (!isCurrentHomeLoad(identity, generation)) return
        if (handle == null) {
            if ((_home.value as? UiState.Success)?.data.isNullOrEmpty()) {
                _home.value = UiState.Error(text(R.string.provider_apple_addon_needed))
            }
            return
        }
        com.music.bitchord.data.apple.AppleSources.home(handle, refresh = refresh)
            .onSuccess { shelves ->
                if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                if (shelves.isEmpty()) {
                    if ((_home.value as? UiState.Success)?.data.isNullOrEmpty()) {
                        _home.value = UiState.Error(text(R.string.apple_home_empty))
                    }
                    return@onSuccess
                }
                if (!refresh && appleHomeLiveGeneration == generation.toLong()) {
                    _homeShowingCached.value = false
                    return@onSuccess
                }
                _homeHeader.value = null
                // Replacement, not append/deduplicate: Apple's response is the
                // whole page, and two real groups may legitimately share a title.
                _homeRaw.value = shelves
                homeCachedRaw = null
                _homeShowingCached.value = false
                homeSeenTitles.clear()
                publishHome()
                keepHomeCache(identity, generation, cacheOwner)
            }
            .onFailure { failure ->
                if (!isCurrentHomeLoad(identity, generation)) return@onFailure
                // A failed reload never erases rows that are already drawn.
                if ((_home.value as? UiState.Success)?.data.isNullOrEmpty()) {
                    _home.value = UiState.Error(failure.friendly())
                }
            }
    }

    /**
     * The chip the listener picked.
     *
     * Spotify's feed is asked for again with the chip in force and the answer
     * replaces the page: the chip is not a filter over the shelves already
     * drawn, it is a different question to Spotify.
     *
     * Picking the chip that is already in force does nothing. The way back to
     * the whole page is the close button beside the chip, which is where
     * Spotify puts it — a chip that undid itself on a second tap would make
     * the row a toggle nobody could read the state of.
     */
    fun selectHomeChip(chip: String) {
        if (AppSettings.homeProvider.value != HomeProvider.SPOTIFY) return
        if (homeFacet.value == chip) return
        homeFacet.value = chip
        loadHome()
    }

    /** [refreshHome]'s Spotify half: the rows, read again rather than carried on. */
    private suspend fun refreshSpotifyHome(identity: String?) {
        // Captured before the request: a load that starts meanwhile is newer,
        // and this refresh must not keep its page under that load's name.
        val generation = homeLoadGeneration.get()
        val cacheOwner = homeCacheOwner(identity)
        val outcome = runCatching { SpotifyHomeSource.page(homeFacet.value) }.getOrNull() ?: return
        // A load that started meanwhile owns the page now; this answer is older.
        if (!isCurrentHomeLoad(identity, generation) || outcome.isEmpty) return
        homeSeenTitles.clear()
        _homeHeader.value = outcome.header
        _homeRaw.value = outcome.shelves
        homeCachedRaw = null
        _homeShowingCached.value = false
        publishHome()
        if (outcome.shelves.isEmpty()) publishHeaderOnlyHome()
        keepHomeCache(identity, generation, cacheOwner)
    }

    /**
     * A Spotify page that came as a header and nothing under it — tiles but
     * no shelves. [publishHome] draws nothing from an empty feed, which would
     * leave whatever was there before (a cached page, or the skeleton) under
     * the fresh header; the page is the header alone instead.
     */
    private fun publishHeaderOnlyHome() {
        _homeShelfTitles.value = emptyList()
        _homeQuickPicksItems.value = emptyList()
        _home.value = UiState.Success(emptyList())
    }

    /**
     * One of the parallel first-page requests has finished. Ignored once a newer
     * load has taken over, which has already reset the count for its own fan-out.
     */
    private fun homeShelfRequestSettled(identity: String?, generation: Long) {
        if (!isCurrentHomeLoad(identity, generation)) return
        _homePendingShelves.value = (_homePendingShelves.value - 1).coerceAtLeast(0)
    }

    private fun isCurrentHomeLoad(identity: String?, generation: Long) =
        identity == listenerKey() && generation == homeLoadGeneration.get()

    private fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val visible = shelves.withoutBlockedArtists()
        val existing = _homeRaw.value
        if (prepend) {
            // YouTube's core home can also contain a stale "Recently played"
            // shelf. The dedicated history endpoint wins and replaces it.
            val replacing = visible.map { it.title.lowercase(Locale.ROOT) }.toSet()
            homeSeenTitles.addAll(replacing)
            _homeRaw.value = visible + existing.filterNot { it.title.lowercase(Locale.ROOT) in replacing }
            publishHome()
            return
        }
        val added = visible.withoutRepeatsOf(existing)
            .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
        if (added.isNotEmpty()) {
            _homeRaw.value = existing + added
            publishHome()
        }
    }

    /**
     * Publishes the feed in the order the listener has set.
     *
     * The order and the hidden shelves are the listener's, and they are
     * carried out on the feed — the published list is the feed in that
     * order, not the feed with a new arrangement painted over it.
     */
    private fun publishHome() {
        val raw = homeCachedRaw ?: _homeRaw.value
        if (raw.isEmpty()) return
        val ordered = orderedHomeShelves(raw)
        _home.value = UiState.Success(ordered)
        CoversAhead.rows(getApplication(), ordered.map { it.items })
    }

    /**
     * The listener's order and their hidden shelves, carried out on the feed
     * the moment they change.
     *
     * A shelf moved to the top is moved in the feed, not in the drawing of
     * it: the page is the feed, and the feed is what the order says it is.
     */
    private fun watchHomeShelfSettings() {
        viewModelScope.launch {
            AppSettings.homeShelfOrder.collect { publishHome() }
        }
        viewModelScope.launch {
            AppSettings.hiddenHomeShelves.collect { publishHome() }
        }
    }

    /**
     * The order the shelves are published in.
     *
     * The listener's own order when they have set one — and it is the order
     * of the feed itself, not of the screen: a row moved to the top is
     * published at the top, so it is loaded there and it is the row the page
     * opens on. Without one, the account's lead row stays first and Quick
     * Picks rides second, which is where the Flow and Replay cards live.
     *
     * Hidden shelves are gone from the list altogether: not rendered, and not
     * carried along as a row of nothing.
     */
    private fun orderedHomeShelves(shelves: List<HomeShelf>): List<HomeShelf> {
        if (AppSettings.providerAxes.value.ui == MusicProvider.APPLE) {
            // Quick Picks and YouTube shelf customisation do not belong to
            // Apple's page. Its groups stay complete and in Apple's own order.
            _homeShelfTitles.value = shelves.map { it.title }
            _homeQuickPicksItems.value = emptyList()
            return shelves
        }
        // Exactly one quick-picks row, and it is there even when the feed
        // came without one: a page missing the row is a page whose first
        // load is a page without it.
        val ensured = shelves.withQuickPicks()
        val ordered = orderHomeShelves(ensured)
        // The editor's list follows the page's order: what the listener sees
        // in the editor is the page as it stands, not the feed before it.
        _homeShelfTitles.value = ordered.map { it.title }.distinct()
        // The row's songs are kept even when the row is hidden: hiding the
        // row on the page says nothing about the set behind it.
        _homeQuickPicksItems.value =
            ensured.firstOrNull { isQuickPicksShelfTitle(it.title) }?.items.orEmpty()
        val hidden = AppSettings.hiddenHomeShelves.value
        return ordered.filterNot { it.title in hidden }
    }

    /**
     * The order the shelves stand in.
     *
     * The listener's own order when they have set one — and it is the order
     * of the feed itself, not of the screen: a row moved to the top is
     * published at the top, so it is loaded there and it is the row the page
     * opens on. Without one, the quick-picks row is first and the feed's own
     * rows follow it in the feed's order.
     */
    private fun orderHomeShelves(shelves: List<HomeShelf>): List<HomeShelf> =
        orderHomeShelves(shelves, AppSettings.homeShelfOrder.value)


    /** Refreshes the core feed without blanking the current Play page first. */
    private suspend fun refreshHome(identity: String?) = coroutineScope {
        if (AppSettings.providerAxes.value.ui == MusicProvider.APPLE) {
            // Pulled down by hand: read from Apple, past the addon's own copy,
            // which may be hours old. It used to come back as it was.
            readAppleHome(identity, homeLoadGeneration.get(), homeCacheOwner(identity), refresh = true)
            return@coroutineScope
        }
        // Spotify's rows are read rather than continued, so a refresh is the
        // whole of what it does — see [refreshSpotifyHome].
        if (AppSettings.homeProvider.value == HomeProvider.SPOTIFY) {
            refreshSpotifyHome(identity)
            return@coroutineScope
        }
        // As in [refreshSpotifyHome]: kept only if no newer load has started.
        val generation = homeLoadGeneration.get()
        val cacheOwner = homeCacheOwner(identity)
        val recent = if (_signedIn.value) async { YtMusicRepository.homeRecentlyPlayed() } else null
        var coreLanded = false
        YtMusicRepository.home().onSuccess { feed ->
            // As in [refreshSpotifyHome]: a newer load owns the page.
            if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
            homeContinuation = feed.continuation
            homeSeenTitles.clear()
            val shelves = feed.shelves.withoutBlockedArtists().withoutRepeatsOf(emptyList())
                .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
            if (shelves.isNotEmpty()) {
                _homeRaw.value = shelves
                homeCachedRaw = null
                _homeShowingCached.value = false
                publishHome()
                coreLanded = true
            }
        }
        recent?.await()?.onSuccess { shelf ->
            if (isCurrentHomeLoad(identity, generation)) shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
        }
        // As in [loadHome]: only a page with the core feed in it is kept.
        if (coreLanded) keepHomeCache(identity, generation, cacheOwner)
    }

    /**
     * Called as the Home list nears its end. A no-op while a page is already
     * in flight, once the feed is exhausted, or before the first page has
     * loaded — [homeContinuation] covers all three by construction.
     *
     * The feed pages itself as the listener scrolls: that is what Home is for,
     * and YouTube's Home continuation is endless by design, so the page that
     * lands brings another set of generated Super Mixes with it. The screen
     * only asks for the next page once the tail is actually in view (see the
     * scroll trigger in the Home screen), which is what keeps it a listener
     * scrolling rather than the app asking and asking.
     */
    fun loadMoreHome() {
        fetchMoreHome()
    }

    private fun fetchMoreHome() {
        val token = homeContinuation ?: return
        if (_homeLoadingMore.value) return
        val identity = listenerKey()
        _homeLoadingMore.value = true
        viewModelScope.launch {
            YtMusicRepository.moreHome(token).onSuccess { feed ->
                if (identity == listenerKey()) {
                    val existing = _homeRaw.value
                    val added = feed.shelves.withoutBlockedArtists().withoutRepeatsOf(existing)
                        .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
                    // A page with nothing new signals the feed has looped back on
                    // itself rather than run dry with a token still attached —
                    // treat it the same as exhausted so scrolling can't spin here.
                    homeContinuation = feed.continuation.takeIf { added.isNotEmpty() }
                    if (added.isNotEmpty()) {
                        _homeRaw.value = existing + added
                        publishHome()
                    }
                }
            }
            if (identity == listenerKey()) _homeLoadingMore.value = false
        }
    }

    fun loadLibrary() {
        if (!_signedIn.value) return
        val identity = listenerKey()
        // Keep a page that is already on screen while the cache check runs.
        if (_library.value !is UiState.Success) _library.value = UiState.Loading
        viewModelScope.launch { fetchLibrary(identity) }
    }

    private suspend fun fetchLibrary(identity: String?, force: Boolean = false) {
        // Hearts before bytes: the persistent liked list seeds LikeState
        // instantly, so nothing waits on the network to read as liked.
        identity?.let { id ->
            withContext(Dispatchers.IO) { LikedCache.read(id) }?.let { cached ->
                LikeState.seedLiked(cached.mapTo(HashSet()) { it.videoId })
            }
        }
        val owner = identity ?: "guest"
        val cached = libraryCache?.takeIf {
            !force && it.owner == owner &&
                System.currentTimeMillis() - it.storedAt < LIBRARY_CACHE_TTL_MS
        }
        if (cached != null) {
            if (identity == listenerKey()) _library.value = UiState.Success(cached.page)
            return
        }
        val next = YtMusicRepository.library().fold(
            onSuccess = { page ->
                // Liked Music is published with just its first page on the tab;
                // the rest of the collection is synced into LikeState here, in
                // this ViewModel's scope, so it is cancelled with the screen and
                // a liked track past the first page still reads as liked.
                // The cache takes the first page now; the walk below appends
                // the rest as it lands, so a force-stop never loses the list.
                identity?.let { id ->
                    withContext(Dispatchers.IO) { LikedCache.write(id, page.likedSongs) }
                }
                page.likedContinuation?.let { token -> syncLikedMusic(identity, token) }
                if (page.isEmpty) {
                    UiState.Error(text(R.string.library_empty))
                } else {
                    val published = page.copy(likedContinuation = null)
                    libraryCache = LibraryCacheEntry(owner, published, System.currentTimeMillis())
                    UiState.Success(published)
                }
            },
            // A failed refresh keeps the page already there.
            onFailure = { failure ->
                (_library.value as? UiState.Success) ?: UiState.Error(failure.friendly())
            },
        )
        if (identity == listenerKey()) _library.value = next
    }

    /**
     * Follows Liked Music's continuation chain to exhaustion, seeding each
     * page's ids into [LikeState] so every liked track reads as liked.
     *
     * Scoped to [viewModelScope] — a re-fetch of the library cancels and
     * replaces it, and it dies with the screen. It only ever seeds ids, never
     * retaining the full songs for pages already behind the tab.
     *
     * [identity] is the listener this token belongs to, checked before every
     * page: [LikeState] is a single shared map, not scoped per account, so a
     * sync still in flight when the listener switches must stop rather than
     * go on seeding the old account's likes into the new one's session.
     */
    private fun syncLikedMusic(identity: String?, token: String) {
        likedSyncJob?.cancel()
        likedSyncJob = viewModelScope.launch {
            YtMusicRepository.syncLikedMusic(token) { next ->
                if (identity != listenerKey()) {
                    null
                } else {
                    YtMusicRepository.moreSongs(next).getOrNull()?.also { page ->
                        identity?.let { id ->
                            withContext(Dispatchers.IO) { LikedCache.mergeBottom(id, page.songs) }
                        }
                    }
                }
            }
        }
    }

    /**
     * The account's listening history.
     *
     * Loaded on each visit rather than cached: it is a page whose whole subject
     * is what happened most recently, and one that opened showing the state it
     * was in last time would be answering a different question. Guests get the
     * signed-out message straight away, since there is no account to have a
     * history on.
     */
    fun loadHistory() {
        if (!_signedIn.value) {
            _history.value = UiState.Error(text(R.string.history_sign_in_required))
            return
        }
        val identity = listenerKey()
        _history.value = UiState.Loading
        viewModelScope.launch {
            val next = YtMusicRepository.history().fold(
                onSuccess = { songs ->
                    if (songs.isEmpty()) UiState.Error(text(R.string.history_empty))
                    else UiState.Success(songs)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
            if (identity == listenerKey()) _history.value = next
        }
    }

    /** Recent searches, kept on device as rich entity records. */
    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    /**
     * Records a full entity payload in the history — used when the user taps
     * a suggestion, result row, or typeahead card so the recents list shows
     * real artwork and metadata instead of raw text.
     */
    fun recordEntity(entity: SearchHistoryEntity) = SearchHistory.record(entity)

    /**
     * Records a track entity from a search hit.
     * Checks _typeaheadResults first (live media while typing), then _results
     * (committed search). Falls back to recording the raw query if no song data
     * is available.
     */
    fun recordSearch() {
        val q = _query.value.trim()
        if (q.isEmpty()) return
        // Prefer typeahead results — they are live and always available while typing.
        val fromTypeahead = _typeaheadResults.value.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (fromTypeahead is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        if (fromTypeahead is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        // Fall back to committed search results.
        val topResult = (_results.value as? UiState.Success)?.data?.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (topResult is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else if (topResult is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else {
            // Fallback: record as a raw-text entity for backwards compatibility
            recordEntity(SearchHistoryEntity(
                id = "q:$q",
                title = q,
                subtitle = "",
                artworkUrl = null,
                entityType = EntityType.QUERY,
            ))
        }
    }

    /**
     * Runs a term the user picked out of a list rather than typed — a recent
     * search, or one of [suggestions] — and floats it to the top of the
     * history. Picking is as deliberate as submitting, so it searches on the
     * spot.
     *
     * Recording happens downstream via [recordSearch] when the user actually
     * interacts with a result (taps a song, album, or artist card), which
     * ensures the saved entity carries real artwork and metadata instead of
     * a blank placeholder.
     */
    fun searchFor(term: String) {
        val query = term.trim()
        if (query.isEmpty()) return
        _query.value = query
        _filter.value = SearchFilter.ALL
        searchSubmitted = true
        _suggestions.value = emptyList()
        _predictions.value = emptyList()
        _typeaheadResults.value = emptyList()
        recordQuery(query)
        runSearch()
    }

    private fun recordQuery(query: String) {
        recordEntity(
            SearchHistoryEntity(
                id = "q:$query",
                title = query,
                subtitle = "",
                artworkUrl = null,
                entityType = EntityType.QUERY,
            ),
        )
    }

    fun removeSearch(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    fun onQueryChange(newValue: String) {
        // The field also reports a moved caret, with the same words.
        val edited = newValue != _query.value
        _query.value = newValue
        if (newValue.isBlank()) {
            searchSubmitted = false
            _filter.value = SearchFilter.ALL
            newestRequestId.incrementAndGet()
            searchSession = null
            _searchLoadingMore.value = false
            _suggestions.value = emptyList()
            _predictions.value = emptyList()
            _typeaheadResults.value = emptyList()
            _results.value = null
            // The list is about to switch from search results to recent
            // searches (or the empty state) — without this it can keep
            // whatever scroll offset the results list was left at, landing
            // the new, much shorter list somewhere other than the top.
            _searchScrollReset.value += 1
            return
        }
        // Typing after a search (or a tab of it) begins a new one, and a new
        // search starts on All.
        if (searchSubmitted && edited) _filter.value = SearchFilter.ALL
        // Reset the submission gate so typeahead pipelines fire again.
        searchSubmitted = false
        // The last Top Results stay up until the next letter's arrive.
        val shown = _searchTop.value
        if (shown.query != newValue && shown.rows.isNotEmpty() &&
            (newValue.startsWith(shown.query, true) || shown.query.startsWith(newValue, true))
        ) {
            _searchTop.value = SearchTop(newValue, shown.rows, shown.order, settled = false)
        }
        // The Library source answers from the device on every keystroke (see
        // [libraryResults]); YouTube's completions have nothing to add to it.
        if (_searchSource.value == SearchSource.LIBRARY) return
        // One immutable term feeds the source-appropriate live pipeline. Only
        // YouTube shows its text completions; Apple and Spotify publish their
        // own media results after the short debounce below.
        suggestRequests.tryEmit(newValue)
    }

    /**
     * Commits the current query text: clears suggestions/typeahead, runs the
     * full search, and records the term in history for future recall.
     */
    fun submitSearch() {
        val q = _query.value.trim()
        if (q.isEmpty() || _searchSource.value == SearchSource.LIBRARY) return
        searchSubmitted = true
        _suggestions.value = emptyList()
        _predictions.value = emptyList()
        _typeaheadResults.value = emptyList()
        recordQuery(q)
        runSearch()
    }

    /**
     * Points the Search tab at YouTube Music or at the Local Music folder.
     *
     * The query carries over: whatever is in the field is answered again by
     * the source just picked, so flipping is a way to compare the two rather
     * than a reset.
     */
    fun setSearchSource(requested: SearchSource) {
        val source = SearchSource.allowed(requested)
        if (_searchSource.value == source) return
        _searchSource.value = source
        _suggestions.value = emptyList()
        _predictions.value = emptyList()
        _typeaheadResults.value = emptyList()
        _searchScrollReset.value += 1
        when (source) {
            SearchSource.LIBRARY -> loadLibrarySongs()
            SearchSource.YOUTUBE -> submitSearch()
            SearchSource.SPOTIFY, SearchSource.APPLE -> {
                // Neither catalogue offers Videos or Podcasts here; retaining
                // either would hide the selected pill and falsify the request.
                // Spotify has no music videos, stations, curators or Apple
                // genres; Apple has no videos or podcasts only.
                val unsupported = if (source == SearchSource.APPLE) {
                    _filter.value == SearchFilter.VIDEOS ||
                        _filter.value == SearchFilter.PODCASTS
                } else {
                    _filter.value == SearchFilter.VIDEOS ||
                        _filter.value == SearchFilter.PODCASTS ||
                        _filter.value == SearchFilter.MUSIC_VIDEOS ||
                        _filter.value == SearchFilter.STATIONS ||
                        _filter.value == SearchFilter.CURATORS ||
                        _filter.value == SearchFilter.GENRES
                }
                if (unsupported) {
                    _filter.value = SearchFilter.ALL
                }
                submitSearch()
            }
        }
    }

    /**
     * Reads the Local Music folder for the Library source. Re-read on every
     * switch to it, so files added since — or a permission granted since —
     * are in the next answer; the last list stays up meanwhile.
     */
    fun loadLibrarySongs() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                    onSuccess = { songs ->
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    },
                    onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
                )
            }
        }
    }

    fun onFilterChange(value: SearchFilter) {
        if (_filter.value == value) return
        _filter.value = value
        searchSubmitted = true
        _predictions.value = emptyList()
        runSearch()
    }

    /**
     * A search asked for, as a request the pipeline below decides what to do
     * with.
     *
     * [requestId] is what makes a late answer harmless: a response is only
     * written to the screen if its id is still the newest one asked for.
     */
    private data class SearchRequest(
        val query: String,
        val filter: SearchFilter,
        val source: SearchSource,
        val requestId: Long,
        /** Live typing publishes rows only; deliberate submission may warm playback. */
        val prefetch: Boolean = true,
        val askedAt: Long = android.os.SystemClock.elapsedRealtime(),
    )

    /**
     * The cache key of one answer.
     *
     * The source is in the key: Spotify's answer and YouTube Music's answer
     * to the same words are different answers, and one of them must never be
     * shown for the other.
     */
    private fun cacheKey(query: String, filter: SearchFilter, source: SearchSource) =
        "${source.name}:${filter.name}:$query"

    /**
     * The results of the longest earlier query this one starts with — near
     * enough to leave up while the narrower search runs.
     */
    private fun prefixMatch(query: String, filter: SearchFilter, source: SearchSource): List<SearchResult>? {
        val prefix = "${source.name}:${filter.name}:"
        return searchCache.snapshot()
            .filterKeys { it.startsWith(prefix) && query.startsWith(it.removePrefix(prefix), true) }
            .maxByOrNull { it.key.length }
            ?.value
            ?.rows
    }

    /**
     * A tab's first rows out of the All page already answered for the same
     * words: on screen at the tap, while Apple's full list of that kind is
     * fetched, and kept if Apple is too busy to send it.
     */
    private fun appleTabFromAll(request: SearchRequest): List<SearchResult>? {
        if (request.source != SearchSource.APPLE || request.filter == SearchFilter.ALL) return null
        val src = com.music.bitchord.data.apple.AppleSources
        fun browse(row: SearchResult, test: (com.music.bitchord.data.model.BrowseItem) -> Boolean) =
            row is SearchResult.Browse && test(row.item)
        val belongs: (SearchResult) -> Boolean = when (request.filter) {
            SearchFilter.SONGS -> { row -> row is SearchResult.Track }
            SearchFilter.ALBUMS -> { row -> browse(row) { it.type == com.music.bitchord.data.model.BrowseType.ALBUM } }
            SearchFilter.ARTISTS -> { row -> browse(row) { it.type == com.music.bitchord.data.model.BrowseType.ARTIST } }
            SearchFilter.PLAYLISTS -> { row -> browse(row) { it.type == com.music.bitchord.data.model.BrowseType.PLAYLIST } }
            SearchFilter.MUSIC_VIDEOS -> { row -> browse(row) { it.browseId.startsWith(src.MUSIC_VIDEO_PREFIX) } }
            SearchFilter.STATIONS -> { row -> browse(row) { it.browseId.startsWith(src.STATION_PREFIX) } }
            SearchFilter.CURATORS -> { row -> browse(row) { it.browseId.startsWith(src.CURATOR_PREFIX) } }
            else -> return null
        }
        return searchCache.get(cacheKey(request.query, SearchFilter.ALL, request.source))
            ?.rows?.filter(belongs)?.takeIf { it.isNotEmpty() }
    }

    private fun runSearch(prefetch: Boolean = true) {
        val query = _query.value
        if (query.isBlank()) {
            // Nothing in flight can still be waiting to overwrite this: the
            // id it would be checked against has already moved past it.
            newestRequestId.incrementAndGet()
            searchSession = null
            _searchLoadingMore.value = false
            _results.value = null
            return
        }
        val id = newestRequestId.incrementAndGet()
        _searchScrollReset.value += 1
        searchSession = null
        _searchLoadingMore.value = false
        searchRequests.tryEmit(
            SearchRequest(query, _filter.value, _searchSource.value, id, prefetch),
        )
    }

    /**
     * The search pipeline, started once and left running for the lifetime of
     * the view model.
     *
     * The point of it being one long-lived collector is that a new search no
     * longer cancels the request before it out of a fresh coroutine.
     * Cancelling a call mid-flight tears down its socket, and on a pooled HTTP
     * client that is felt by whatever picks that connection up next — which is
     * how one search could end in "Software caused connection abort" for a
     * request that was never itself in any trouble.
     *
     * There is no debounce here any more, and nothing to absorb: a search is
     * only ever asked for by a deliberate act — the search button, a
     * suggestion or history row, a filter tab — so the request that arrives is
     * already the one the user meant, and making them wait out a timer for it
     * would be a delay with nothing behind it. Typing asks
     * [startSuggestPipeline] for completions instead and leaves the results
     * alone.
     */
    private fun startSearchPipeline() = viewModelScope.launch {
        searchRequests
            .collectLatest { request ->
                val key = cacheKey(request.query, request.filter, request.source)
                val mendNow = searchSubmitted
                // Something to look at immediately: the exact answer if this
                // query has been run before, otherwise the closest earlier
                // one. Only fall back to a spinner with neither.
                // A page cached while typing was never mended: a submitted
                // Apple search shows it at once but still asks again, so
                // "pip station" becomes Pop Station's page as on the tabs.
                val exact = searchCache.get(key)?.takeUnless {
                    request.source == SearchSource.APPLE && searchSubmitted && !it.mended
                }
                val cached = exact?.rows ?: searchCache.get(key)?.rows
                    ?: appleTabFromAll(request)
                    ?: prefixMatch(request.query, request.filter, request.source)
                _results.value = cached?.let { UiState.Success(it.withoutBlockedArtists()) }
                    ?: UiState.Loading
                if (exact != null) {
                    exact.top?.let { _searchTop.value = SearchTop(request.query, it, exact.order.orEmpty(), exact.corrected) }
                    if (request.filter == SearchFilter.ALL) exact.kinds?.let { _appleSearchKinds.value = it }
                    searchSession = SearchSession(
                        key = key,
                        requestId = request.requestId,
                        filter = request.filter,
                        continuation = exact.continuation,
                        nextOffset = exact.nextOffset,
                        source = request.source,
                        query = request.query,
                    )
                    return@collectLatest
                }

                // Spotify has its own catalogue and its own backend. The
                // search is asked there, and the rows it answers with are
                // this app's rows: Spotify's collections open their own
                // pages, and Spotify's tracks are matched to something that
                // can play before they are drawn.
                if (request.source == SearchSource.SPOTIFY) {
                    val page = runCatching {
                        com.music.bitchord.data.spotify.SpotifySearch.searchPage(
                            request.query,
                            request.filter,
                        )
                    }
                    if (request.requestId != newestRequestId.get()) return@collectLatest
                    _results.value = page.fold(
                        onSuccess = { spotify ->
                            // The rows are published the usual way, and a
                            // page that comes back empty — or whose every row
                            // is filtered out — says what the answer actually
                            // contained. "No results" on its own is three
                            // different faults wearing one sentence: the
                            // catalogue had nothing, the answer was in a shape
                            // this build cannot read, or Spotify's tracks
                            // matched nothing playable.
                            val published = publishedRows(
                                rows = spotify.rows,
                                continuation = null,
                                nextOffset = spotify.nextOffset,
                                key = key,
                                requestId = request.requestId,
                                filter = request.filter,
                                source = request.source,
                                prefetch = request.prefetch,
                            )
                            if (published is UiState.Success) {
                                published
                            } else {
                                UiState.Error(
                                    "Spotify found nothing for \"" + request.query +
                                        "\" — " + spotify.diagnostic,
                                )
                            }
                        },
                        onFailure = { failure -> UiState.Error(failure.friendly()) },
                    )
                    return@collectLatest
                }

                // Apple's own catalogue, read through the installed Apple
                // Music manifest. The rows are Apple's rows: its songs carry
                // Apple's catalogue id, so they play from the manifest that
                // published them, and its albums and playlists open Apple's
                // own pages.
                if (request.source == SearchSource.APPLE) {
                    val handle = com.music.bitchord.data.apple.AppleSources.handle()
                    if (request.requestId != newestRequestId.get()) return@collectLatest
                    if (handle == null) {
                        _results.value = UiState.Error(text(R.string.provider_apple_addon_needed))
                        return@collectLatest
                    }
                    if (request.filter == SearchFilter.GENRES) {
                        val genreRows = com.music.bitchord.data.apple.AppleSources
                            .genres(handle)
                            .getOrElse { failure ->
                                _results.value = UiState.Error(failure.friendly())
                                return@collectLatest
                            }
                            .filter { genre ->
                                request.query.isBlank() ||
                                    genre.name.contains(request.query, ignoreCase = true)
                            }
                            .map { genre ->
                                SearchResult.Browse(
                                    com.music.bitchord.data.model.BrowseItem(
                                        browseId = com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX + genre.id,
                                        title = genre.name,
                                        subtitle = "Genre",
                                        thumbnailUrl = genre.artworkURL,
                                        type = com.music.bitchord.data.model.BrowseType.OTHER,
                                    ),
                                )
                            }
                        _results.value = if (genreRows.isEmpty()) {
                            UiState.Error(text(R.string.no_results))
                        } else {
                            UiState.Success(genreRows)
                        }
                        return@collectLatest
                    }
                    val types = appleSearchTypes(request.filter)
                    suspend fun ask() = com.music.bitchord.data.apple.AppleSources.searchPage(
                        handle = handle,
                        query = request.query,
                        types = types,
                        limit = APPLE_SEARCH_PAGE,
                        mend = mendNow,
                        live = !mendNow && request.filter == SearchFilter.ALL,
                    )
                    var whole = ask()
                    // Apple too busy: what is on screen stays, and the search
                    // asks again by itself. A newer search ends this one.
                    var retries = 0
                    while (mendNow && retries < APPLE_BUSY_RETRIES) {
                        val busy = whole.exceptionOrNull() as? com.music.bitchord.data.apple.AppleBusyException ?: break
                        if (request.requestId != newestRequestId.get()) return@collectLatest
                        if (_results.value !is UiState.Success) _results.value = UiState.Error(busy.friendly())
                        delay(busy.retryAfterS.coerceIn(2L, 120L) * 1000L)
                        retries++
                        whole = ask()
                    }
                    if (request.requestId != newestRequestId.get()) return@collectLatest
                    if (whole.isFailure && _results.value is UiState.Success) return@collectLatest
                    com.music.bitchord.data.TrackLog.d(
                        "Search",
                        "apple ${request.filter} answered in ${android.os.SystemClock.elapsedRealtime() - request.askedAt}ms " +
                            "(live=${!request.prefetch}, ok=${whole.isSuccess})",
                    )
                    _searchTop.value = SearchTop(
                        request.query,
                        whole.getOrNull()?.top.orEmpty(),
                        whole.getOrNull()?.order.orEmpty(),
                        whole.getOrNull()?.corrected,
                    )
                    val allPage = request.filter == SearchFilter.ALL
                    if (allPage) whole.getOrNull()?.let { _appleSearchKinds.value = it.kinds }
                    val page = whole.map { it.rows }
                    _results.value = page.fold(
                        onSuccess = { rows ->
                            val songs = rows.count { it is SearchResult.Track }
                            val published = publishedRows(
                                rows = rows,
                                continuation = null,
                                nextOffset = when {
                                    // One kind on its own: Apple's pages of it, 25 at a
                                    // time, until a page comes back empty.
                                    request.filter in APPLE_PAGED_KINDS -> if (rows.isNotEmpty()) APPLE_SEARCH_PAGE else null
                                    songs >= APPLE_SEARCH_PAGE -> songs
                                    else -> null
                                },
                                key = key,
                                requestId = request.requestId,
                                filter = request.filter,
                                source = request.source,
                                prefetch = request.prefetch,
                            )
                            if (published is UiState.Success) {
                                published
                            } else {
                                UiState.Error(text(R.string.no_results))
                            }
                        },
                        onFailure = { failure -> UiState.Error(failure.friendly()) },
                    )
                    whole.getOrNull()?.let { answer ->
                        searchCache.get(key)?.let { entry ->
                            searchCache.put(
                                key,
                                entry.copy(
                                    top = answer.top,
                                    kinds = if (allPage) answer.kinds else entry.kinds,
                                    order = answer.order,
                                    corrected = answer.corrected,
                                    mended = mendNow,
                                ),
                            )
                        }
                    }
                    if (allPage && whole.isSuccess) {
                        appleEditorialExtras(handle, request, key, typing = !mendNow)
                    }
                    return@collectLatest
                }

                // Search is YouTube's alone. A module is a *substitution*
                // layer, not a catalogue to browse: it never has cover art,
                // radio, related tracks or an album page, so its rows arrived
                // in the results list looking like YouTube's and then behaved
                // nothing like them. Every track found here takes the ordinary
                // YouTube path and is handed to the module at playback time —
                // see [SourceResolver.substituteForYouTube] — which upgrades
                // the ones it holds without any of them having to be a
                // separate row to pick between.
                val result: Result<YtMusicRepository.SearchPage> =
                    if (request.filter == SearchFilter.PODCASTS) {
                        // Podcasts are not in YouTube's catalogue — answer from the
                        // Apple podcast directory and surface each show as a browse row.
                        runCatching {
                            val shows = ItunesPodcasts.search(request.query, limit = 30)
                            shows.forEach { itunesShows[it.collectionId] = it }
                            YtMusicRepository.SearchPage(
                                rows = shows.map { it.toPodcastBrowse() },
                                continuation = null,
                            )
                        }
                    } else {
                        YtMusicRepository.searchPage(request.query, request.filter)
                    }
                // A search that has been superseded shouldn't land on screen,
                // whether it succeeded or failed.
                if (request.requestId != newestRequestId.get()) return@collectLatest
                _results.value = result.fold(
                    onSuccess = { page ->
                        published(page, key, request.requestId, request.filter, request.source, request.prefetch)
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
            }
    }

    /**
     * Apple's Categories and Video Extras for an "All" answer already on
     * screen, appended to it when they arrive. Off the search pipeline, so a
     * new keystroke never waits on them; dropped if the query has moved on.
     * Apple's web page failing (it answers 500 to some queries) only means
     * those two tabs are not offered.
     */
    private fun appleEditorialExtras(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        request: SearchRequest,
        key: String,
        typing: Boolean,
    ) {
        appleExtrasJob?.cancel()
        appleExtrasJob = viewModelScope.launch {
            // While typing, only once it has rested; with it the kinds a
            // typing search leaves out.
            if (typing) {
                delay(LIVE_EXTRAS_REST_MS)
                if (_query.value != request.query || searchSubmitted) return@launch
            }
            val extras = com.music.bitchord.data.apple.AppleSources.searchPage(
                handle = handle,
                query = request.query,
                types = if (typing) "music-videos,stations,curators,categories,video-extras"
                else "categories,video-extras",
                limit = APPLE_SEARCH_PAGE,
            ).getOrNull() ?: return@launch
            if (_query.value != request.query) return@launch
            if (extras.kinds.isNotEmpty()) {
                _appleSearchKinds.value = (_appleSearchKinds.value.orEmpty()) + extras.kinds
            }
            if (extras.rows.isEmpty()) return@launch
            val cached = searchCache.get(key) ?: return@launch
            val merged = mergeSearchResults(cached.rows, extras.rows)
            // Top Results ride along; the late tabs (Categories, Video
            // Extras) join the kept ones so a repeat search shows them too.
            searchCache.put(
                key,
                cached.copy(rows = merged, kinds = cached.kinds?.let { it + extras.kinds } ?: extras.kinds),
            )
            val current = searchSession
            if (current?.key == key && _filter.value == SearchFilter.ALL) {
                _results.value = UiState.Success(merged)
            }
        }
    }

    private var appleExtrasJob: kotlinx.coroutines.Job? = null

    /** The kinds Apple is asked for, per results tab. */
    private fun appleSearchTypes(filter: SearchFilter): String = when (filter) {
        SearchFilter.SONGS -> "songs"
        SearchFilter.ALBUMS -> "albums"
        SearchFilter.PLAYLISTS -> "playlists"
        SearchFilter.ARTISTS -> "artists"
        SearchFilter.MUSIC_VIDEOS -> "music-videos"
        SearchFilter.STATIONS -> "stations"
        SearchFilter.CURATORS -> "curators"
        SearchFilter.VIDEO_EXTRAS -> "video-extras"
        SearchFilter.CATEGORIES -> "categories"
        SearchFilter.GENRES -> "genres"
        // All is Apple's mixed page: one query answered with
        // songs, videos, artists, collections, stations and
        // curators. Apple's editorial kinds (Categories, Video
        // Extras) come from its slower rendered web page, and
        // asked together the answer waited for that page —
        // 0.4-0.9 s on every keystroke's results. They follow
        // on their own below and join the list when they land.
        else -> APPLE_ALL_FAST_TYPES
    }

    private var appleSearchLiveRunning = false

    /**
     * The Apple results on screen, re-read straight from Apple (refresh=1,
     * past every kept copy) every 3 h while Search is shown and the app is in
     * front (MainActivity), so new releases and re-ranked results appear
     * without searching again (2026-12-13, user: "live everything").
     *
     * Quiet: no spinner, no scroll reset, published only if the rows changed.
     * Left alone once more pages have been loaded (re-reading the first page
     * would cut the list short), for the genre wall, and while the query in
     * the box has moved on from the one on screen.
     */
    fun refreshAppleSearchLive() {
        val session = searchSession ?: return
        if (session.source != SearchSource.APPLE || appleSearchLiveRunning || _searchLoadingMore.value) return
        if (session.filter == SearchFilter.GENRES || session.query.isBlank()) return
        if (_query.value.trim() != session.query) return
        val shown = (_results.value as? UiState.Success)?.data ?: return
        val firstPage = searchCache.get(session.key)?.rows ?: return
        if (shown.size > firstPage.size) return
        appleSearchLiveRunning = true
        viewModelScope.launch {
            try {
                val src = com.music.bitchord.data.apple.AppleSources
                val handle = src.handle() ?: return@launch
                val fresh = src.searchPage(
                    handle = handle,
                    query = session.query,
                    types = appleSearchTypes(session.filter),
                    limit = APPLE_SEARCH_PAGE,
                    refresh = true,
                    mend = searchSubmitted,
                ).getOrNull() ?: return@launch
                if (fresh.rows.isEmpty()) return@launch
                // All also carries Apple's Categories and Video Extras, from
                // a second, slower read: re-read too when the page has them.
                val kinds = _appleSearchKinds.value.orEmpty()
                val extras = if (session.filter == SearchFilter.ALL &&
                    (SearchFilter.CATEGORIES in kinds || SearchFilter.VIDEO_EXTRAS in kinds)
                ) {
                    src.searchPage(
                        handle = handle,
                        query = session.query,
                        types = "categories,video-extras",
                        limit = APPLE_SEARCH_PAGE,
                        refresh = true,
                    ).getOrNull()?.rows ?: return@launch
                } else {
                    emptyList()
                }
                val rows = mergeSearchResults(fresh.rows, extras)
                if (searchSession?.key != session.key || _query.value.trim() != session.query) return@launch
                val current = (_results.value as? UiState.Success)?.data ?: return@launch
                if (current.map(::searchResultKey) == rows.map(::searchResultKey) &&
                    _searchTop.value.rows == fresh.top
                ) {
                    return@launch
                }
                val songs = fresh.rows.count { it is SearchResult.Track }
                val next = when {
                    session.filter in APPLE_PAGED_KINDS -> if (rows.isNotEmpty()) APPLE_SEARCH_PAGE else null
                    songs >= APPLE_SEARCH_PAGE -> songs
                    else -> null
                }
                searchCache.put(
                    session.key,
                    SearchCacheEntry(
                        rows,
                        null,
                        next,
                        top = fresh.top,
                        kinds = searchCache.get(session.key)?.kinds,
                        order = fresh.order,
                        corrected = fresh.corrected,
                    ),
                )
                searchSession = session.copy(nextOffset = next)
                _searchTop.value = SearchTop(session.query, fresh.top, fresh.order, fresh.corrected)
                _results.value = UiState.Success(rows)
            } finally {
                appleSearchLiveRunning = false
            }
        }
    }

    /** Merge and deduplicate a growing result set without blocking composition. */
    private suspend fun mergeSearchResults(
        current: List<SearchResult>,
        added: List<SearchResult>,
    ): List<SearchResult> = withContext(Dispatchers.Default) {
        (current + added).distinctBy(::searchResultKey).withoutBlockedArtists()
    }

    /**
     * Continues the visible search only when the list reaches its end. This is
     * deliberately separate from the first-page request: waiting for every
     * continuation was the reason a search sat on a spinner for seconds.
     */
    fun loadMoreSearchResults() {
        val session = searchSession ?: return
        if (_searchLoadingMore.value) return
        if (session.source == SearchSource.SPOTIFY) {
            loadMoreSpotifyResults(session)
            return
        }
        if (session.source == SearchSource.APPLE) {
            loadMoreAppleResults(session)
            return
        }
        val token = session.continuation ?: return
        _searchLoadingMore.value = true
        viewModelScope.launch {
            val next = YtMusicRepository.searchContinuation(token, session.filter)
            val stillCurrent = searchSession == session && session.requestId == newestRequestId.get()
            if (stillCurrent) {
                next.onSuccess { page ->
                    val current = (_results.value as? UiState.Success)?.data.orEmpty()
                    val merged = mergeSearchResults(current, page.rows)
                    if (searchSession != session || session.requestId != newestRequestId.get()) {
                        return@onSuccess
                    }
                    searchCache.put(session.key, SearchCacheEntry(merged, page.continuation))
                    searchSession = session.copy(continuation = page.continuation)
                    _results.value = UiState.Success(merged)
                }
                _searchLoadingMore.value = false
            }
        }
    }

    /**
     * The next page of a Spotify search.
     *
     * Spotify pages by number rather than by a continuation token, so the
     * session carries the offset the next page starts at. The rows are
     * merged the same way YouTube Music's are.
     */
    /**
     * The next page of an Apple search.
     *
     * The addon pages by offset, so the session carries how many song rows are
     * already on screen. Albums, playlists and artists come with the first
     * page only; the offset walks the songs.
     */
    private fun loadMoreAppleResults(session: SearchSession) {
        val offset = session.nextOffset ?: return
        _searchLoadingMore.value = true
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            val next = if (handle == null) {
                Result.failure(IllegalStateException("no Apple manifest"))
            } else {
                val types = when (session.filter) {
                    SearchFilter.SONGS -> "songs"
                    SearchFilter.ALBUMS -> "albums"
                    SearchFilter.PLAYLISTS -> "playlists"
                    SearchFilter.ARTISTS -> "artists"
                    SearchFilter.MUSIC_VIDEOS -> "music-videos"
                    SearchFilter.STATIONS -> "stations"
                    SearchFilter.CURATORS -> "curators"
                    SearchFilter.VIDEO_EXTRAS -> "video-extras"
                    SearchFilter.CATEGORIES -> "categories"
                    SearchFilter.GENRES -> "genres"
                    else -> "songs"
                }
                com.music.bitchord.data.apple.AppleSources.search(
                    handle = handle,
                    // A mended page goes on with what it was mended to.
                    query = _searchTop.value.takeIf { it.query == session.query }?.corrected ?: session.query,
                    types = types,
                    limit = APPLE_SEARCH_PAGE,
                    offset = offset,
                )
            }
            val stillCurrent = searchSession == session && session.requestId == newestRequestId.get()
            if (stillCurrent) {
                next.onSuccess { rows ->
                    val current = (_results.value as? UiState.Success)?.data.orEmpty()
                    val merged = mergeSearchResults(current, rows)
                    if (searchSession != session || session.requestId != newestRequestId.get()) {
                        return@onSuccess
                    }
                    val songs = merged.count { it is SearchResult.Track }
                    val next = if (session.filter in APPLE_PAGED_KINDS) {
                        // Apple counts its own rows: the next page starts a
                        // page further on, whatever this one merged to.
                        if (rows.isNotEmpty() && merged.size > current.size) offset + APPLE_SEARCH_PAGE else null
                    } else {
                        if (rows.count { it is SearchResult.Track } >= APPLE_SEARCH_PAGE) songs else null
                    }
                    val kept = searchCache.get(session.key)
                    searchCache.put(
                        session.key,
                        SearchCacheEntry(
                            merged, null, next,
                            top = kept?.top, kinds = kept?.kinds, order = kept?.order, corrected = kept?.corrected,
                        ),
                    )
                    searchSession = session.copy(nextOffset = next)
                    _results.value = UiState.Success(merged)
                }
                _searchLoadingMore.value = false
            }
        }
    }

    private fun loadMoreSpotifyResults(session: SearchSession) {
        val offset = session.nextOffset ?: return
        _searchLoadingMore.value = true
        viewModelScope.launch {
            val next = runCatching {
                com.music.bitchord.data.spotify.SpotifySearch.searchPage(
                    session.query,
                    session.filter,
                    offset,
                )
            }
            val stillCurrent = searchSession == session && session.requestId == newestRequestId.get()
            if (stillCurrent) {
                next.onSuccess { page ->
                    val current = (_results.value as? UiState.Success)?.data.orEmpty()
                    val merged = mergeSearchResults(current, page.rows)
                    if (searchSession != session || session.requestId != newestRequestId.get()) {
                        return@onSuccess
                    }
                    searchCache.put(session.key, SearchCacheEntry(merged, null, page.nextOffset))
                    searchSession = session.copy(nextOffset = page.nextOffset)
                    _results.value = UiState.Success(merged)
                }
                _searchLoadingMore.value = false
            }
        }
    }

    /**
     * The typeahead pipeline, alongside [startSearchPipeline] and for the same
     * structural reason — one long-lived collector rather than a coroutine per
     * keystroke, so a lookup the user has typed past doesn't take a pooled
     * socket down with it.
     *
     * This one *does* debounce, and that isn't the timer that was taken off the
     * search. It's two orders of magnitude shorter, and it's paid for by the
     * request behind it being a few hundred bytes rather than a full page of
     * results — a burst of keystrokes shouldn't each cost a round trip, but the
     * gap has to be short enough that the list is up before the next letter is
     * typed. Nothing is waiting on it either way: the row the user typed is
     * already on screen from the keystroke itself.
     *
     * A failure is left on the floor. There is no worthwhile way to report
     * "couldn't suggest anything" in a list of suggestions, and the typed text
     * is standing there as a working first row regardless.
     */
    @OptIn(FlowPreview::class)
    private fun startSuggestPipeline() = viewModelScope.launch {
        // Whether a list for [input] is still wanted. False once the field has
        // moved on: typed further, or searched — which empties [_suggestions],
        // and a late answer writing to it would reopen the suggestions over
        // the results the user is by then reading.
        fun stillWanted(input: String) = _query.value == input && !searchSubmitted &&
            _searchSource.value == SearchSource.YOUTUBE

        suggestRequests
            .debounce(SUGGEST_DEBOUNCE_MS)
            .collectLatest { input ->
                if (!stillWanted(input)) return@collectLatest
                val fetched = YtMusicRepository.searchSuggestions(input).getOrNull()
                    ?: return@collectLatest
                // Asked again on the way back; the field is live throughout.
                if (!stillWanted(input)) return@collectLatest
                _suggestions.value = listOf(input) +
                    fetched.filterNot { it.equals(input, ignoreCase = true) }
            }
    }

    /**
     * Parallel pipeline that fetches live media results (tracks, artists,
     * albums) for the current query text. Runs alongside [startSuggestPipeline]
     * with its own debounce so a fast typist doesn't saturate the network.
     */
    @OptIn(FlowPreview::class)
    private fun startTypeaheadMediaPipeline() = viewModelScope.launch {
        suggestRequests
            .debounce(TYPEAHEAD_MEDIA_DEBOUNCE_MS)
            .collectLatest { input ->
                if (input.isBlank() || _searchSource.value != SearchSource.YOUTUBE) {
                    _typeaheadResults.value = emptyList()
                    return@collectLatest
                }
                // Only show media results while the user is still typing — not
                // reading committed search results. The query-text check on its
                // own isn't enough: a late suggestion callback can repopulate
                // _suggestions after submission, and we must not re-open the
                // typeahead dropdown under an already-committed search.
                if (searchSubmitted) {
                    _typeaheadResults.value = emptyList()
                    return@collectLatest
                }
                val result = YtMusicRepository.searchTypeahead(input).getOrNull()
                // If the field moved on, drop the result silently.
                if (_query.value != input) {
                    _typeaheadResults.value = emptyList()
                    return@collectLatest
                }
                // Cap results so the dropdown doesn't grow unbounded.
                _typeaheadResults.value = result?.rows.orEmpty()
                    .withoutBlockedArtists()
                    .take(TYPEAHEAD_MAX_RESULTS)
            }
    }

    /**
     * Apple's Top Results while typing, from its suggestions service: on
     * screen about 0.3 s after a keystroke, as in Apple's own app, while the
     * full search (songs, albums, the rest) follows behind it.
     */
    @OptIn(FlowPreview::class)
    private fun startAppleTypingTopPipeline() = viewModelScope.launch {
        fun stillWanted(input: String) = _query.value == input && !searchSubmitted &&
            _searchSource.value == SearchSource.APPLE && _filter.value == SearchFilter.ALL
        suggestRequests
            .debounce(APPLE_TYPING_TOP_DEBOUNCE_MS)
            .collectLatest { input ->
                if (input.isBlank() || !stillWanted(input)) return@collectLatest
                val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@collectLatest
                val typing = com.music.bitchord.data.apple.AppleSources.typing(handle, input.trim())
                    .getOrNull()
                    ?: return@collectLatest
                if (!stillWanted(input)) return@collectLatest
                // The last letter's stay up until these replace them.
                _predictions.value = typing.predictions
                val top = typing.top.ifEmpty { return@collectLatest }
                // The full search's own Top Results win once they are in.
                val current = _searchTop.value
                if (current.query == input && current.rows.isNotEmpty() && current.settled) return@collectLatest
                _searchTop.value = SearchTop(input, top, settled = false)
                if (_results.value !is UiState.Success) _results.value = UiState.Success(emptyList())
            }
    }

    /** The tall pictures of the playlists and albums a search shows first; see [CoversAhead.tall]. */
    private fun startSearchCoversAhead() = viewModelScope.launch {
        combine(_searchTop, _results) { top, results ->
            val rows = (results as? UiState.Success)?.data.orEmpty()
            (top.rows.take(SEARCH_TALL_ROWS) + rows.asSequence().filterIsInstance<SearchResult.Browse>().take(SEARCH_TALL_ROWS))
                .mapNotNull { (it as? SearchResult.Browse)?.item?.browseId }
                .distinct()
        }.distinctUntilChanged().collectLatest { ids ->
            // Between letters the list changes by itself: only one that stays.
            if (ids.isNotEmpty()) CoversAhead.tall(getApplication(), ids, afterMs = SEARCH_TALL_AFTER_MS)
        }
    }

    /** Apple and Spotify search-as-you-type; only the latest term may publish. */
    @OptIn(FlowPreview::class)
    private fun startLiveCataloguePipeline() = viewModelScope.launch {
        suggestRequests
            .debounce(LIVE_CATALOGUE_DEBOUNCE_MS)
            .collectLatest { input ->
                if (searchSubmitted || _query.value != input) return@collectLatest
                if (_searchSource.value != SearchSource.APPLE &&
                    _searchSource.value != SearchSource.SPOTIFY
                ) {
                    return@collectLatest
                }
                runSearch(prefetch = false)
            }
    }

    /** Caches and publishes the initial result page without waiting for later pages. */
    private fun published(
        page: YtMusicRepository.SearchPage,
        key: String,
        requestId: Long,
        filter: SearchFilter,
        source: SearchSource,
        prefetch: Boolean,
    ): UiState<List<SearchResult>> = publishedRows(
        rows = page.rows,
        continuation = page.continuation,
        nextOffset = null,
        key = key,
        requestId = requestId,
        filter = filter,
        source = source,
        prefetch = prefetch,
    )

    /**
     * Publishes one page of results, and remembers where the next one starts.
     *
     * Shared by the two backends: what differs between them is only how the
     * next page is addressed — a continuation token for YouTube Music, an
     * offset for Spotify — and how the rows are made.
     */
    private fun publishedRows(
        rows: List<SearchResult>,
        continuation: String?,
        nextOffset: Int?,
        key: String,
        requestId: Long,
        filter: SearchFilter,
        source: SearchSource,
        prefetch: Boolean = true,
    ): UiState<List<SearchResult>> {
        val clean = rows.withoutBlockedArtists()
        if (clean.isEmpty()) return UiState.Error(text(R.string.no_results))
        searchCache.put(key, SearchCacheEntry(clean, continuation, nextOffset))
        searchSession = SearchSession(
            key = key,
            requestId = requestId,
            filter = filter,
            continuation = continuation,
            nextOffset = nextOffset,
            source = source,
            query = _query.value.trim(),
        )
        if (prefetch) prefetchTopResult(clean)
        return UiState.Success(clean)
    }

    private fun searchResultKey(row: SearchResult): String = when (row) {
        is SearchResult.TopTrack -> "v:${row.song.videoId}"
        is SearchResult.Track -> "v:${row.song.videoId}"
        is SearchResult.Browse -> "b:${row.item.browseId}"
    }

    /**
     * The enabled non-YouTube sources, asked at the same time and returned
     * split at YouTube's own place in the order.
     *
     * The split is what makes the Sources screen's ordering visible where it
     * matters most. A library server ranked above YouTube puts its own copies
     * at the top of the results — which is the whole point of ranking it there —
     * and one ranked below appears under them instead.
     *
     * Only the Songs filter fans out: albums, artists and playlists are
     * browse-shaped, and [MusicSource] deliberately answers for tracks only.
     *
     * Asked of the playback list rather than every enabled source, so a result
     * offered here is one this connection's ceiling would actually let play —
     * a row that can only be tapped into a YouTube stream is a lie about where
     * the track is coming from.
     */
    private suspend fun sourceResults(
        query: String,
        filter: SearchFilter,
    ): Pair<List<SearchResult>, List<SearchResult>> = coroutineScope {
        if (filter != SearchFilter.SONGS) return@coroutineScope emptyList<SearchResult>() to emptyList()
        val active = SourceRegistry.activeForPlayback()
        val youtubeRank = active.indexOfFirst { it.kind == SourceKind.YOUTUBE }
            .let { if (it < 0) active.size else it }

        // The Apple Music addon's rows belong to Apple's catalogue, which is
        // only part of the Spotify + Apple and Apple Music combinations; in
        // the others it only plays songs found elsewhere (2026-12-15, user).
        val appleAllowedHere = AppSettings.appleSourceSelected
        val answers = active
            .filter { it.kind != SourceKind.YOUTUBE }
            .filter { source ->
                appleAllowedHere ||
                    com.music.bitchord.data.apple.AppleManifestLocator.isAppleConfig(source.configId).not()
            }
            .map { source ->
                source to async {
                    // Per-source, so one slow or unreachable server delays the
                    // results by at most this much rather than for as long as
                    // its socket takes to give up.
                    runCatching {
                        withTimeout(SOURCE_SEARCH_TIMEOUT_MS) { source.search(query, SOURCE_SEARCH_LIMIT) }
                    }.getOrDefault(emptyList())
                }
            }

        val above = mutableListOf<SearchResult>()
        val below = mutableListOf<SearchResult>()
        answers.forEach { (source, job) ->
            val rows = job.await().map { SearchResult.Track(it) }
            val rank = active.indexOfFirst { it.configId == source.configId }
            if (rank in 0 until youtubeRank) above += rows else below += rows
        }
        above to below
    }

    /**
     * Warms the stream URL for the top song result the instant results land,
     * not when it's tapped. [AudioCache] gives a head start to whatever's
     * already queued; a fresh search has nothing queued yet, and the top
     * result is overwhelmingly what gets tapped — see [play][MainActivity.play].
     * The exact search result is warmed because video tracks now play their
     * own audio by default; catalogue matching is only requested manually.
     */
    private fun prefetchTopResult(rows: List<SearchResult>) {
        val song = rows.firstNotNullOfOrNull {
            when (it) {
                is SearchResult.TopTrack -> it.song
                is SearchResult.Track -> it.song
                is SearchResult.Browse -> null
            }
        } ?: return
        viewModelScope.launch {
            runCatching {
                val audio = song
                // A source-backed row resolves through its own source already
                // and never takes the YouTube path — warming either half of
                // this for one would be work nothing asks for.
                if (SourceRegistry.parseTrackKey(audio.videoId) != null) return@runCatching
                // The tap path falls back to YouTube, so that is what is
                // worth having ready — unless
                // YouTube is switched off, where the tap path fails instead and
                // there is nothing to warm.
                if (SourceRegistry.youtubeEnabled()) StreamResolver.resolve(audio.videoId)
            }
        }
    }

    companion object {
        /** How many linked section pages one screen reads ahead; see [readPagesAhead]. */
        private const val PAGES_AHEAD_MAX = 40

        /** How many tracks YouTube's edit endpoint takes in one request. */
        private const val ADD_TO_PLAYLIST_BATCH = 50

        /**
         * How many Apple song rows one search page asks for.
         *
         * The addon walks Apple's twenty-five-row pages on its side, so this
         * is the page the screen scrolls into, not the request behind it.
         */
        private const val APPLE_SEARCH_PAGE = 25

        /** Tabs that are one Apple kind on their own, paged by Apple's offset. */
        private val APPLE_PAGED_KINDS = setOf(
            SearchFilter.ALBUMS,
            SearchFilter.PLAYLISTS,
            SearchFilter.ARTISTS,
            SearchFilter.MUSIC_VIDEOS,
            SearchFilter.STATIONS,
            SearchFilter.CURATORS,
        )

        /** How many Spotify tracks are looked up on YouTube Music at once. */
        private const val SPOTIFY_MATCH_PARALLELISM = 6

        /** Resolved rows are published together instead of copying the page per track. */
        private const val SPOTIFY_MATCH_PUBLISH_BATCH = 8

        /** How long the Library tab may reuse its last page. */
        private const val LIBRARY_CACHE_TTL_MS = 2 * 60 * 1000L

        /**
         * How long a keystroke waits before the typeahead is asked about it.
         *
         * Not the search's timer — searches aren't on a timer any more. This
         * one only stops a fast typist spending a round trip per letter, so it
         * wants to be as short as it can be while still collapsing a burst:
         * long enough that "cold" isn't four lookups, short enough that the
         * list is up by the time the thumb has left the key.
         */
        const val SUGGEST_DEBOUNCE_MS = 120L

        /**
         * Debounce for the parallel media-search pipeline. Slightly longer than
         * text suggestions so it doesn't fire on every single keystroke — a
         * full search is heavier than a suggestion request, and the UI only
         * needs a few results to fill the dropdown.
         */
        const val TYPEAHEAD_MEDIA_DEBOUNCE_MS = 80L

        /**
         * The full Apple or Spotify search behind the typing: at a pause, not
         * at every letter. At 80 ms each letter was a whole search (several
         * Apple requests), which is what had Apple refusing them. Apple's
         * typing suggestions answer the letters themselves. Each is one Apple
         * request (live=1); at 600 ms nothing came until the typing was over.
         */
        const val LIVE_CATALOGUE_DEBOUNCE_MS = 300L

        /** Typing at rest this long: the rarer kinds are fetched as well. */
        const val LIVE_EXTRAS_REST_MS = 900L

        /** How often a search Apple was too busy for is asked again by itself. */
        const val APPLE_BUSY_RETRIES = 4

        /** Apple's typing Top Results: a light request, asked almost at once. */
        const val APPLE_TYPING_TOP_DEBOUNCE_MS = 40L
        private const val SEARCH_TALL_ROWS = 10
        private const val SEARCH_TALL_AFTER_MS = 300L

        /** Apple's "All" page without the two kinds only its web page has. */
        const val APPLE_ALL_FAST_TYPES = "songs,albums,playlists,artists,music-videos,stations,curators"

        /**
         * Maximum number of live media results shown in the typeahead dropdown.
         * Enough to give variety without making the list unscrollable.
         */
        const val TYPEAHEAD_MAX_RESULTS = 15

        const val SEARCH_CACHE_ENTRIES = 100
        const val SEARCH_CACHE_TRIMMED = 8

        /**
         * How long any one source gets to answer a search.
         *
         * Short on purpose: these run alongside the YouTube search, and their
         * only job is to be *there* when it lands. A home server reached over
         * a VPN that takes eight seconds has effectively not answered, and
         * holding the whole result list for it would make search feel worse
         * for the sake of results the user can still get by searching again.
         */
        const val SOURCE_SEARCH_TIMEOUT_MS = 4000L

        /** Enough to be worth scrolling, short enough not to bury YouTube's own rows. */
        const val SOURCE_SEARCH_LIMIT = 12

        /**
         * What a page with an empty listing says.
         *
         * Named because it is a state one can be got *out* of, not just a
         * message: an own playlist with nothing in it lands here, and adding the
         * first track to it has to be able to tell "this page is empty" apart
         * from "this page failed to load" — see [appendToOpenPlaylist].
         */

        /**
         * What a downloaded playlist's page says once the files under it are
         * gone.
         *
         * A record here outlives the folder it names — the user is expected to
         * manage Downloads with a file manager — so this is a state its page has
         * to be able to reach, not an error. Named because three places say it:
         * the page, its refresh, and the long-press menu that queues it without
         * opening it.
         */

        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            browseId.startsWith(Downloads.PLAYLIST_PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith("UC") -> BrowseType.ARTIST
            browseId.startsWith("MPREb") || browseId.startsWith("VLOLAK") || browseId.startsWith("OLAK") -> BrowseType.ALBUM
            browseId.startsWith("VL") || browseId.startsWith("PL") -> BrowseType.PLAYLIST
            else -> fallback
        }
    }

    /**
     * A remote file library behind a `local:` page: how to list it and what
     * an empty listing says. One entry per library keeps the detail loader,
     * the refresher and the queue collector from each repeating the switch —
     * a third library adds one line here and nothing anywhere else.
     */
    private data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    private fun remoteLibrary(browseId: String): RemoteLibrary? = when (browseId) {
        com.music.bitchord.data.webdav.WebDavConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.webdav_empty,
                com.music.bitchord.data.webdav.WebDavRepository::getSongs,
            )
        com.music.bitchord.data.smb.SmbConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.smb_empty,
                com.music.bitchord.data.smb.SmbRepository::getSongs,
            )
        else -> null
    }

    private suspend fun remoteSongsState(remote: RemoteLibrary): UiState<List<Song>> =
        com.music.bitchord.data.remote.RemoteListing.state(runCatching { remote.songs() }, text(remote.emptyRes))

    /**
     * Re-reads an open remote-library page after its server settings change.
     * A no-op when the page isn't open — the next visit lists fresh anyway.
     */
    private fun reloadRemoteDetail(browseId: String) {
        if (_detailStack.value.any { page -> page.browseId == browseId }) {
            reloadLocalDetail(browseId)
        }
    }

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
        /** The card as it was drawn, when the caller still has it. */
        shelfItem: ShelfItem? = null,
    ) {
        shelfItem?.let(com.music.bitchord.data.apple.ReleaseLooks::remember)
        // A fast double tap used to push two identical loading pages and launch
        // two identical browse requests. Besides wasting the connection, both
        // completions then raced to update every matching browse id in the
        // stack. The page is pushed synchronously, so this closes that window
        // without suppressing a deliberate revisit after the first page loads.
        if (_detailStack.value.lastOrNull()?.let {
                it.browseId == browseId && it.songs is UiState.Loading
            } == true
        ) return
        if (browseId.startsWith(SPOTIFY_PAGE_PREFIX)) {
            openSpotifyPage(browseId, title, subtitle, thumbnailUrl)
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.APPLE_DESTINATION_BROWSE_PREFIX)) {
            val destination = com.music.bitchord.data.apple.appleDestinationFromBrowseId(browseId)
            if (destination != null) {
                openAppleEditorialDestination(
                    destination = destination,
                    title = title,
                    heroArtworkUrl = shelfItem?.heroArtworkUrl ?: shelfItem?.thumbnailUrl,
                    heroIsEditorial = shelfItem?.heroIsEditorial == true,
                    description = shelfItem?.description,
                )
                return
            }
        }
        // An album, an artist or a category from Spotify's home. Each of them
        // is a card on that page, and a card that opens nothing is a dead end,
        // so each has a page of its own — read through Spotify's own
        // operations, the way the web player reads them.
        if (browseId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
            browseId.startsWith(SPOTIFY_ARTIST_PREFIX) ||
            browseId.startsWith(SPOTIFY_CATEGORY_PREFIX)
        ) {
            openSpotifyCollection(browseId, title, subtitle, thumbnailUrl)
            return
        }
        // Apple's own pages: a library playlist, an album, an artist. They are
        // read through the installed Apple Music manifest, and the rows they
        // return are Apple's rows — its own titles, covers and catalogue ids.
        // A station is a queue Apple seeds, not a release. Its tile used to
        // be a dead end: the prefix was published but nothing read it, so
        // "Bollywood Radio" and the New page's station shelf drew tiles that
        // opened nothing. The page shows the tracks the station opens with;
        // the radio tab is still where a live one is tuned.
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.MULTIROOM_PREFIX)) {
            openAppleEditorialDestination(
                destination = com.music.bitchord.data.model.AppleEditorialDestination(
                    kind = "room",
                    id = browseId.removePrefix(
                        com.music.bitchord.data.apple.AppleSources.MULTIROOM_PREFIX,
                    ),
                ),
                title = title,
                heroArtworkUrl = shelfItem?.heroArtworkUrl ?: shelfItem?.thumbnailUrl,
                heroIsEditorial = shelfItem?.heroIsEditorial == true,
                description = shelfItem?.description,
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.VIDEO_EXTRA_PREFIX)) {
            loadAppleTvPlayback(
                kind = "video-extra",
                contentId = browseId.removePrefix(
                    com.music.bitchord.data.apple.AppleSources.VIDEO_EXTRA_PREFIX,
                ),
            )
            return
        }
        if (browseId == "apple:tvplus") {
            openAppleTvPlus()
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX)) {
            loadAppleTvShow(
                browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX),
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.TV_MOVIE_PREFIX)) {
            loadAppleTvPlayback(
                kind = "movie",
                contentId = browseId.removePrefix(
                    com.music.bitchord.data.apple.AppleSources.TV_MOVIE_PREFIX,
                ),
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.model.APPLE_SCHEDULE_PREFIX)) {
            openAppleEditorialDestination(
                com.music.bitchord.data.model.AppleEditorialDestination(
                    kind = "schedule",
                    id = browseId.removePrefix(com.music.bitchord.data.model.APPLE_SCHEDULE_PREFIX),
                ),
                title = title,
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.MUSIC_VIDEO_PREFIX)) {
            loadAppleMusicVideo(
                browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.MUSIC_VIDEO_PREFIX),
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX)) {
            openAppleGenre(
                curatorId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX),
                name = title,
                artworkUrl = thumbnailUrl,
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX)) {
            openAppleEditorial(
                curatorId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX),
                name = title,
                artworkUrl = thumbnailUrl,
                ordinaryCurator = true,
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.STATION_PREFIX)) {
            val stationId = browseId.removePrefix(
                com.music.bitchord.data.apple.AppleSources.STATION_PREFIX,
            )
            _detailStack.value += DetailPage(
                browseId = browseId,
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumbnailUrl,
                songs = UiState.Loading,
                type = BrowseType.OTHER,
            )
            viewModelScope.launch {
                val songs = appleStationSongs(stationId)
                setApplePage(
                    browseId = browseId,
                    songs = if (songs.isNullOrEmpty()) {
                        UiState.Error(text(R.string.spotify_empty_tracks))
                    } else {
                        UiState.Success(songs)
                    },
                )
            }
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CPAGE_PREFIX)) {
            // The shelf card carries the editorial hero and wash the catalogue
            // page will land on. Rebuilding a bare ShelfItem here threw them
            // away and opened the page on black until the detail response.
            openAppleCatalogueRow(
                shelfItem ?: ShelfItem(
                    title = title,
                    subtitle = subtitle,
                    thumbnailUrl = thumbnailUrl,
                    videoId = null,
                    browseId = browseId,
                ),
            )
            return
        }
        if (browseId.startsWith(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX) ||
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX) ||
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX) ||
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.LIB_ALBUM_PREFIX)
        ) {
            openApplePage(browseId, title, subtitle, thumbnailUrl, shelfItem?.mosaicArtworkUrls.orEmpty())
            return
        }
        val resolved = browseTypeOf(browseId, type)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = resolved,
        )
        viewModelScope.launch {
            var sections = emptyList<HomeShelf>()
            // Callers that open an artist from a track — the player, the
            // long-press menu — only have that track's cover art and its full
            // credit ("A, B & C") to hand, so the page swaps in the artist's
            // own picture and name once they arrive.
            var artwork: String? = null
            var name: String? = null
            /**
             * The credit line, when the page had to supply its own.
             *
             * Only a link tapped outside the app arrives with neither — see
             * [com.music.bitchord.playback.MusicLink]. Every other caller was
             * looking at a card that already said this.
             */
            var credit: String? = null
            /** Set when the track list carries on past its first response. */
            var more: String? = null
            /** Tracks YouTube offers to round the playlist out — see [DetailPage.suggestedSongs]. */
            var suggested: List<Song> = emptyList()
            /** Whether this release is already saved — see [DetailPage.library]. */
            var library: LibraryState? = null
            /** YouTube's own "About" blurb — see [DetailPage.description]. */
            var description: String? = null
            /** Artist header stats — see [DetailPage.subscriberCountText]. */
            var subscriberCountText: String? = null
            var monthlyListenerCount: String? = null
            /** Whether this artist is subscribed to — see [DetailPage.subscription]. */
            var subscription: SubscriptionState? = null
            val localPlaylist = com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId)
            val remote = remoteLibrary(browseId)
            // A release downloaded whole and opened by its YouTube id — the
            // Playlists shelf, a search hit — used to wait on the network for
            // tracks already on the device, and showed an error with no
            // connection at all. Its downloaded copy goes up first; the
            // online listing replaces it if and when that arrives.
            // The record's own rows first: instant, and enough for the page to
            // be usable. The verified listing follows and replaces them.
            val onDevice = if (localPlaylist == null && remote == null && !browseId.startsWith("local:")) {
                val snapshot = snapshotOf(browseId)
                if (snapshot.isNotEmpty()) snapshot else downloadedCopyOf(browseId)
            } else {
                emptyList()
            }
            if (onDevice.isNotEmpty()) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId && it.songs is UiState.Loading) it.copy(songs = UiState.Success(onDevice)) else it
                }
            }
            // A playlist that was downloaded whole is a promise about a moving
            // thing, and opening its page is the moment the listener is most
            // likely to have just added something to it. So this is when it is
            // worth looking — throttled inside the sync itself, because
            // flicking between playlists must not become a machine walking
            // each one to its end.
            if (!browseId.startsWith("local:") && Downloads.isDownloadedCollection(browseId)) {
                com.music.bitchord.download.DownloadedPlaylistSync.refresh(
                    getApplication(),
                    browseId,
                )
            }
            val state = when {
                localPlaylist != null -> {
                    name = localPlaylist.title
                    credit = getApplication<Application>().getString(R.string.local_playlist_subtitle, localPlaylist.songs.size)
                    artwork = localPlaylist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
                    // An empty folder is not an import that failed — it is a
                    // folder nobody has put anything in yet.
                    if (localPlaylist.songs.isEmpty()) {
                        UiState.Error(
                            text(
                                if (localPlaylist.isFolder) R.string.folder_empty else R.string.spotify_import_empty_playlist,
                            ),
                        )
                    } else {
                        UiState.Success(localPlaylist.songs)
                    }
                }
                remote != null -> remoteSongsState(remote)
                Downloads.recordIdOf(browseId) != null -> {
                    val songs = downloadedPlaylist(browseId)
                    if (songs.isEmpty()) UiState.Error(text(R.string.downloaded_playlist_empty))
                    else UiState.Success(songs)
                }
                browseId == "local:downloads" -> {
                    val context = getApplication<Application>()
                    // Snapshot first (record rows, no disk I/O), verified
                    // replaces it below — same pattern as [onDevice] above.
                    // A 1,600-track verify costs seconds; the snapshot is free.
                    Downloads.snapshotSongs().takeIf { it.isNotEmpty() }?.let { snap ->
                        _detailStack.value = _detailStack.value.map {
                            if (it.browseId == browseId && it.songs is UiState.Loading) {
                                it.copy(songs = UiState.Success(snap))
                            } else it
                        }
                    }
                    val songs = Downloads.getDownloadedSongs(context)
                    if (songs.isEmpty()) UiState.Error("No downloaded tracks")
                    else UiState.Success(songs)
                }
                browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
                browseId.startsWith(com.music.bitchord.data.FolderPlaylist.PREFIX) -> folderPlaylistState(browseId)
                browseId == "local:all" -> {
                    val context = getApplication<Application>()
                    if (!LocalMediaRepository.hasStoragePermission(context)) {
                        UiState.Error(text(R.string.storage_required_read))
                    } else {
                        val songs = LocalMediaRepository.getLocalMusic(context)
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    }
                }
                resolved == BrowseType.ARTIST -> {
                    YtMusicRepository.artistPage(browseId).fold(
                        onSuccess = { page ->
                            sections = page.sections
                            artwork = page.thumbnailUrl
                            name = page.name
                            description = page.description
                            subscriberCountText = page.subscriberCountText
                            monthlyListenerCount = page.monthlyListenerCount
                            subscription = page.subscription
                            if (page.songs.isEmpty()) {
                                UiState.Error(text(R.string.no_tracks_here))
                            } else {
                                UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                            }
                        },
                        onFailure = { UiState.Error(it.friendly()) },
                    )
                }
                else -> {
                    // Liked paints from its persistent cache instantly — a
                    // 1,600-track walk costs a minute of continuations, the
                    // snapshot is free. The fetch below replaces it.
                    if (browseId == YtMusicRepository.LIKED_MUSIC) {
                        withContext(Dispatchers.IO) { LikedCache.read(listenerKey()) }
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { cached ->
                                val painted = cached.withLocalFiles()
                                _detailStack.value = _detailStack.value.map {
                                    if (it.browseId == browseId && it.songs is UiState.Loading) {
                                        it.copy(songs = UiState.Success(painted))
                                    } else it
                                }
                            }
                    }
                    YtMusicRepository.browseSongs(browseId).fold(
                        onSuccess = { page ->
                            // Free here — the page that returned these rows is
                            // the one thing that states who made the playlist,
                            // so its own menu never has to go and ask. Recorded
                            // even when the listing came back empty.
                            page.owned?.let { setPlaylistOwned(browseId, it) }
                            // Only for the caller that had nothing: a card's own
                            // title is what the user just tapped, and must not
                            // be swapped for the header's wording underneath them.
                            page.header?.let { header ->
                                if (title.isBlank()) name = header.title
                                // Album cards often only carry the artist, while
                                // the page header also carries the release year.
                                // Prefer that richer line so the year appears
                                // directly below the artist on the album page.
                                if (resolved == BrowseType.ALBUM && header.subtitle.isNotBlank()) {
                                    credit = header.subtitle
                                } else if (subtitle.isBlank()) {
                                    credit = header.subtitle
                                }
                                if (thumbnailUrl == null) artwork = header.thumbnailUrl
                            }
                            description = page.description
                            if (page.songs.isEmpty()) {
                                UiState.Error(text(R.string.no_tracks_here))
                            } else {
                                more = page.continuation
                                suggested = page.suggested.withArtwork(thumbnailUrl ?: artwork)
                                library = page.library
                                UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                            }
                        },
                        onFailure = { UiState.Error(it.friendly()) },
                    )
                }
            }
            // Update by id — the user may have pushed another page meanwhile.
            // A page showing its downloaded copy takes only a real listing: a
            // failed or empty fetch leaves the downloaded tracks up.
            _detailStack.value = _detailStack.value.map {
                // Once the Liked cache has painted, `it.songs` is already a
                // Success, so this test used to fail for every other field on
                // the page: the network result was computed and dropped, and
                // Liked permanently lost its header art, description, "saved to
                // library" state and subscriber count. Metadata is merged in
                // whatever state the rows are in; only the *rows* are withheld
                // from a page showing a downloaded copy it already has.
                if (it.browseId == browseId &&
                    (it.songs is UiState.Loading ||
                        onDevice.isNotEmpty() && state is UiState.Success ||
                        state !is UiState.Error)
                ) {
                    it.copy(
                        songs = state.withoutBlockedArtists(),
                        sections = sections.withoutBlockedArtists(),
                        thumbnailUrl = artwork ?: it.thumbnailUrl,
                        title = name ?: it.title,
                        subtitle = credit ?: it.subtitle,
                        suggestedSongs = suggested.withoutBlockedArtists(),
                        library = library,
                        description = description,
                        subscriberCountText = subscriberCountText,
                        monthlyListenerCount = monthlyListenerCount,
                        subscription = subscription,
                    )
                } else {
                    it
                }
            }
            // Only once the first page is on screen: [fillIn] appends to it,
            // and has nothing to append to before this.
            more?.let { fillIn(browseId, it, thumbnailUrl ?: artwork) }
        }
    }

    /**
     * A Spotify playlist opened as an ordinary playlist page.
     *
     * Spotify's rows go up as soon as they are read, each marked as still
     * waiting on its YouTube Music version (see [isMatchPending]); the matches
     * then arrive in order and swap the rows in place, so the page is usable
     * before the last song has been found.
     */
    /**
     * An Apple Music page: a library playlist, an album or an artist.
     *
     * The rows are Apple's own. A song read here carries Apple's catalogue
     * id, so playing one asks the manifest that published it for the audio
     * by that id — and if that manifest cannot serve it, the resolver falls
     * back to the other sources by name, which is the whole point of the
     * axes being separate.
     */
    /**
     * One of Apple's library categories, opened as a page of its own rather
     * than scrolled to on the library page.
     */
    private val applePageRequests = AtomicLong(0L)

    fun openAppleLibrary(requested: String) {
        // Playlists opens on the service last picked in its menu.
        val collection = if (requested == "playlists") {
            AppSettings.playlistSource.value.takeIf { it in PLAYLIST_PROVIDER_PAGES } ?: requested
        } else {
            requested
        }
        SavedVideoKind.entries.firstOrNull { "saved_videos:${it.key}" == collection }?.let { kind ->
            val browseId = SAVED_VIDEOS_PREFIX + kind.key
            if (_detailStack.value.lastOrNull()?.browseId == browseId) return
            _detailStack.value += savedVideosPage(
                DetailPage(
                    browseId = browseId,
                    title = kind.label,
                    subtitle = "",
                    thumbnailUrl = null,
                    songs = UiState.Loading,
                    type = BrowseType.OTHER,
                    requestId = applePageRequests.incrementAndGet(),
                    appleCatalogue = true,
                ),
                AppSettings.appleSavedVideos.value,
            )
            return
        }
        when (collection) {
            "tvplus" -> {
                openAppleTvPlus()
                return
            }
            "people" -> {
                openApplePeople()
                return
            }
            "downloaded" -> {
                openDetail(
                    browseId = "local:downloads",
                    title = text(R.string.downloaded),
                    type = BrowseType.OTHER,
                )
                return
            }
            "pins" -> {
                val items = AppSettings.applePins.value
                pushAppleLocalLibraryPage(
                    collection = "pins",
                    title = "Pins",
                    items = items,
                )
                return
            }
            // Only what the listener saved. Apple's whole film and TV
            // catalogue is browsed from Search (Movies, TV Shows,
            // Documentaries, Apple TV+); this page was that catalogue again,
            // 418 titles behind a 26 s first read, none of them chosen.
            "radio" -> {
                if (_detailStack.value.lastOrNull()?.browseId == APPLE_RADIO_LIBRARY_ID) return
                _detailStack.value += savedRadioPage(
                    DetailPage(
                        browseId = APPLE_RADIO_LIBRARY_ID,
                        title = text(R.string.radio),
                        subtitle = "",
                        thumbnailUrl = null,
                        songs = UiState.Loading,
                        type = BrowseType.OTHER,
                        requestId = applePageRequests.incrementAndGet(),
                        appleCatalogue = true,
                    ),
                    AppSettings.appleSavedRadio.value,
                )
                return
            }
            "spotify_playlists" -> {
                openProviderPlaylists(collection, text(R.string.playlists)) {
                    if (AppSettings.spotifySpdcToken.value.isBlank()) {
                        error("Sign in to Spotify in Settings to see your playlists")
                    }
                    com.music.bitchord.data.spotify.SpotifyLibrary.playlists().map { playlist ->
                        ShelfItem(
                            title = playlist.name,
                            subtitle = playlist.owner.orEmpty(),
                            thumbnailUrl = playlist.imageUrl,
                            videoId = null,
                            browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                        )
                    }
                }
                return
            }
            "youtube_playlists" -> {
                openProviderPlaylists(collection, text(R.string.playlists)) {
                    if (!_signedIn.value) error("Sign in to YouTube Music in Settings to see your playlists")
                    YtMusicRepository.libraryPlaylists().getOrThrow()
                }
                return
            }
            // The catalogue's four ways in; drawn by AppleTvPlusLibraryScreen.
            "extras" -> {
                if (_detailStack.value.lastOrNull()?.browseId == EXTRAS_LIBRARY_ID) return
                _detailStack.value += DetailPage(
                    browseId = EXTRAS_LIBRARY_ID,
                    title = "Extras",
                    subtitle = "",
                    thumbnailUrl = null,
                    songs = UiState.Success(emptyList()),
                    type = BrowseType.OTHER,
                    requestId = applePageRequests.incrementAndGet(),
                    appleCatalogue = true,
                )
                return
            }
            // A list of kinds, each with its count; drawn by
            // AppleLibrarySubcategoryScreen in MainActivity.
            "tv_and_movies", "tv-and-movies" -> {
                if (_detailStack.value.lastOrNull()?.browseId == SAVED_VIDEOS_HOME_ID) return
                _detailStack.value += DetailPage(
                    browseId = SAVED_VIDEOS_HOME_ID,
                    title = "Saved Videos",
                    subtitle = "",
                    thumbnailUrl = null,
                    songs = UiState.Success(emptyList()),
                    type = BrowseType.OTHER,
                    requestId = applePageRequests.incrementAndGet(),
                    appleCatalogue = true,
                )
                return
            }
            "local" -> {
                openLocalLibrary()
                return
            }
            "recentlyAdded" -> {
                val items = (_appleLibrary.value as? UiState.Success)
                    ?.data?.recentlyAdded.orEmpty()
                pushAppleLocalLibraryPage(
                    collection = "recentlyAdded",
                    title = "Recently Added",
                    items = items,
                )
                return
            }
        }
        if (collection !in APPLE_LIBRARY_COLLECTIONS &&
            collection !in APPLE_OPTIONAL_LIBRARY_COLLECTIONS
        ) return
        val browseId = "apple:library:$collection"
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        val title = when (collection) {
            "playlists" -> text(R.string.playlists)
            "albums" -> text(R.string.albums)
            "artists" -> text(R.string.artists)
            "songs" -> text(R.string.songs)
            "made_for_you", "made-for-you" -> "Made For You"
            "music_videos", "music-videos" -> "Music Videos"
            "genres" -> "Genres"
            "compilations" -> "Compilations"
            "composers" -> "Composers"
            "shows" -> "Shows"
            "tv-shows" -> "TV Shows"
            "movies" -> "Movies"
            "documentaries" -> "Documentaries"
            "concerts" -> "Concerts"
            "tv-and-movies", "tv_and_movies" -> "Saved Videos"
            else -> collection.replace('_', ' ')
        }
        val requestId = applePageRequests.incrementAndGet()
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Loading,
            type = if (collection == "songs") BrowseType.PLAYLIST else BrowseType.OTHER,
            requestId = requestId,
            appleCatalogue = true,
        )
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                setApplePage(
                    browseId = browseId,
                    songs = UiState.Error(text(R.string.provider_apple_addon_needed)),
                    requestId = requestId,
                )
                return@launch
            }
            when (collection) {
                "songs" -> readAppleSongCategory(handle, browseId, requestId)
                "playlists", "albums", "artists" ->
                    readAppleShelfCategory(handle, browseId, requestId, collection)
                // Apple Music's film list is music films only (no series);
                // the shows are Apple TV+'s.
                "tv-shows" -> readAppleTvShowsCategory(handle, browseId, requestId)
                else -> readAppleGenericCategory(
                    handle = handle,
                    browseId = browseId,
                    requestId = requestId,
                    collection = collection.replace('_', '-'),
                )
            }
        }
    }

    /**
     * Library › Playlists' "new playlist" button: an empty Apple playlist,
     * after which the open Playlists page is read again so it shows.
     */
    fun createEmptyApplePlaylist(title: String, onResult: (Boolean) -> Unit) {
        createApplePlaylist(title, emptyList()) { _, failed ->
            onResult(failed == 0)
            if (failed != 0) return@createApplePlaylist
            val browseId = "apple:library:playlists"
            val open = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return@createApplePlaylist
            viewModelScope.launch {
                val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
                readAppleShelfCategory(handle, browseId, open.requestId, "playlists")
            }
        }
    }

    /** Keeps an open Library › Local page in step with what it lists. */
    private var localLibraryWatch: Job? = null

    /**
     * Library › Local: everything on this phone in one place.
     *
     * All Songs and Downloaded lead, then the listener's own playlists
     * (Favourite Songs among them), then each folder added with the page's
     * "+", which lists whatever is in that folder whenever it is opened.
     */
    fun openLocalLibrary() {
        if (_detailStack.value.lastOrNull()?.browseId == LOCAL_LIBRARY_ID) return
        _detailStack.value += DetailPage(
            browseId = LOCAL_LIBRARY_ID,
            title = text(R.string.local_library),
            subtitle = "",
            thumbnailUrl = null,
            songs = UiState.Loading,
            type = BrowseType.OTHER,
            requestId = applePageRequests.incrementAndGet(),
            appleCatalogue = true,
        )
        if (localLibraryWatch == null) {
            // The first emission draws the page; every later one is a folder
            // added, renamed or removed, or a song put in a playlist.
            localLibraryWatch = viewModelScope.launch {
                combine(
                    com.music.bitchord.data.LocalFolderPlaylists.folders,
                    com.music.bitchord.data.spotify.LocalPlaylistStore.playlists,
                ) { _, _ -> }.collect { refreshLocalLibraryPage() }
            }
        } else {
            refreshLocalLibraryPage()
        }
    }

    /** Redraws Library › Local if it is open; [rescan] re-reads the device first. */
    fun refreshLocalLibraryPage(rescan: Boolean = false) {
        if (_detailStack.value.none { it.browseId == LOCAL_LIBRARY_ID }) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            if (rescan) LocalMediaRepository.invalidateLocalMusicCache()
            val songs = if (LocalMediaRepository.hasStoragePermission(context)) {
                LocalMediaRepository.getLocalMusic(context)
            } else {
                emptyList()
            }
            fun count(n: Int) = context.resources.getQuantityString(R.plurals.track_count_plural, n, n)
            // A file without a picture still has an address for one, which
            // left the card empty: only covers that open are used.
            val opens = HashMap<String, Boolean>()
            suspend fun covers(of: List<Song>): List<String> = withContext(Dispatchers.IO) {
                of.asSequence().mapNotNull { it.thumbnailUrl }.filter { it.isNotBlank() }.distinct().take(40).filter { url ->
                    !url.startsWith("content:") || opens.getOrPut(url) {
                        runCatching {
                            context.contentResolver.openInputStream(android.net.Uri.parse(url))?.use { it.read() >= 0 } == true
                        }.getOrDefault(false)
                    }
                }.take(4).toList()
            }
            fun List<String>.four() = takeIf { it.size == 4 }.orEmpty()
            val allCovers = covers(songs)
            val items = buildList {
                add(
                    ShelfItem(
                        title = text(R.string.local_all_songs),
                        subtitle = count(songs.size),
                        thumbnailUrl = allCovers.firstOrNull(),
                        mosaicArtworkUrls = allCovers.four(),
                        videoId = null,
                        browseId = "local:all",
                    ),
                )
                val downloaded = Downloads.snapshotSongs()
                if (downloaded.isNotEmpty()) {
                    add(
                        ShelfItem(
                            title = text(R.string.downloaded),
                            subtitle = count(downloaded.size),
                            thumbnailUrl = covers(downloaded).firstOrNull(),
                            mosaicArtworkUrls = covers(downloaded).four(),
                            videoId = null,
                            browseId = "local:downloads",
                        ),
                    )
                }
                com.music.bitchord.data.spotify.LocalPlaylistStore.folders().forEach { p ->
                    add(
                        ShelfItem(
                            title = p.title,
                            subtitle = context.getString(R.string.local_playlist_kind, count(p.songs.size)),
                            thumbnailUrl = covers(p.songs).firstOrNull(),
                            mosaicArtworkUrls = covers(p.songs).four(),
                            videoId = null,
                            browseId = p.browseId,
                            // Folder ids carry their creation time.
                            dateAdded = p.id.substringAfterLast('_').toLongOrNull()?.let { "%013d".format(it) },
                        ),
                    )
                }
                com.music.bitchord.data.LocalFolderPlaylists.folders.value.forEach { f ->
                    val inIt = songs.filter(f::holds)
                    add(
                        ShelfItem(
                            title = f.name,
                            subtitle = context.getString(R.string.local_folder_kind, count(inIt.size)),
                            thumbnailUrl = covers(inIt).firstOrNull(),
                            mosaicArtworkUrls = covers(inIt).four(),
                            videoId = null,
                            browseId = f.browseId,
                            dateAdded = "%013d".format(f.addedAt),
                        ),
                    )
                }
            }
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == LOCAL_LIBRARY_ID) {
                    it.copy(
                        songs = UiState.Success(emptyList()),
                        sections = listOf(HomeShelf(title = it.title, subtitle = "", items = items)),
                    )
                } else {
                    it
                }
            }
        }
    }

    /** One kind's page under Library > Movies and videos. */
    private fun savedVideosPage(page: DetailPage, saved: List<ShelfItem>): DetailPage {
        val kind = SavedVideoKind.entries.firstOrNull { SAVED_VIDEOS_PREFIX + it.key == page.browseId }
            ?: return page
        val mine = saved.filter { savedVideoKind(it) == kind }
        return page.copy(
            songs = if (mine.isEmpty()) {
                UiState.Error(
                    "${kind.label} you add to your library appear here. Hold one, or open " +
                        "it, and choose Add to Library.",
                )
            } else {
                UiState.Success(emptyList())
            },
            sections = if (mine.isEmpty()) {
                emptyList()
            } else {
                listOf(HomeShelf(title = kind.label, subtitle = "", items = mine))
            },
            thumbnailUrl = mine.firstOrNull()?.thumbnailUrl,
        )
    }

    /** Library's Radio page: the stations, episodes and interviews starred in the player. */
    private fun savedRadioPage(page: DetailPage, saved: List<ShelfItem>): DetailPage = page.copy(
        songs = if (saved.isEmpty()) {
            UiState.Error(
                "Radio stations, shows and interviews you star in the player appear here.",
            )
        } else {
            UiState.Success(emptyList())
        },
        sections = listOf(
            "Live Stations" to saved.filter { it.isLive },
            "Shows and Interviews" to saved.filter { !it.isLive },
        ).filter { it.second.isNotEmpty() }
            .map { (title, items) -> HomeShelf(title = title, subtitle = "", items = items) },
        thumbnailUrl = saved.firstOrNull()?.thumbnailUrl,
    )

    init {
        // An open saved page follows its list: a title removed from the
        // page's own menu, or a star taken off in the player, leaves it at once.
        viewModelScope.launch {
            AppSettings.appleSavedVideos.collect { saved ->
                if (_detailStack.value.none { it.browseId.startsWith(SAVED_VIDEOS_PREFIX) }) return@collect
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId.startsWith(SAVED_VIDEOS_PREFIX)) savedVideosPage(it, saved) else it
                }
            }
        }
        viewModelScope.launch {
            AppSettings.appleSavedRadio.collect { saved ->
                if (_detailStack.value.none { it.browseId == APPLE_RADIO_LIBRARY_ID }) return@collect
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == APPLE_RADIO_LIBRARY_ID) savedRadioPage(it, saved) else it
                }
            }
        }
    }

    /** A local Apple Library page — Pins or Recently Added — already in memory. */
    /** Reads a provider playlist page again, e.g. once the listener has signed in. */
    fun reloadProviderPlaylists(collection: String) {
        val browseId = "apple:library:$collection"
        if (_detailStack.value.lastOrNull()?.browseId != browseId) return
        _detailStack.value = _detailStack.value.dropLast(1)
        openAppleLibrary(collection)
    }

    /** The Playlists page's provider menu: another service's playlists in this page's place. */
    fun switchPlaylistProvider(collection: String) {
        val open = _detailStack.value.lastOrNull()?.browseId?.removePrefix("apple:library:")
        if (open == collection || open !in PLAYLIST_PROVIDER_PAGES) return
        AppSettings.setPlaylistSource(collection)
        _detailStack.value = _detailStack.value.dropLast(1)
        openAppleLibrary(collection)
    }

    /**
     * A page of another service's playlists (Library > Playlists, its provider menu):
     * opened at once with a spinner, filled when [read] answers.
     */
    /** Spotify's and YouTube Music's playlists as last read, drawn at once on a later visit. */
    private val providerPlaylists = mutableMapOf<String, List<ShelfItem>>()

    private fun openProviderPlaylists(
        collection: String,
        title: String,
        read: suspend () -> List<ShelfItem>,
    ) {
        val browseId = "apple:library:$collection"
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        val requestId = applePageRequests.incrementAndGet()
        val last = providerPlaylists[collection].orEmpty()
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = "",
            thumbnailUrl = last.firstOrNull()?.thumbnailUrl,
            songs = if (last.isEmpty()) UiState.Loading else UiState.Success(emptyList()),
            type = BrowseType.OTHER,
            requestId = requestId,
            appleCatalogue = true,
            sections = if (last.isEmpty()) emptyList() else listOf(HomeShelf(title = title, subtitle = "", items = last)),
        )
        viewModelScope.launch {
            val answer = runCatching { withContext(Dispatchers.IO) { read() } }
            answer.getOrNull()?.let { providerPlaylists[collection] = it }
            if (answer.isFailure && last.isNotEmpty()) return@launch
            _detailStack.value = _detailStack.value.map { page ->
                if (page.browseId != browseId || page.requestId != requestId) return@map page
                answer.fold(
                    onSuccess = { items ->
                        page.copy(
                            thumbnailUrl = items.firstOrNull()?.thumbnailUrl,
                            songs = if (items.isEmpty()) UiState.Error("No playlists yet") else UiState.Success(emptyList()),
                            sections = if (items.isEmpty()) emptyList()
                            else listOf(HomeShelf(title = title, subtitle = "", items = items)),
                        )
                    },
                    onFailure = { page.copy(songs = UiState.Error(it.message ?: text(R.string.failed))) },
                )
            }
        }
    }

    private fun pushAppleLocalLibraryPage(
        collection: String,
        title: String,
        items: List<ShelfItem>,
    ) {
        val browseId = "apple:library:$collection"
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = "",
            thumbnailUrl = items.firstOrNull()?.thumbnailUrl,
            songs = UiState.Success(emptyList()),
            sections = if (items.isEmpty()) {
                emptyList()
            } else {
                listOf(HomeShelf(title = title, subtitle = "", items = items))
            },
            type = BrowseType.OTHER,
            requestId = applePageRequests.incrementAndGet(),
            appleCatalogue = true,
        )
    }

    /**
     * A category the addon's manifest says it publishes but the four original
     * library routes do not cover. The generic `/library/{collection}` route
     * is asked for the first page and its rows are drawn like the others.
     */
    private suspend fun readAppleGenericCategory(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        browseId: String,
        requestId: Long,
        collection: String,
    ) {
        // A purchased TV/movie library often exceeds one 100-row page, and the
        // category is a complete list. Walk every page before drawing so the
        // in-page search and artist sort see the whole library, not page one.
        fun draw(result: Result<List<com.music.bitchord.data.apple.AppleItem>>) = result.fold(
            onSuccess = { items ->
                val rows = items.mapNotNull { it.shelfItem(handle.configId) }
                setApplePage(
                    browseId = browseId,
                    songs = if (rows.isEmpty()) {
                        UiState.Error(text(appleLibraryEmptyMessage(collection)))
                    } else {
                        UiState.Success(emptyList())
                    },
                    requestId = requestId,
                    sections = if (rows.isEmpty()) {
                        emptyList()
                    } else {
                        listOf(HomeShelf(
                            title = (_detailStack.value.firstOrNull { it.browseId == browseId }?.title).orEmpty(),
                            subtitle = "",
                            items = rows,
                        ))
                    },
                )
            },
            onFailure = { failure ->
                setApplePage(
                    browseId = browseId,
                    songs = UiState.Error(failure.friendly()),
                    requestId = requestId,
                )
            },
        )
        // Its first page as it was last read, at once.
        val kept = com.music.bitchord.data.apple.AppleCatalogue.keptLibrary(handle.baseUrl, collection, 100)
            ?.tracks?.takeIf { it.isNotEmpty() }
        if (!ownsApplePage(browseId, requestId)) return
        if (kept != null) draw(Result.success(kept))
        val fresh = com.music.bitchord.data.apple.AppleSources.libraryAll(handle = handle, collection = collection)
        if (!ownsApplePage(browseId, requestId) || kept != null && fresh.isFailure) return
        draw(fresh)
    }

    /** Library > Apple TV+ > TV Shows: every Apple TV+ series, as tiles that open the show. */
    private suspend fun readAppleTvShowsCategory(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        browseId: String,
        requestId: Long,
    ) {
        fun draw(result: Result<com.music.bitchord.data.apple.AppleTvPlusPage>) = result.fold(
            onSuccess = { page ->
                val rows = page.shelves.asSequence()
                    .flatMap { it.items.asSequence() }
                    .filter { it.kind == "show" && it.id.isNotBlank() }
                    .distinctBy { it.id }
                    .map { show ->
                        ShelfItem(
                            title = show.title,
                            subtitle = show.subtitle,
                            thumbnailUrl = show.artworkURL ?: show.wideArtworkURL,
                            videoId = null,
                            browseId = com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX + show.id,
                            description = show.description,
                        )
                    }
                    .toList()
                setApplePage(
                    browseId = browseId,
                    songs = if (rows.isEmpty()) {
                        UiState.Error("No Apple TV+ shows are available right now.")
                    } else {
                        UiState.Success(emptyList())
                    },
                    requestId = requestId,
                    sections = if (rows.isEmpty()) {
                        emptyList()
                    } else {
                        listOf(HomeShelf(title = "TV Shows", subtitle = "", items = rows))
                    },
                )
            },
            onFailure = { failure ->
                setApplePage(
                    browseId = browseId,
                    songs = UiState.Error(failure.friendly()),
                    requestId = requestId,
                )
            },
        )
        val kept = com.music.bitchord.data.apple.AppleCatalogue.keptTvPlus(handle.baseUrl, "all")
            ?.takeIf { it.shelves.isNotEmpty() }
        if (!ownsApplePage(browseId, requestId)) return
        if (kept != null) draw(Result.success(kept))
        val fresh = com.music.bitchord.data.apple.AppleCatalogue.tvPlusAll(handle.baseUrl)
        if (!ownsApplePage(browseId, requestId) || kept != null && fresh.isFailure) return
        draw(fresh)
    }

    /** Songs appear on page one and grow in place as later real pages arrive. */
/**
     * Marks every track of the listener's Favourite Songs as liked, so the
     * library's song rows can show Apple's star. Ratings changed this session
     * are left as they are (see LikeState.seedLiked).
     */
    private var appleFavouritesReadAt = 0L

    /** The library id of Favourite Songs, once read. */
    private var appleFavouritesId: String? = null

    /**
     * Reads Favourite Songs again when it is older than five minutes (or
     * [force]), so an Apple page's rows can star what the listener loves.
     */
    private fun refreshAppleFavourites(force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && appleFavouritesReadAt != 0L && now - appleFavouritesReadAt < 5 * 60_000L) return
        appleFavouritesReadAt = now
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return@launch
            runCatching { seedAppleFavourites(handle) }
        }
    }

    private suspend fun seedAppleFavourites(handle: com.music.bitchord.data.apple.AppleSources.Handle) {
        val favourites = com.music.bitchord.data.apple.AppleCatalogue
            .library(handle.baseUrl, "playlists", 0, 100)
            .getOrNull()?.tracks?.firstOrNull { it.isFavorites } ?: return
        appleFavouritesId = favourites.id
        val tracks = com.music.bitchord.data.apple.AppleSources
            .libraryTracks(handle, "playlists", favourites.id)
            .getOrNull().orEmpty()
        LikeState.seedLiked(tracks.mapTo(HashSet()) { it.song(handle.configId).videoId })
    }

    private suspend fun readAppleSongCategory(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        browseId: String,
        requestId: Long,
    ) {
        // Apple stars a favourite in this list. The favourites are the
        // tracks of Favourite Songs, read once alongside the list itself.
        refreshAppleFavourites(force = true)
        // The list as it was last read, at once. Page one of the fresh read
        // replaces it, and later pages grow it as before.
        val showedKept = com.music.bitchord.data.apple.AppleSources.keptLibrarySongPage(handle)
            ?.items
            ?.takeIf { it.isNotEmpty() }
            ?.let { kept ->
                _detailStack.value = _detailStack.value.updateAppleRequest(browseId, requestId) { current ->
                    if (current.songs is UiState.Loading) current.copy(songs = UiState.Success(kept)) else current
                }
                true
            } == true
        var offset = 0
        var first = true
        while (true) {
            val result = com.music.bitchord.data.apple.AppleSources.librarySongPage(handle, offset)
            if (!ownsApplePage(browseId, requestId)) return
            val page = result.getOrElse { failure ->
                // A copy already on screen stays rather than becoming an error.
                if (first && !showedKept) {
                    setApplePage(
                        browseId = browseId,
                        songs = UiState.Error(failure.friendly()),
                        requestId = requestId,
                    )
                }
                return
            }
            _detailStack.value = _detailStack.value.updateAppleRequest(browseId, requestId) { current ->
                val previous = (current.songs as? UiState.Success)?.data.orEmpty()
                val songs = if (first) page.items else previous + page.items
                current.copy(
                    songs = if (songs.isEmpty() && page.nextOffset == null) {
                        UiState.Error(text(appleLibraryEmptyMessage("songs")))
                    } else {
                        UiState.Success(songs)
                    },
                )
            }
            val next = page.nextOffset ?: return
            first = false
            offset = next
        }
    }

    /** Playlists, albums and artists use the same first-page/continuation contract. */
    private suspend fun readAppleShelfCategory(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        browseId: String,
        requestId: Long,
        collection: String,
    ) {
        val showedKept = com.music.bitchord.data.apple.AppleSources.keptLibraryShelfPage(handle, collection)
            ?.items
            ?.takeIf { it.isNotEmpty() }
            ?.let { kept ->
                _detailStack.value = _detailStack.value.updateAppleRequest(browseId, requestId) { current ->
                    if (current.songs !is UiState.Loading) {
                        current
                    } else {
                        current.copy(
                            songs = UiState.Success(emptyList()),
                            sections = listOf(HomeShelf(title = current.title, subtitle = "", items = kept)),
                        )
                    }
                }
                true
            } == true
        var offset = 0
        var first = true
        while (true) {
            val result = when (collection) {
                "playlists" -> com.music.bitchord.data.apple.AppleSources.libraryPlaylistPage(handle, offset)
                "albums" -> com.music.bitchord.data.apple.AppleSources.libraryAlbumPage(handle, offset)
                else -> com.music.bitchord.data.apple.AppleSources.libraryArtistPage(handle, offset)
            }
            if (!ownsApplePage(browseId, requestId)) return
            val page = result.getOrElse { failure ->
                // A copy already on screen stays rather than becoming an error.
                if (first && !showedKept) {
                    setApplePage(
                        browseId = browseId,
                        songs = UiState.Error(failure.friendly()),
                        requestId = requestId,
                    )
                }
                return
            }
            _detailStack.value = _detailStack.value.updateAppleRequest(browseId, requestId) { current ->
                val previous = current.sections.firstOrNull()?.items.orEmpty()
                val items = if (first) page.items else previous + page.items
                current.copy(
                    songs = if (items.isEmpty() && page.nextOffset == null) {
                        UiState.Error(text(appleLibraryEmptyMessage(collection)))
                    } else {
                        UiState.Success(emptyList())
                    },
                    sections = if (items.isEmpty()) {
                        emptyList()
                    } else {
                        listOf(HomeShelf(title = current.title, subtitle = "", items = items))
                    },
                )
            }
            val next = page.nextOffset ?: return
            first = false
            offset = next
        }
    }

    private fun ownsApplePage(browseId: String, requestId: Long): Boolean =
        _detailStack.value.any { it.browseId == browseId && it.requestId == requestId }

    private fun appleLibraryEmptyMessage(collection: String): Int =
        if (collection == "playlists") R.string.apple_library_empty_playlists else R.string.apple_library_empty

    /** Opens a directory link only when Apple supplied a supported typed destination. */
    fun openAppleEditorialLink(
        link: com.music.bitchord.data.model.AppleEditorialLink,
        radio: Boolean = false,
    ): Boolean {
        // A room can link straight at Apple TV. The TV+ routes already know
        // the title behind that `umc.` id, so the link opens in-app instead
        // of becoming an unsupported toast.
        val tvLink = Regex(
            """tv\.apple\.com/(?:[a-z]{2}/)?(movie|show)/[^/?#]+/(umc\.[A-Za-z0-9.]+)""",
        ).find(link.url)
        if (tvLink != null) {
            val kind = tvLink.groupValues[1]
            val contentId = tvLink.groupValues[2]
            if (kind == "movie") {
                loadAppleTvPlayback(kind = "movie", contentId = contentId)
            } else {
                loadAppleTvShow(contentId)
            }
            return true
        }
        val destination = link.destination ?: return false
        if (destination.kind !in setOf("room", "grouping", "charts", "concerts")) return false
        if (destination.kind != "concerts" && destination.id.isBlank()) return false
        openAppleEditorialDestination(
            destination = destination.copy(presentation = if (radio) "radio" else "new"),
            title = link.label,
        )
        return true
    }

    /**
     * Opens a parsed Apple web link inside the app when it names a page the
     * app draws, and reports whether it did. Replay is the caller's own UI
     * state, so it is left to the screen to open.
     */
    fun openAppleLink(
        url: String?,
        title: String = "",
        presentation: String = "new",
    ): Boolean = when (val target = com.music.bitchord.data.apple.parseAppleLinkTarget(url)) {
        is com.music.bitchord.data.apple.AppleLinkTarget.Destination -> {
            openAppleEditorialDestination(
                destination = target.destination.copy(presentation = presentation),
                title = title,
            )
            true
        }
        is com.music.bitchord.data.apple.AppleLinkTarget.Page -> {
            openDetail(browseId = target.browseId, title = title)
            true
        }
        com.music.bitchord.data.apple.AppleLinkTarget.Replay, null -> false
    }

    fun openAppleEditorialDestination(
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
        title: String,
        /** The first of the room's items, when a shelf already shows them: drawn until the rest are in. */
        known: List<ShelfItem> = emptyList(),
        /** The tapped card's real editorial hero, drawn while the room's rows load. */
        heroArtworkUrl: String? = null,
        heroIsEditorial: Boolean = false,
        /** Any editorial note the tapped card already carries. */
        description: String? = null,
    ) {
        val browseId = destination.appleDestinationBrowseId()
        if (_detailStack.value.lastOrNull()?.browseId == browseId) return
        val requestId = applePageRequests.incrementAndGet()
        val seedHero = heroArtworkUrl?.takeIf { it.isNotBlank() }
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = "",
            thumbnailUrl = null,
            songs = if (known.isEmpty()) UiState.Loading else UiState.Success(emptyList()),
            type = BrowseType.OTHER,
            description = description?.takeIf { it.isNotBlank() },
            heroArtworkUrl = seedHero,
            // A room's own banner is only what the room itself answers with.
            heroIsEditorial = heroIsEditorial && seedHero != null && destination.kind != "room",
            editorialDestination = destination,
            editorialElements = known.takeIf { it.isNotEmpty() }?.let {
                listOf(
                    com.music.bitchord.data.model.AppleEditorialElement(
                        id = destination.id, kind = "345", displayStyle = "", title = title, items = it,
                    ),
                )
            },
            requestId = requestId,
        )
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                if (known.isEmpty()) setApplePage(
                    browseId = browseId,
                    songs = UiState.Error(text(R.string.provider_apple_addon_needed)),
                    requestId = requestId,
                )
                return@launch
            }
            fun draw(content: com.music.bitchord.data.apple.AppleDestinationContent) {
                _detailStack.value = _detailStack.value.updateAppleRequest(browseId, requestId) {
                    val hero = content.heroArtworkUrl?.takeIf { url -> url.isNotBlank() }
                    it.copy(
                        title = content.title.ifBlank { it.title },
                        songs = UiState.Success(emptyList()),
                        editorialElements = content.elements,
                        concertHub = content.concertHub,
                        description = content.description.takeIf { text -> text.isNotBlank() } ?: it.description,
                        heroArtworkUrl = hero ?: it.heroArtworkUrl,
                        heroIsEditorial = if (hero != null) content.heroIsEditorial else it.heroIsEditorial,
                    )
                }
                val only = content.elements.singleOrNull()
                if (only != null) CoversAhead.grid(getApplication(), only.items)
                else CoversAhead.rows(getApplication(), content.elements.map { it.items })
                readLinkedPagesAhead(handle, content.elements)
            }
            // A kept schedule would show what was on then.
            val kept = if (destination.kind == "schedule") null
            else com.music.bitchord.data.apple.AppleSources.keptDestination(handle, destination)
            if (kept != null) draw(kept)
            com.music.bitchord.data.apple.AppleSources.editorialDestination(handle, destination)
                .onSuccess { content ->
                    if (content.elements.isEmpty() && content.concertHub == null) {
                        if (kept == null && known.isEmpty()) setApplePage(
                            browseId = browseId,
                            songs = UiState.Error(text(R.string.apple_browse_empty)),
                            requestId = requestId,
                        )
                    } else if (content != kept) {
                        draw(content)
                    }
                }
                .onFailure { failure ->
                    if (kept == null && known.isEmpty()) setApplePage(
                        browseId = browseId,
                        songs = UiState.Error(failure.friendly()),
                        requestId = requestId,
                    )
                }
        }
    }

    /** A genre tile, opened as the editorial page Apple publishes for it. */
    fun openAppleGenre(curatorId: String, name: String, artworkUrl: String? = null) {
        openAppleEditorial(curatorId, name, artworkUrl, ordinaryCurator = false)
    }

    /** Apple curators use groupings; ordinary curators use their playlist relationship. */
    private fun openAppleEditorial(
        curatorId: String,
        name: String,
        artworkUrl: String?,
        ordinaryCurator: Boolean,
    ) {
        if (name.isBlank()) return
        val browseId = if (ordinaryCurator) {
            com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX + curatorId
        } else {
            com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX + curatorId
        }
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = name,
            subtitle = "",
            // The card's own cover fills the page while Apple's shelves load.
            thumbnailUrl = artworkUrl,
            // Loading until Apple's shelves are in: the page draws their shape.
            songs = UiState.Loading,
            type = BrowseType.OTHER,
        )
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                setApplePage(browseId, UiState.Error(text(R.string.provider_apple_addon_needed)))
                return@launch
            }
            val kept = com.music.bitchord.data.apple.AppleSources.keptEditorial(handle, curatorId, ordinaryCurator)
            if (kept != null) applyAppleEditorial(browseId, kept)
            val result = if (ordinaryCurator) {
                com.music.bitchord.data.apple.AppleSources.curatorPage(handle, curatorId)
            } else {
                com.music.bitchord.data.apple.AppleSources.genrePage(handle, curatorId)
            }
            result.onSuccess { details ->
                val empty = details.heroes.isEmpty() && details.shelves.isEmpty()
                if (details != kept && !(empty && kept != null)) applyAppleEditorial(browseId, details)
            }.onFailure { failure ->
                if (_detailStack.value.firstOrNull { it.browseId == browseId }?.sections.isNullOrEmpty()) {
                    setApplePage(browseId, UiState.Error(failure.friendly()))
                }
            }
        }
    }

    private var pagesAheadJob: kotlinx.coroutines.Job? = null

    /**
     * Reads the section pages that what is on screen links to (the genre wall,
     * Moods, Decades, More to Explore), so a tap draws its page at once. The
     * newest screen wins; the listener's own taps and the song go first.
     */
    private fun readPagesAhead(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        genres: List<String>,
        destinations: List<com.music.bitchord.data.model.AppleEditorialDestination> = emptyList(),
    ) {
        if (genres.isEmpty() && destinations.isEmpty()) return
        pagesAheadJob?.cancel()
        pagesAheadJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(1_500)
            com.music.bitchord.data.apple.AppleSources.readAhead(
                handle,
                genres.take(PAGES_AHEAD_MAX),
                destinations.take(PAGES_AHEAD_MAX),
            )
        }
    }

    private fun readLinkedPagesAhead(
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        elements: List<com.music.bitchord.data.model.AppleEditorialElement>,
    ) {
        val prefix = com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX
        readPagesAhead(
            handle,
            genres = elements.flatMap { it.items }
                .mapNotNull { item -> item.browseId?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix) },
            destinations = elements.flatMap { it.links }.mapNotNull { it.destination },
        )
    }

    /** A genre's or curator's page, as Apple answered it, onto the open page. */
    private fun applyAppleEditorial(
        browseId: String,
        details: com.music.bitchord.data.apple.AppleEditorialDetails,
    ) {
                val empty = details.heroes.isEmpty() && details.shelves.isEmpty()
                CoversAhead.rows(getApplication(), details.shelves.map { it.items })
                setApplePage(
                    browseId = browseId,
                    songs = if (empty) {
                        UiState.Error(text(R.string.apple_browse_empty))
                    } else {
                        UiState.Success(emptyList())
                    },
                    sections = details.shelves,
                    editorialHeroes = details.heroes,
                )
                if (details.title.isNotBlank()) {
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId == browseId) page.copy(title = details.title) else page
                    }
                }
                details.header?.let { header ->
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != browseId) return@map page
                        page.copy(
                            title = header.name.ifBlank { page.title },
                            description = header.description.takeIf { it.isNotBlank() } ?: page.description,
                            heroArtworkUrl = header.heroArtworkURL ?: page.heroArtworkUrl,
                            curatorLogoUrl = header.logoURL,
                            curatorLogoColor = header.logoBackgroundColor,
                        )
                    }
                }
    }

    private fun openApplePage(
        browseId: String,
        title: String,
        subtitle: String,
        thumbnailUrl: String?,
        mosaicArtworkUrls: List<String> = emptyList(),
    ) {
        val album = browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX)
        val artist = browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX)
        val libraryAlbum =
            browseId.startsWith(com.music.bitchord.data.apple.AppleSources.LIB_ALBUM_PREFIX)
        // As its card looked: the moving cover, the tall picture, the colour.
        val look = if (artist) null else com.music.bitchord.data.apple.ReleaseLooks.of(browseId)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            mosaicArtworkUrls = mosaicArtworkUrls,
            heroArtworkUrl = look?.heroUrl,
            heroIsEditorial = look?.heroIsEditorial == true,
            pageBackgroundColor = look?.pageColour,
            motionArtworkUrl = look?.motionUrl,
            motionTallUrl = look?.motionTallUrl,
            motionPreviewUrl = look?.motionPreviewUrl,
            motionTallPreviewUrl = look?.motionTallPreviewUrl,
            type = when {
                album || libraryAlbum -> BrowseType.ALBUM
                artist -> BrowseType.ARTIST
                else -> BrowseType.PLAYLIST
            },
            // Apple's layout from the first frame. Without it the page drew
            // the generic blown-up cover while loading and switched to
            // Apple's header when the tracks landed: a one-frame flash with
            // the old header's fade line across it.
            appleCatalogue = true,
        )
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                setApplePage(browseId, UiState.Error(text(R.string.provider_apple_addon_needed)))
                return@launch
            }
            // The page as it was last opened, drawn at once: the tracks and
            // the page's details. The fresh answer below replaces it, or, if
            // that fails, it stays.
            val showedKept = run {
                val src = com.music.bitchord.data.apple.AppleSources
                val keptDetail = when {
                    album -> src.keptCatalogDetail(handle, "albums", browseId.removePrefix(src.ALBUM_PREFIX))
                    artist -> src.keptCatalogDetail(handle, "artists", browseId.removePrefix(src.ARTIST_PREFIX))
                    else -> null
                }
                val keptItems = keptDetail?.tracks ?: when {
                    album || artist -> null
                    libraryAlbum -> src.keptLibraryTracks(handle, "albums", browseId.removePrefix(src.LIB_ALBUM_PREFIX))
                    else -> src.keptLibraryTracks(handle, "playlists", browseId.removePrefix(src.PAGE_PREFIX))
                }
                if (keptItems.isNullOrEmpty()) return@run false
                if (_detailStack.value.none { it.browseId == browseId && it.songs is UiState.Loading }) return@run false
                setApplePage(
                    browseId = browseId,
                    songs = UiState.Success(keptItems.map { it.song(handle.configId) }),
                    sections = (
                        if (artist && keptDetail?.related.isNullOrEmpty()) {
                            src.keptArtistShelves(handle, browseId.removePrefix(src.ARTIST_PREFIX), text(R.string.albums))
                        } else {
                            emptyList()
                        }
                        ) + keptDetail?.related.orEmpty().mapNotNull { it.pageShelf(handle.configId) },
                    appleMeta = keptDetail?.meta,
                    songsRoomId = keptDetail?.tracksRoomId,
                )
                true
            }
            // An artist's albums, for an addon that sends the page without its rows.
            suspend fun artistAlbums() =
                com.music.bitchord.data.apple.AppleSources.artistShelves(
                    handle = handle,
                    artistId = browseId.removePrefix(
                        com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX,
                    ),
                    albumsTitle = text(R.string.albums),
                )
            val detail = when {
                album -> com.music.bitchord.data.apple.AppleSources.catalogDetail(
                    handle = handle,
                    kind = "albums",
                    id = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX),
                )
                artist -> com.music.bitchord.data.apple.AppleSources.catalogDetail(
                    handle = handle,
                    kind = "artists",
                    id = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.ARTIST_PREFIX),
                )
                else -> null
            }
            // A long playlist's first songs, up while the rest come in.
            var showedFirst = false
            val onFirst: (List<com.music.bitchord.data.apple.AppleItem>) -> Unit = { items ->
                if (!showedKept) {
                    showedFirst = true
                    setApplePage(browseId, UiState.Success(items.map { it.song(handle.configId) }))
                }
            }
            val rows = when {
                detail != null -> detail.map { it.tracks }
                // An album of the listener's own: the library's copy, asked
                // of the library, because that is where it lives.
                libraryAlbum -> com.music.bitchord.data.apple.AppleSources.libraryTracks(
                    handle = handle,
                    collection = "albums",
                    collectionId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.LIB_ALBUM_PREFIX),
                    onFirst = onFirst,
                )
                else -> com.music.bitchord.data.apple.AppleSources.libraryTracks(
                    handle = handle,
                    collection = "playlists",
                    collectionId = browseId.removePrefix(com.music.bitchord.data.apple.AppleSources.PAGE_PREFIX),
                    onFirst = onFirst,
                )
            }
            val meta = detail?.getOrNull()?.meta
            val related = detail?.getOrNull()?.related.orEmpty().mapNotNull { it.pageShelf(handle.configId) }
            // An artist's page also carries their albums, as the shelf the
            // page opens with. The heading is localised here, where the
            // resources are; the data layer only knows the rows.
            val sections = if (artist && related.isEmpty()) {
                artistAlbums().getOrNull().orEmpty()
            } else {
                related
            }
            if (rows.isFailure && (showedKept || showedFirst)) return@launch
            setApplePage(
                browseId = browseId,
                songs = rows.fold(
                    onSuccess = { items ->
                        if (items.isEmpty()) {
                            UiState.Error(text(R.string.spotify_empty_tracks))
                        } else {
                            val songs = items.map { it.song(handle.configId) }
                            // An album's motion artwork belongs to every
                            // track on it. Hand it to the player now, so the
                            // cover moves without a second catalogue search.
                            if (album) {
                                com.music.bitchord.data.canvas.CanvasRepository.rememberAlbumMotion(
                                    songs = songs,
                                    tallUrl = meta?.motionTallURL,
                                    squareUrl = meta?.motionArtworkURL,
                                )
                            }
                            UiState.Success(songs)
                        }
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                ),
                sections = sections,
                appleMeta = meta,
                songsRoomId = detail?.getOrNull()?.tracksRoomId,
            )
        }
    }

    /**
     * Opens a whole shelf — every card in the group whose heading was tapped.
     *
     * The items are already in memory, so this pushes the page and nothing is
     * fetched: the detail screen draws the shelf as a grid, and Back returns
     * to the tab it came from.
     */
    fun openShelfPage(shelf: HomeShelf) {
        if (shelf.items.isEmpty()) return
        val room = com.music.bitchord.data.model.roomOf(shelf.roomId)
        // The shelf is the first 20 of Apple's room. Songs keep this page's
        // list and get the rest below; everything else opens as the room.
        val songs = shelf.items.any { it.videoId != null }
        if (room != null && !songs) {
            openAppleEditorialDestination(room, shelf.title, known = shelf.items)
            return
        }
        val id = SHELF_PAGE_PREFIX + shelf.title.lowercase().replace(' ', '-')
        if (_detailStack.value.lastOrNull()?.browseId == id) return
        _detailStack.value += DetailPage(
            browseId = id,
            title = shelf.title,
            subtitle = "",
            thumbnailUrl = shelf.items.firstOrNull()?.thumbnailUrl,
            songs = UiState.Success(emptyList()),
            type = BrowseType.OTHER,
            // The page carries its own shelf. Side state alone was not
            // enough: the root resets it whenever the top page changes, which
            // is exactly what opening this page does, so it drew empty.
            sections = listOf(shelf),
        )
        CoversAhead.grid(getApplication(), shelf.items)
        if (room != null) fillShelfPage(id, shelf.roomId, room)
    }

    /** The rest of an open song shelf, from Apple's room: the kept copy at once, then the live one. */
    private fun fillShelfPage(
        pageId: String,
        roomId: String,
        room: com.music.bitchord.data.model.AppleEditorialDestination,
    ) = viewModelScope.launch {
        val src = com.music.bitchord.data.apple.AppleSources
        val handle = src.handle() ?: return@launch
        fun draw(content: com.music.bitchord.data.apple.AppleDestinationContent) {
            val items = content.elements.singleOrNull()?.items.orEmpty()
            _detailStack.value = _detailStack.value.map { page ->
                val shown = page.sections.firstOrNull()
                if (page.browseId != pageId || shown?.roomId != roomId || items.size < shown.items.size) {
                    page
                } else {
                    page.copy(sections = listOf(shown.copy(items = items)))
                }
            }
        }
        src.keptDestination(handle, room)?.let(::draw)
        src.editorialDestination(handle, room).onSuccess(::draw)
    }

    /**
     * Opens one catalogue lockup the search page draws — an album or a
     * playlist Apple published. The row's page is read from the catalogue,
     * not from the listener's library: the wall is Apple's catalogue, and an
     * id that came from it is not the copy the library holds.
     */
    fun openAppleCatalogueRow(item: ShelfItem) {
        val browseId = item.browseId ?: return
        val isAlbum = browseId.startsWith(com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX)
        val isPlaylist = browseId.startsWith(com.music.bitchord.data.apple.AppleSources.CPAGE_PREFIX)
        if (!isAlbum && !isPlaylist) return
        com.music.bitchord.data.apple.ReleaseLooks.remember(item)
        // What any card of this release has told so far: a search row carries
        // only its title and cover.
        val look = com.music.bitchord.data.apple.ReleaseLooks.of(browseId)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = item.title,
            subtitle = item.subtitle,
            thumbnailUrl = item.thumbnailUrl,
            songs = UiState.Loading,
            type = if (isAlbum) BrowseType.ALBUM else BrowseType.PLAYLIST,
            // The row that opened the page already knew its editorial hero and
            // wash. Carrying them avoids a frame of black theme colour and a
            // header that starts on the square cover, then switches.
            description = item.description.takeIf { it.isNotBlank() },
            heroArtworkUrl = look?.heroUrl ?: item.heroArtworkUrl,
            heroIsEditorial = look?.heroIsEditorial == true || look?.heroUrl == null && item.heroArtworkUrl != null,
            pageBackgroundColor = look?.pageColour ?: item.pageBackgroundColor,
            motionArtworkUrl = look?.motionUrl ?: item.motionArtworkUrl,
            motionTallUrl = look?.motionTallUrl ?: item.motionTallUrl,
            motionPreviewUrl = look?.motionPreviewUrl ?: item.motionPreviewUrl,
            motionTallPreviewUrl = look?.motionTallPreviewUrl ?: item.motionTallPreviewUrl,
            appleCatalogue = true,
        )
        viewModelScope.launch {
            val handle = com.music.bitchord.data.apple.AppleSources.handle()
            if (handle == null) {
                setApplePage(browseId, UiState.Error(text(R.string.provider_apple_addon_needed)))
                return@launch
            }
            val kind = if (isAlbum) "albums" else "playlists"
            val id = browseId.removePrefix(
                if (isAlbum) {
                    com.music.bitchord.data.apple.AppleSources.ALBUM_PREFIX
                } else {
                    com.music.bitchord.data.apple.AppleSources.CPAGE_PREFIX
                },
            )
            // The page as it was last opened, at once; the fresh answer
            // replaces it when it lands (or, if that fails, it stays).
            val kept = com.music.bitchord.data.apple.AppleSources.keptCatalogDetail(handle, kind, id)
                ?.takeIf { it.tracks.isNotEmpty() }
            if (kept != null) publishAppleCatalogueRow(browseId, isAlbum, handle, Result.success(kept))
            val detail = com.music.bitchord.data.apple.AppleSources.catalogDetail(
                handle = handle,
                kind = kind,
                id = id,
            )
            if (detail.isFailure && kept != null) return@launch
            publishAppleCatalogueRow(browseId, isAlbum, handle, detail)
        }
    }

    private fun publishAppleCatalogueRow(
        browseId: String,
        isAlbum: Boolean,
        handle: com.music.bitchord.data.apple.AppleSources.Handle,
        detail: Result<com.music.bitchord.data.apple.AppleRecommendationResponse>,
    ) {
            val related = detail.getOrNull()?.related.orEmpty().mapNotNull { it.pageShelf(handle.configId) }
            setApplePage(
                browseId = browseId,
                songs = detail.fold(
                    onSuccess = { page ->
                        if (page.tracks.isEmpty()) {
                            UiState.Error(text(R.string.spotify_empty_tracks))
                        } else {
                            val songs = page.tracks.map { it.song(handle.configId) }
                            if (isAlbum) {
                                com.music.bitchord.data.canvas.CanvasRepository.rememberAlbumMotion(
                                    songs = songs,
                                    tallUrl = page.meta?.motionTallURL,
                                    squareUrl = page.meta?.motionArtworkURL,
                                )
                            }
                            UiState.Success(songs)
                        }
                    },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                ),
                sections = related,
                appleMeta = detail.getOrNull()?.meta,
            )
    }

    /** Publishes the rows and shelves of an open Apple page. */
    private fun setApplePage(
        browseId: String,
        songs: UiState<List<Song>>,
        sections: List<HomeShelf> = emptyList(),
        editorialHeroes: List<EditorialHero>? = null,
        requestId: Long? = null,
        appleMeta: com.music.bitchord.data.apple.ApplePageMeta? = null,
        songsRoomId: String? = null,
    ) {
        if (appleMeta != null && com.music.bitchord.data.apple.ReleaseLooks.isRelease(browseId)) {
            com.music.bitchord.data.apple.ReleaseLooks.remember(
                browseId,
                com.music.bitchord.data.apple.ReleaseLooks.look(
                    hero = appleMeta.heroArtworkURL,
                    heroIsEditorial = appleMeta.heroIsEditorial,
                    pageColour = appleMeta.pageBackgroundColor,
                    motion = appleMeta.motionArtworkURL,
                    motionTall = appleMeta.motionTallURL,
                    motionPreview = appleMeta.motionPreviewURL,
                    motionTallPreview = appleMeta.motionTallPreviewURL,
                ),
            )
        }
        // Apple stars a loved track on every page it appears on.
        if (songs is UiState.Success && songs.data.isNotEmpty()) refreshAppleFavourites()
        _detailStack.value = _detailStack.value.map {
            if (it.browseId != browseId || requestId != null && it.requestId != requestId) {
                return@map it
            }
            // A page that already has its shelves keeps them. The genre page
            // fills in ten sections and a loader that knows nothing about
            // them lands afterwards; replacing them with nothing is how a
            // genre came to show a single row.
            val kept = if (sections.isEmpty() && it.sections.isNotEmpty()) it.sections else sections
            it.copy(
                songs = songs,
                sections = kept,
                songsRoomId = songsRoomId ?: it.songsRoomId,
                editorialHeroes = editorialHeroes ?: it.editorialHeroes,
                heroArtworkUrl = appleMeta?.heroArtworkURL ?: it.heroArtworkUrl,
                heroIsEditorial = appleMeta?.heroIsEditorial ?: it.heroIsEditorial,
                pageBackgroundColor = appleMeta?.pageBackgroundColor ?: it.pageBackgroundColor,
                artworkBgColor = appleMeta?.artworkBgColor ?: it.artworkBgColor,
                motionArtworkUrl = appleMeta?.motionArtworkURL ?: it.motionArtworkUrl,
                motionTallUrl = appleMeta?.motionTallURL ?: it.motionTallUrl,
                motionPreviewUrl = appleMeta?.motionPreviewURL ?: it.motionPreviewUrl,
                motionTallPreviewUrl = appleMeta?.motionTallPreviewURL ?: it.motionTallPreviewUrl,
                description = appleMeta?.description?.takeIf { value -> value.isNotBlank() }
                    ?: appleMeta?.subtitle?.takeIf { value -> value.isNotBlank() }
                    ?: it.description,
                genre = appleMeta?.genre?.takeIf { value -> value.isNotBlank() } ?: it.genre,
                releaseDate = appleMeta?.releaseDate ?: it.releaseDate,
                copyright = appleMeta?.copyright ?: it.copyright,
                recordLabel = appleMeta?.recordLabel ?: it.recordLabel,
                trackCount = appleMeta?.trackCount ?: it.trackCount,
                durationMs = appleMeta?.durationMs ?: it.durationMs,
                curator = appleMeta?.curator ?: it.curator,
                curatorBrowseId = appleMeta?.curatorId?.takeIf { id -> id.isNotBlank() }?.let { id ->
                    when (appleMeta.curatorType) {
                        "apple-curators" -> com.music.bitchord.data.apple.AppleSources.GENRE_PREFIX + id
                        "curators" -> com.music.bitchord.data.apple.AppleSources.CURATOR_PREFIX + id
                        else -> null
                    }
                } ?: it.curatorBrowseId,
                lastUpdated = appleMeta?.lastModified ?: it.lastUpdated,
                qualityBadges = appleMeta?.audioBadges.orEmpty().ifEmpty { it.qualityBadges },
                digitalMaster = appleMeta?.digitalMaster ?: it.digitalMaster,
                appleCatalogue = true,
                library = appleMeta?.inLibrary?.let { saved ->
                    LibraryState(playlistId = browseId, saved = saved)
                } ?: it.library
                    // An album opened from the library is in it.
                    ?: LibraryState(playlistId = browseId, saved = true)
                        .takeIf { browseId.startsWith(com.music.bitchord.data.apple.AppleSources.LIB_ALBUM_PREFIX) },
            )
        }
    }

    private fun openSpotifyPage(browseId: String, title: String, subtitle: String, thumbnailUrl: String?) {
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        // The page's own job, kept so that Play can wait for it. A Spotify
        // page is read in two stages — the tracks arrive, then each one is
        // matched to something this app can play — and Play pressed between
        // the two stages used to queue only the rows that had already
        // matched: eight songs of a daily mix, and nothing after them.
        val job = viewModelScope.launch {
            val playlistId = browseId.removePrefix(SPOTIFY_PAGE_PREFIX)
            fun setSongs(songs: UiState<List<Song>>) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(songs = songs) else it
                }
            }
            // The list only had a thumbnail; the full-size cover replaces it
            // once this page has asked for it.
            launch {
                val cover = runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull() ?: return@launch
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(thumbnailUrl = cover) else it
                }
            }
            val tracks = runCatching {
                SpotifyLibrary.tracks(playlistId) { soFar ->
                    setSongs(UiState.Success(soFar.map { it.asPendingSong() }))
                }
            }.getOrElse {
                setSongs(UiState.Error(it.message ?: text(R.string.failed)))
                return@launch
            }
            if (tracks.isEmpty()) {
                setSongs(UiState.Error(text(R.string.spotify_empty_tracks)))
                return@launch
            }
            matchSpotifyTracks(browseId, tracks, ::setSongs)
        }
        spotifyPageJobs[browseId] = job
    }

    /**
     * The songs of a Spotify page that this app can actually play.
     *
     * The rows that have been matched keep the id they were matched to. The
     * rows that have not are left out: they carry no playable id of their
     * own, and a queue that holds them is a queue that stops early.
     *
     * The page's own matching job is *not* waited for. It used to be, and a
     * Play pressed in the middle of it sat silent for as long as the matcher
     * took — half a minute on a slow connection — before the first song
     * started. A row that has not been matched yet is queued as its own
     * Spotify catalogue entry instead, and the player resolves it by name
     * when it plays.
     */
    fun resolvedSpotifySongs(browseId: String): List<Song> {
        val list = (_detailStack.value.firstOrNull { it.browseId == browseId }?.songs as? UiState.Success<List<Song>>)
            ?.data.orEmpty()
        return list.filterNot { it.isUnresolvedSpotify }
    }

    private fun SpotifyTrack.asPendingSong() = Song(
        videoId = SPOTIFY_PENDING_PREFIX + id,
        title = title,
        artist = artist,
        thumbnailUrl = imageUrl,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        albumName = album,
    )

    /**
     * An album, an artist or a category from Spotify's home.
     *
     * The page is pushed with what the card already knew — its title, its
     * picture — and fills in when Spotify answers: its own name, its own
     * cover, its tracks and its shelves.
     *
     * The tracks are matched to what this app can play the same way a
     * playlist's are: the rows go up as soon as they are read, marked as
     * still waiting for their YouTube Music version, and the matches swap in
     * as they arrive. A page of forty tracks that takes a minute to match is
     * a page that can be played from while it finishes.
     */
    private fun openSpotifyCollection(
        browseId: String,
        title: String,
        subtitle: String,
        thumbnailUrl: String?,
    ) {
        val artist = browseId.startsWith(SPOTIFY_ARTIST_PREFIX)
        val album = browseId.startsWith(SPOTIFY_ALBUM_PREFIX)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = when {
                artist -> BrowseType.ARTIST
                album -> BrowseType.ALBUM
                else -> BrowseType.OTHER
            },
        )
        viewModelScope.launch {
            fun setSongs(songs: UiState<List<Song>>) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(songs = songs) else it
                }
            }
            fun fillIn(page: SpotifyPages.Page) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId != browseId) return@map it
                    it.copy(
                        title = page.title.ifBlank { it.title },
                        subtitle = page.subtitle.ifBlank { it.subtitle },
                        thumbnailUrl = page.imageUrl ?: it.thumbnailUrl,
                        sections = page.shelves,
                    )
                }
            }
            val page = runCatching {
                when {
                    artist -> SpotifyPages.artist(browseId.removePrefix(SPOTIFY_ARTIST_PREFIX))
                    album -> SpotifyPages.album(browseId.removePrefix(SPOTIFY_ALBUM_PREFIX))
                    else -> SpotifyPages.category(browseId.removePrefix(SPOTIFY_CATEGORY_PREFIX))
                }
            }.getOrElse { error ->
                // A category has no tracks of its own — it is shelves of
                // playlists and albums — so an empty track list is not a
                // failure there. It is only a failure when the page has
                // nothing at all.
                setSongs(UiState.Error(error.message ?: text(R.string.failed)))
                return@launch
            }
            fillIn(page)
            if (page.tracks.isEmpty()) {
                // Nothing to match, but the shelves are still the page.
                setSongs(UiState.Success(emptyList()))
                return@launch
            }
            matchSpotifyTracks(browseId, page.tracks, ::setSongs)
        }
    }

    /**
     * The tracks of a Spotify page, matched to what this app will play.
     *
     * Shared by the playlist page and the collection pages, because the
     * matching is the same: a row goes up as soon as the track is read, each
     * marked as still waiting for its YouTube Music version, and the matches
     * swap in as they arrive — so the page can be played from before the last
     * song has been found.
     */
    private suspend fun matchSpotifyTracks(
        browseId: String,
        tracks: List<SpotifyTrack>,
        setSongs: (UiState<List<Song>>) -> Unit,
    ) {
        setSongs(UiState.Success(tracks.map { it.asPendingSong() }))
        val gate = Semaphore(SPOTIFY_MATCH_PARALLELISM)
        // Children inherit this ViewModel's Main dispatcher. Collect resolved
        // indices here and copy/publish the growing page once per batch rather
        // than once per track; matching and playback prefetch stay unchanged.
        val pending = mutableMapOf<Int, Song>()

        fun publishResolved() {
            if (pending.isEmpty()) return
            val resolved = pending.toMap()
            pending.clear()
            _detailStack.value = _detailStack.value.map { page ->
                val list = (page.songs as? UiState.Success<List<Song>>)?.data
                if (page.browseId == browseId && list != null) {
                    val updated = list.toMutableList()
                    resolved.forEach { (index, song) ->
                        if (index < updated.size) updated[index] = song
                    }
                    page.copy(songs = UiState.Success(updated))
                } else page
            }
        }

        coroutineScope {
            tracks.forEachIndexed { index, track ->
                launch {
                    gate.withPermit {
                        // The page may have been closed while the search was
                        // running; the match is then thrown away rather than
                        // pushed onto a page that is no longer there.
                        if (_detailStack.value.none { it.browseId == browseId }) return@withPermit
                        val match = runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                        // A track no source could be matched to is still a row
                        // of Spotify's catalogue, and it is still playable: the
                        // player asks the enabled sources for the recording by
                        // name when the row is reached (see the `spotify:`
                        // resolver in [com.music.bitchord.playback.PlaybackService]).
                        //
                        // It used to be written as a missing row instead, and
                        // that was the greyed-out, unclickable row the
                        // listener saw: a playlist whose tracks the matcher
                        // had not found was a playlist that could not be
                        // played, when the only thing that had failed was a
                        // lookup done before the row was ever pressed.
                        val found = match?.copy(thumbnailUrl = match.thumbnailUrl ?: track.imageUrl)
                            ?: SpotifyHomeSource.songFor(track)
                        pending[index] = found
                        if (pending.size >= SPOTIFY_MATCH_PUBLISH_BATCH) publishResolved()
                    }
                }
            }
        }
        publishResolved()
    }

    /**
     * A folder from Library › Local: whatever audio is in it right now,
     * read from the same device scan Local Music uses.
     */
    private suspend fun folderPlaylistState(browseId: String): UiState<List<Song>> {
        val context = getApplication<Application>()
        if (!LocalMediaRepository.hasStoragePermission(context)) {
            return UiState.Error(text(R.string.storage_required_read))
        }
        val folder = com.music.bitchord.data.FolderPlaylist.pathOf(browseId)
            ?.let(com.music.bitchord.data.LocalFolderPlaylists::find)
            ?: return UiState.Error(text(R.string.local_folder_empty))
        val songs = LocalMediaRepository.getLocalMusic(context).filter(folder::holds)
        return if (songs.isEmpty()) UiState.Error(text(R.string.local_folder_empty)) else UiState.Success(songs)
    }

    fun reloadLocalDetail(browseId: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val localPlaylist = com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId)
            val remote = remoteLibrary(browseId)
            val state: UiState<List<Song>> = when {
                localPlaylist != null -> {
                    if (localPlaylist.songs.isEmpty()) {
                        UiState.Error(
                            text(
                                if (localPlaylist.isFolder) R.string.folder_empty else R.string.spotify_import_empty_playlist,
                            ),
                        )
                    } else {
                        UiState.Success(localPlaylist.songs)
                    }
                }
                remote != null -> remoteSongsState(remote)
                Downloads.recordIdOf(browseId) != null -> {
                    val songs = downloadedPlaylist(browseId)
                    if (songs.isEmpty()) UiState.Error(text(R.string.downloaded_playlist_empty))
                    else UiState.Success(songs)
                }
                browseId == "local:downloads" -> {
                    Downloads.snapshotSongs().takeIf { it.isNotEmpty() }?.let { snap ->
                        _detailStack.value = _detailStack.value.map {
                            if (it.browseId == browseId) it.copy(songs = UiState.Success(snap)) else it
                        }
                    }
                    val songs = Downloads.getDownloadedSongs(context)
                    if (songs.isEmpty()) UiState.Error("No downloaded tracks")
                    else UiState.Success(songs)
                }
                browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
                browseId.startsWith(com.music.bitchord.data.FolderPlaylist.PREFIX) -> folderPlaylistState(browseId)
                browseId == "local:all" -> {
                    if (!LocalMediaRepository.hasStoragePermission(context)) {
                        UiState.Error(text(R.string.storage_required_read))
                    } else {
                        val songs = LocalMediaRepository.getLocalMusic(context)
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    }
                }
                else -> return@launch
            }
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) {
                    it.copy(songs = state)
                } else it
            }
        }
    }

    /**
     * The tracks of the downloaded playlist [browseId] names that are still on
     * disk, in the order the playlist had.
     *
     * The download record already names those files, so opening this page must
     * not scan every unrelated download first. [Downloads.getCollectionSongs]
     * verifies only this collection and still collapses aliases that point to
     * the same saved file.
     *
     * Empty is the honest answer for a record whose files have all been deleted
     * from under it, and callers turn that into an empty-state message rather than
     * into a blank page.
     */
    private suspend fun downloadedPlaylist(browseId: String): List<Song> {
        val id = Downloads.recordIdOf(browseId) ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The downloaded copy of the release YouTube calls [browseId], if there
     * is one. A playlist is filed under whichever id it was downloaded from,
     * which may or may not carry the `VL` its page id does.
     */
    /**
     * Stamp each row with the file it can play, from the download index.
     *
     * One map read per row — no `openFileDescriptor`, no directory walk, no
     * network — so a cached list knows what is on the disk before the first
     * request has even been sent. Rows cached before this existed get their
     * file here too, which is why the codec change is a nicety and not a
     * migration: without it a liked-and-downloaded song still played as a
     * stream out of the cache.
     */
    private fun List<Song>.withLocalFiles(): List<Song> {
        val saved = Downloads.saved.value
        val formats = Downloads.savedMetadata
        if (saved.isEmpty()) return this
        return map { song ->
            val uri = song.localUri ?: saved[song.videoId] ?: return@map song
            song.copy(
                localUri = uri,
                downloadFormat = song.downloadFormat ?: formats[song.videoId]?.downloadFormat,
            )
        }
    }

    /**
     * The collection [browseId] names, in saved order — the record's own answer.
     *
     * No disk I/O, which is the entire point: the verified listing this used to
     * call opens a file descriptor per track, and it was awaited *before* the
     * page painted anything, so a downloaded playlist showed a spinner for as
     * long as the verification took — and again on the next cold start, because
     * the memo behind it is per process. Paint these rows, then let the
     * verified pass replace them and drop anything that is no longer there.
     */
    private fun downloadedCollectionId(browseId: String): String? {
        val bare = browseId.removePrefix("VL")
        return Downloads.collections.value.keys.firstOrNull { it.removePrefix("VL") == bare }
    }

    private fun snapshotOf(browseId: String): List<Song> {
        val id = downloadedCollectionId(browseId) ?: return emptyList()
        return Downloads.snapshotCollectionSongs(id)
    }

    private suspend fun downloadedCopyOf(browseId: String): List<Song> {
        val id = downloadedCollectionId(browseId) ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The Cached songs folder: the YouTube tracks the song cache
     * is holding, most recently played first. See [AudioCache.cachedSongs].
     */
    private suspend fun cachedSongsState(): UiState<List<Song>> {
        val songs = AudioCache.cachedSongs().map { it.song }
        return if (songs.isEmpty()) UiState.Error(text(R.string.cached_songs_empty)) else UiState.Success(songs)
    }

    /**
     * Follows a detail page's continuations in the background, appending each
     * page to what is already being read.
     *
     * A playlist of a few hundred tracks is several round trips, and taking
     * them before showing anything meant a spinner for all of them. Growing
     * the list underneath the reader is also what makes it safe to keep
     * following continuations however deep the playlist runs — nobody is
     * waiting on the last one — so a playlist past YouTube's ~1000-track,
     * ten-page shelf still loads to the end instead of stopping there.
     *
     * Stops the moment the page leaves the stack: there is no one to append
     * for. A page that adds nothing new (below) is the other exit, for a feed
     * that loops back on itself instead of running dry.
     *
     * An endless mix — a Super Mix, an artist radio — has no last page, so
     * following its continuation here would fetch one page after another for
     * as long as the app is alive. Its next page is kept on the page instead
     * and asked for as the listener scrolls to the end of the list — see
     * [loadMoreDetail].
     */
    private fun fillIn(browseId: String, token: String, artworkFallback: String?) {
        viewModelScope.launch {
            // Publish and draw the first response before spending the shared
            // connection on page two. On a long playlist the continuation can
            // otherwise start in the same main-loop turn as the state update,
            // making a ready first screen feel as if it were still loading.
            delay(150)
            var next: String? = token
            while (next != null) {
                val fetched = YtMusicRepository.moreSongs(next).getOrNull() ?: return@launch
                val stack = _detailStack.value
                val index = stack.indexOfFirst { it.browseId == browseId }
                if (index < 0) return@launch
                val current = stack[index]
                val existing = (current.songs as? UiState.Success)?.data ?: return@launch
                val known = existing.mapTo(HashSet()) { it.videoId }
                val rawAdded = fetched.songs.filter { known.add(it.videoId) }
                val added = rawAdded.withoutBlockedArtists().withArtwork(artworkFallback)
                // Suggestions can arrive on a later page than the real
                // tracks, once the playlist's own continuation runs dry —
                // see parsePlaylistShelf — so they're tracked separately
                // rather than folded into [known].
                val knownSuggested = current.suggestedSongs.mapTo(HashSet()) { it.videoId }
                val rawSuggested = fetched.suggested
                    .filter { it.videoId !in known && knownSuggested.add(it.videoId) }
                val addedSuggested = rawSuggested.withoutBlockedArtists().withArtwork(artworkFallback)
                // A page with nothing new on it means the feed has looped back
                // rather than run dry with a token still attached.
                if (rawAdded.isEmpty() && rawSuggested.isEmpty()) return@launch
                _detailStack.value = stack.toMutableList().also {
                    it[index] = current.copy(
                        songs = UiState.Success(existing + added),
                        suggestedSongs = current.suggestedSongs + addedSuggested,
                    )
                }
                if (browseId == YtMusicRepository.LIKED_MUSIC && added.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        LikedCache.mergeBottom(listenerKey(), added)
                    }
                }
                next = fetched.continuation
                if (browseId.isEndlessMix()) {
                    // Hand the next page to the screen instead of taking it
                    // here: the mix grows when the listener reaches the end of
                    // the list, and not one request at a time in the dark.
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId == browseId) page.copy(continuation = next) else page
                    }
                    return@launch
                }
            }
        }
    }

    /**
     * The next page of an endless mix, asked for as the listener reaches the
     * end of the list.
     *
     * A Super Mix is a playlist with no limit: it grows a page at a time as
     * long as the listener keeps scrolling, and stops the moment they stop.
     * That is the whole difference between it and an ordinary playlist, whose
     * pages are followed to the end in the background so the whole thing is
     * there to shuffle from.
     */
    fun loadMoreDetail(browseId: String) {
        val page = _detailStack.value.firstOrNull { it.browseId == browseId } ?: return
        val token = page.continuation ?: return
        if (page.loadingMore) return
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == browseId) it.copy(loadingMore = true) else it
        }
        viewModelScope.launch {
            val fetched = YtMusicRepository.moreSongs(token).getOrNull()
            val stack = _detailStack.value
            val index = stack.indexOfFirst { it.browseId == browseId }
            if (index < 0 || fetched == null) {
                _detailStack.value = stack.map {
                    if (it.browseId == browseId) it.copy(loadingMore = false) else it
                }
                return@launch
            }
            val current = stack[index]
            val existing = (current.songs as? UiState.Success)?.data ?: emptyList()
            val known = existing.mapTo(HashSet()) { it.videoId }
            val added = fetched.songs
                .filter { known.add(it.videoId) }
                .withoutBlockedArtists()
                .withArtwork(current.thumbnailUrl)
            _detailStack.value = stack.toMutableList().also {
                it[index] = current.copy(
                    songs = UiState.Success(existing + added),
                    continuation = fetched.continuation,
                    loadingMore = false,
                )
            }
        }
    }

    /**
     * An album's track listing doesn't repeat the cover on every row — the
     * page carries it once — so rows arrive with no artwork and stay blank
     * through to the queue and the notification. Fall back to the page's.
     */
    private fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    /**
     * Home and Explore cards don't say what they point at, and an artist
     * fetched as an album only yields the five songs on its landing page.
     * YouTube's browse ids are prefixed by kind, so use that.
     *
     * Public because the long-press menus ask the same question of a card
     * before offering to queue what is behind it — an artist is not a running
     * order, so it gets no queue actions.
     */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    /**
     * Every track behind an album or playlist, handed to [onResult] once it is
     * all in.
     *
     * What a long-press on a card is acting on. A card has nothing but a browse
     * id — its page was never opened, so there is no track list anywhere to
     * read — and "add this album to the queue" means the whole album, so this
     * follows continuations to the end rather than taking the first page.
     *
     * Runs in [viewModelScope], not the caller's: the sheet the tap came from
     * closes immediately, and a three-hundred-track playlist must not be
     * abandoned halfway because of it.
     */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val remote = remoteLibrary(browseId)
            val result = when {
                remote != null -> runCatching {
                    remote.songs().ifEmpty { error(text(remote.emptyRes)) }
                }
                // One of the listener's own playlists or folders: the listing is
                // on this device, and there is nothing to fetch.
                com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId) != null -> runCatching {
                    val local = com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId)!!
                    local.songs.ifEmpty {
                        error(
                            text(
                                if (local.isFolder) R.string.folder_empty else R.string.spotify_import_empty_playlist,
                            ),
                        )
                    }
                }
                Downloads.recordIdOf(browseId) != null -> runCatching {
                    downloadedPlaylist(browseId).ifEmpty {
                        error(text(R.string.downloaded_playlist_empty))
                    }
                }
                browseId == "local:downloads" -> runCatching {
                    Downloads.getDownloadedSongs(context)
                        .ifEmpty { error("No downloaded tracks") }
                }
                browseId == CACHE_FOLDER_BROWSE_ID -> runCatching {
                    AudioCache.cachedSongs().map { it.song }
                        .ifEmpty { error(text(R.string.cached_songs_empty)) }
                }
                browseId == "local:all" -> runCatching {
                    if (!LocalMediaRepository.hasStoragePermission(context)) {
                        error(text(R.string.storage_required_read))
                    }
                    LocalMediaRepository.getLocalMusic(context)
                        .ifEmpty { error(text(R.string.no_local_audio_found)) }
                }
                else -> YtMusicRepository.allSongs(browseId)
            }
            onResult(result.map { it.withArtwork(artworkFallback) })
        }
    }

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean {
        val stack = _detailStack.value
        if (stack.isEmpty()) return false
        _detailStack.value = stack.dropLast(1)
        return true
    }

    /**
     * Loads the channel list, unless it is already in hand.
     *
     * @param force refetch even if it is — after a switch, since the list
     *   itself reports which channel is active.
     */
    fun loadChannels(force: Boolean = false) {
        if (!_signedIn.value) return
        if (_channelsLoading.value) return
        if (!force && _channels.value.isNotEmpty()) return
        viewModelScope.launch {
            _channelsLoading.value = true
            YtMusicRepository.accountChannels()
                .onSuccess {
                    _channels.value = it
                    persistDetectedProfiles(it)
                }
            _channelsLoading.value = false
        }
    }

    /**
     * Acts as [channel] from here on.
     *
     * Everything already on screen belongs to the channel being left — its
     * library, its hearts, its playlists — so the switch clears them and
     * refetches rather than letting the new identity's pages arrive one at a
     * time on top of the old one's.
     */
    fun selectChannel(channel: AccountChannel) {
        val accountId = _activeAccountId.value ?: return
        val profile = YouTubeProfile(
            profileId = profileId(channel.pageId, channel.dataSyncId, channel.name),
            name = channel.name, handle = channel.subtitle, avatar = channel.thumbnailUrl,
            pageId = channel.pageId, dataSyncId = channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        )
        selectProfile(accountId, profile.profileId, profile)
    }

    /**
     * A session lifted out of the in-app browser — a fresh sign-in, or the same
     * login now pointed at a different channel.
     *
     * One path for both because they differ in exactly one thing: whether the
     * cookie is new. What follows — adopt the identity the captured page
     * reported, remember it, and refetch everything that belongs to a listener
     * — is the same work either way.
     */
    fun onWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        onComplete: (Boolean) -> Unit = {},
    ) {
        if (!session.loggedIn) {
            onComplete(false)
            return
        }
        val oldAccountId = _activeAccountId.value
        val oldProfileId = _activeProfileId.value
        viewModelScope.launch {
            // Validate the exact cookie/profile pair before writing any of it.
            // The old implementation persisted first and unconditionally set
            // signedIn=true; a half-finished channel chooser therefore became
            // a durable broken "Personal" account.
            // Queued row ratings must not go out under the candidate: drop
            // them, and hold new ones off until validation is over.
            cancelRowRatings()
            credentialsInValidation = true
            try {
                validateWebSession(session, mode, oldAccountId, oldProfileId, onComplete)
            } finally {
                credentialsInValidation = false
            }
        }
    }

    private suspend fun validateWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        oldAccountId: String?,
        oldProfileId: String?,
        onComplete: (Boolean) -> Unit,
    ) {
        run {
            Innertube.cookie = session.cookie
            Innertube.adoptSessionScope(
                pageId = session.pageId,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                visitorData = session.visitorData,
                clientVersion = session.clientVersion,
                loggedIn = true,
            )
            Innertube.selectChannel(session.pageId, session.dataSyncId, session.authUser)

            val account = withTimeoutOrNull(20_000L) {
                var result = YtMusicRepository.account()
                if (result.isFailure) {
                    delay(750L)
                    result = YtMusicRepository.account()
                }
                result.getOrNull()
            }
            if (account == null) {
                restoreActiveSession(oldAccountId, oldProfileId)
                onComplete(false)
                return@run
            }

            // A channel switch is another identity under the same Google
            // login, never a new Google account. For a fresh sign-in, matching
            // a non-empty email upgrades the existing entry instead of adding
            // a duplicate after cookies rotate.
            val accountId = when (mode) {
                WebSessionMode.SWITCH_CHANNEL -> oldAccountId
                WebSessionMode.SIGN_IN -> authStore.sessions.firstOrNull {
                    account.email.isNotBlank() && it.email.equals(account.email, ignoreCase = true)
                }?.accountId ?: sessionId(session.cookie, null)
            }
            if (accountId == null) {
                restoreActiveSession(oldAccountId, oldProfileId)
                onComplete(false)
                return@run
            }
            val previous = authStore.sessions.firstOrNull { it.accountId == accountId }
            val selectedProfileId = profileId(session.pageId, session.dataSyncId, account.name)
            val profile = YouTubeProfile(
                profileId = selectedProfileId,
                name = account.name,
                handle = account.email,
                avatar = account.thumbnailUrl,
                pageId = session.pageId,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                isBrandAccount = session.pageId != null,
            )
            val hasRealIdentity = profile.pageId != null || profile.dataSyncId != null
            val profiles = previous?.profiles.orEmpty().filterNot { known ->
                known.profileId == profile.profileId ||
                    (hasRealIdentity && known.profileId.startsWith("profile:"))
            } + profile
            val stored = GoogleAccountSession(
                accountId = accountId,
                cookie = session.cookie,
                name = account.name,
                email = account.email,
                profiles = profiles,
                activeProfileId = profile.profileId,
            )

            val wasSignedIn = _signedIn.value
            if (wasSignedIn) cacheCurrentListener()
            authStore.upsertSession(stored)
            authStore.cookie = session.cookie // legacy compatibility only
            _googleAccounts.value = authStore.sessions
            _activeAccountId.value = accountId
            _activeProfileId.value = profile.profileId
            _selectedChannelKey.value = profile.profileId
            _selectedChannelName.value = account.name
            _account.value = account
            _channels.value = emptyList()
            _signedIn.value = true

            // Every resolver verdict and personalised page belongs to the
            // identity that was active before validation succeeded.
            StreamResolver.onSessionChanged()
            if (wasSignedIn) clearListenerState()
            reloadForAccount()
            loadChannels(force = true)
            onComplete(true)
        }
    }

    /** Put request signing back exactly as it was after a rejected candidate. */
    private fun restoreActiveSession(accountId: String?, selectedProfileId: String?) {
        val account = authStore.sessions.firstOrNull { it.accountId == accountId }
        val profile = account?.profiles?.firstOrNull { it.profileId == selectedProfileId }
        Innertube.cookie = account?.cookie
        Innertube.selectChannel(profile?.pageId, profile?.dataSyncId, profile?.authUser)
    }

    /** Selects an identity without ever allowing a response to replace it. */
    fun selectProfile(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) {
        val source = _googleAccounts.value.firstOrNull { it.accountId == accountId } ?: return
        val profile = supplied ?: source.profiles.firstOrNull { it.profileId == selectedProfileId } ?: return
        if (accountId == _activeAccountId.value && profile.profileId == _activeProfileId.value) return
        cacheCurrentListener()
        val updated = source.copy(
            profiles = (source.profiles.filterNot { it.profileId == profile.profileId } + profile),
            activeProfileId = profile.profileId,
        )
        authStore.upsertSession(updated)
        authStore.select(accountId, profile.profileId)
        _googleAccounts.value = authStore.sessions
        _activeAccountId.value = accountId
        _activeProfileId.value = profile.profileId
        authStore.cookie = updated.cookie
        Innertube.cookie = updated.cookie
        Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
        _selectedChannelKey.value = profile.profileId
        _selectedChannelName.value = profile.name
        StreamResolver.onSessionChanged()
        clearListenerState(restoreCached = true)
        reloadForAccount()
    }

    fun removeAccount(accountId: String) {
        val fallback = authStore.removeAccount(accountId)
        _googleAccounts.value = authStore.sessions
        if (fallback == null) { signOut(); return }
        selectProfile(fallback.accountId, fallback.activeProfileId ?: fallback.profiles.firstOrNull()?.profileId ?: return)
    }

    private fun persistDetectedProfiles(channels: List<AccountChannel>) {
        val accountId = _activeAccountId.value ?: return
        val current = authStore.sessions.firstOrNull { it.accountId == accountId } ?: return
        val detected = channels.map { channel -> YouTubeProfile(
            profileId(channel.pageId, channel.dataSyncId, channel.name), channel.name, channel.subtitle,
            channel.thumbnailUrl, channel.pageId, channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        ) }
        // A profile captured before its channel existed carries a provisional,
        // name-hash id (see profileId()) rather than the pageId/dataSyncId Google
        // reports here once the channel is live. Once Google actually reports a
        // channel, that placeholder is stale — it would have been listed here
        // too if it still lacked real ids — and it's dropped rather than kept
        // alongside the identity it was standing in for. An empty response
        // (channel not created yet, or a transient miss) must never drop it.
        val stalePlaceholder = if (detected.isEmpty()) emptySet() else current.profiles
            .filter { it.profileId.startsWith("profile:") }
            .map { it.profileId }
            .toSet()
        // Keep the captured active identity if Google's endpoint temporarily
        // omits it; an empty/partial response must never erase a selection.
        val profiles = (current.profiles.filter { known ->
            known.profileId !in stalePlaceholder && detected.none { it.profileId == known.profileId }
        } + detected)
        val selected = when {
            current.activeProfileId != null && current.activeProfileId !in stalePlaceholder -> current.activeProfileId
            current.activeProfileId in stalePlaceholder -> detected.singleOrNull()?.profileId
            else -> null
        } ?: profiles.firstOrNull()?.profileId
        authStore.upsertSession(current.copy(profiles = profiles, activeProfileId = selected), activate = false)
        _googleAccounts.value = authStore.sessions
    }

    /**
     * Drops everything on screen that belongs to the identity being left.
     *
     * The hearts, the playlists and the library are all answers to "who is
     * asking", so keeping them across a switch shows the new channel the old
     * one's music until each page happens to be refetched.
     */
    private fun cacheCurrentListener() {
        val key = listenerKey() ?: return
        listenerCache[key] = ListenerSnapshot(
            _account.value, _library.value, _history.value, _playlists.value, _playlistOwned.value,
        )
    }

    private fun listenerKey(): String? = _activeAccountId.value?.let { accountId ->
        _activeProfileId.value?.let { profileId -> "$accountId:$profileId" }
    }

    private fun clearListenerState(restoreCached: Boolean = false) {
        _account.value = null
        likedSyncJob?.cancel()
        cancelRowRatings()
        LikeState.clear()
        _playlistsLoading.value = false
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _songMenu.value = null
        _library.value = UiState.Loading
        _history.value = UiState.Loading
        if (restoreCached) listenerCache[listenerKey()]?.let { cached ->
            _account.value = cached.account
            _library.value = cached.library
            _history.value = cached.history
            _playlists.value = cached.playlists
            _playlistOwned.value = cached.owned
        }
    }

    /**
     * Everything that is "the signed-in listener's", refetched.
     *
     * The scope comes first, and inside one coroutine rather than beside them:
     * which channel the session acts as decides what "the library" and "the
     * history" even refer to, so loading them first and scoping second shows
     * the listener the wrong account's music and then silently disagrees with
     * itself.
     */
    private fun reloadForAccount() {
        viewModelScope.launch {
            Innertube.ensureSessionScope()
            loadHome()
            loadLibrary()
            loadAccount()
            loadPlaylists()
        }
    }

    fun signOut() {
        // In a multi-account install, sign out removes only the current Google
        // session and restores another one. A legacy single-account install
        // retains the familiar full sign-out behaviour.
        val current = _activeAccountId.value
        if (current != null && authStore.sessions.size > 1) {
            removeAccount(current)
            return
        }
        authStore.signOut()
        Innertube.cookie = null
        // The mirror image: verdicts reached with a session in hand say nothing
        // about what an anonymous walk will be told, and the clients stood down
        // for refusing the session deserve a fresh hearing without it.
        StreamResolver.onSessionChanged()
        _signedIn.value = false
        _account.value = null
        Innertube.selectChannel(null, null)
        _channels.value = emptyList()
        _selectedChannelKey.value = null
        _selectedChannelName.value = null
        _googleAccounts.value = emptyList()
        _activeAccountId.value = null
        _activeProfileId.value = null
        _library.value = UiState.Loading
        // Ratings and playlists belong to the account that just left; keeping
        // them would show the next signed-in user someone else's hearts.
        likedSyncJob?.cancel()
        cancelRowRatings()
        LikeState.clear()
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _songMenu.value = null
        loadHome()
    }

    // ---- Flow (Deezer-inspired endless personal mix) -------------------------

    /**
     * Flow unlock status, derived from favorites.
     * Unlocks at 16 fav tracks+artists total, or 10 artists alone.
     *
     * A signed-in Spotify session counts on its own: the listener has a whole
     * library over there and their Auris likes are often zero, which is what
     * put "Like 16 more songs" in front of somebody with thousands. The
     * session is the evidence, not the catalogue the listener browses — the
     * mix takes from both either way.
     */
    val flowStatus: StateFlow<FlowStatus> =
        combine(_library, likeStatuses, AppSettings.spotifySpdcToken) { library, likes, token ->
            val favTracks = likes.count { it.value == LikeStatus.LIKE }
            val shelves = (library as? UiState.Success)?.data?.shelves.orEmpty()
            val artists = shelves.firstOrNull { it.title.equals("Artists", true) }?.items?.size ?: 0
            val subs = shelves.firstOrNull { it.title.equals("Subscriptions", true) }?.items?.size ?: 0
            val favArtists = maxOf(artists, subs)
            val spotify = token.isNotBlank()
            FlowStatus(
                unlocked = spotify || FlowRules.isUnlocked(favTracks, favArtists),
                favTrackCount = favTracks,
                favArtistCount = favArtists,
            )
        }
            // Counts the whole like map; off Main for the same reason as [likeStatuses].
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, FlowStatus(false, 0, 0))

    private val _flowQueue = MutableStateFlow<UiState<List<Song>>>(UiState.Success(emptyList()))
    val flowQueue: StateFlow<UiState<List<Song>>> = _flowQueue.asStateFlow()

    // Yesterday's mix, restored: Flow opens resumed, never re-rolled, until
    // the snapshot is a day old — at which point the next use rebuilds.
    // One mix stays for the day and refreshes itself every hour (see
    // [maybeAutoRefreshFlow]); a restart resumes it, never deletes it.
    /**
     * Rebuilds the mix when it is older than an hour, silently: no Loading
     * flash, no frozen-saved-list touched, failure keeps the current mix and
     * retries next hour. The player holds its own queue, so swapping this
     * list never interrupts what is playing.
     */
    /**
     * [snapshotAgeMs] is the stored mix's age when the caller has already read
     * it — the launch restore does, on IO, so the check does not decode the
     * snapshot a second time on the main thread. Null means read it here.
     */
    private fun maybeAutoRefreshFlow(snapshotAgeMs: Long? = null) {
        if (flowAutoRefreshing || _flowSaved.value) return
        if ((_flowQueue.value as? UiState.Success)?.data.isNullOrEmpty()) return
        val age = snapshotAgeMs ?: FlowStore.snapshotAgeMs() ?: return
        if (age < FlowStore.FLOW_AUTO_REFRESH_MS) return
        flowAutoRefreshing = true
        viewModelScope.launch {
            runCatching { buildFlowQueue() }.fold(
                onSuccess = {
                    _flowQueue.value = UiState.Success(it)
                    FlowStore.saveSnapshot(it)
                },
                onFailure = { /* keep current mix; next hour retries */ },
            )
            flowAutoRefreshing = false
        }
    }

    private val _flowLoading = MutableStateFlow(false)
    val flowLoading: StateFlow<Boolean> = _flowLoading.asStateFlow()

    fun setFlowMood(mood: FlowMood) = FlowStore.setMood(mood)
    fun setFlowDiscovery(value: Float) = FlowStore.setDiscovery(value)
    fun setFlowMemory(value: Float) = FlowStore.setMemory(value)
    fun toggleFlowGenre(genre: String, enabled: Boolean) = FlowStore.toggleGenre(genre, enabled)
    fun setFlowExcludedGenres(genres: Set<String>) = FlowStore.setExcludedGenres(genres)

    /** Commits a batched tuner edit (mood + sliders + genres) and rebuilds once. */
    fun applyFlowConfig(
        mood: FlowMood,
        discovery: Float,
        memory: Float,
        excludedGenres: Set<String>,
        similarLiked: Boolean = FlowStore.tuner.value.similarLiked,
    ) {
        FlowStore.setMood(mood)
        FlowStore.setDiscovery(discovery)
        FlowStore.setMemory(memory)
        FlowStore.setExcludedGenres(excludedGenres)
        FlowStore.setSimilarLiked(similarLiked)
        refreshFlow()
    }
    fun banFromFlow(videoId: String) = FlowStore.ban(videoId)
    fun unbanFromFlow(videoId: String) = FlowStore.unban(videoId)

    /** Skip signal for Flow training: quick skip counts, full listen forgives. */
    fun recordFlowSkip(videoId: String, playedMs: Long, durationMs: Long) {
        if (videoId.isBlank()) return
        val quickSkip = playedMs < 30_000 || (durationMs > 0 && playedMs < durationMs * 0.4)
        if (quickSkip) FlowStore.recordSkip(videoId) else FlowStore.recordFullListen(videoId)
    }

    fun flowGenreOf(artist: String): List<String> =
        runCatching { ArtistFacts.genresFor(artist) }.getOrDefault(emptyList())

    /**
     * Build the Flow opening queue from library + history + recommendations.
     * Returns tagged Flow tracks ready for playSongs().
     *
     * One algorithm, whichever catalogue the listener browses: Auris's own
     * mix, expanded through YouTube Music's radio. What Spotify contributes is
     * *material* — what the listener plays there — and not a second algorithm
     * with its own idea of what a mix is.
     */
    suspend fun buildFlowQueue(limit: Int = FlowEngine.INITIAL_TRACKS): List<Song> {
        val lib = (_library.value as? UiState.Success)?.data
        val favorites = (lib?.likedSongs.orEmpty() + lib?.librarySongs.orEmpty())
            .withoutBlockedArtists()
        val history = ((_history.value as? UiState.Success)?.data
            ?: YtMusicRepository.history().getOrNull().orEmpty())
            .withoutBlockedArtists()
        val exclude = (favorites.map { it.videoId } + history.map { it.videoId }).toSet()
        val quickPicks = YtMusicRepository.quickPicks(exclude).getOrNull().orEmpty()
            .withoutBlockedArtists()
        // A mood is played from the Radio tab's own collections: the station
        // behind the mood is a wall of playlists, and their entries are the
        // songs the mood is made of. The unfiltered mix has no station and
        // asks for none.
        val moodPool = fetchFlowMoodPool(FlowStore.config.mood)
        // What the listener is playing elsewhere: their Spotify top tracks and
        // what they played there lately, matched to something playable.
        //
        // Their *likes* are not read here. The mix asks the catalogue for songs
        // like the ones they liked only when they say so, and a shelf of liked
        // songs read on its own puts their likes back into every mix whether
        // they asked for them or not.
        val listens = spotifyListens()
        return flowQueueFrom(
            FlowEngine.SeedPool(favorites, history, quickPicks, moodPool, listens),
            limit,
        )
    }

    /**
     * The listener's Spotify listening, as playable tracks.
     *
     * Their top tracks and what they played lately — what they listen to
     * rather than what they saved. Read once per mix, matched through the
     * usual matcher, and bounded so a mix never waits on a whole library.
     *
     * Empty when there is no Spotify session: there is nobody's listening to
     * read, and a mix built out of the public catalogue's playlists is not
     * the listener's listening.
     */
    private suspend fun spotifyListens(): List<Song> =
        runCatching { SpotifyHomeSource.listens() }
            .getOrDefault(emptyList())
            .withoutBlockedArtists()

    /**
     * One Flow mix from a seed pool.
     *
     * Everything after the seeds — the engine settings, the like and ban
     * evidence, the blocked-artist pass, the de-duplication — is one code
     * path, and the mix is expanded through YouTube Music's radio whatever the
     * catalogue the listener browses. The extra tracks asked for past [limit]
     * cover what the blocked-artist pass removes, which is why the buffer
     * only exists when there is something to remove.
     */
    private suspend fun flowQueueFrom(
        seeds: FlowEngine.SeedPool,
        limit: Int,
    ): List<Song> {
        val buffer = if (AppSettings.blockedArtists.value.isEmpty()) 0 else 12
        return FlowEngine.buildInitialQueue(
            seeds = seeds,
            likeStatuses = likeStatuses.value,
            bannedIds = FlowStore.bannedIds.value,
            skipCounts = FlowStore.skipCounts.value,
            config = FlowStore.config,
            limit = limit + buffer,
            genreOf = ::flowGenreOf,
        ).withoutBlockedArtists().distinctBy { it.videoId }.take(limit)
    }

    /**
     * The songs behind the Radio tab's station for [mood].
     *
     * The Radio tab's stations are the app's own mood and genre grid: a
     * station opens a wall of playlists, and each playlist is a collection of
     * songs. The link between the two is the station's name, and YouTube
     * Music calls some of the moods something else — the station behind
     * "Love" is "Romance" — so every name a mood answers to is tried.
     *
     * Bounded on purpose: the station's own playlists are enough for a mix,
     * and a wall of them is a lot of requests to make before the first
     * track plays.
     */
    private suspend fun fetchFlowMoodPool(mood: FlowMood): List<Song> {
        if (mood == FlowMood.FLOW) return emptyList()
        val wanted = mood.stationNames.map { it.lowercase() }.toSet()
        val stations = YtMusicRepository.moodAndGenres().getOrNull().orEmpty()
            .flatMap { it.items }
            .filter { it.title.lowercase() in wanted }
        if (stations.isEmpty()) return emptyList()
        val songs = LinkedHashMap<String, Song>()
        for (station in stations) {
            val shelves = YtMusicRepository.moodGenreShelves(station.browseId, station.params)
                .getOrNull().orEmpty()
            val playlists = shelves.flatMap { it.items }
                .mapNotNull { it.browseId }
                .distinct()
                .take(FLOW_MOOD_PLAYLISTS)
            for (playlist in playlists) {
                val entries = YtMusicRepository.browseSongsPaged(playlist).getOrNull().orEmpty()
                entries.take(FLOW_MOOD_PLAYLIST_SONGS).forEach { song ->
                    songs.putIfAbsent(song.videoId, song)
                }
                if (songs.size >= FLOW_MOOD_POOL_SIZE) break
            }
            if (songs.size >= FLOW_MOOD_POOL_SIZE) break
        }
        return songs.values.toList()
    }

    fun refreshFlow(limit: Int = FlowEngine.INITIAL_TRACKS) {
        if (_flowLoading.value) return
        viewModelScope.launch {
            _flowLoading.value = true
            _flowQueue.value = UiState.Loading
            runCatching { buildFlowQueue(limit) }.fold(
                onSuccess = {
                    _flowQueue.value = UiState.Success(it)
                    FlowStore.saveSnapshot(it)
                },
                onFailure = { _flowQueue.value = UiState.Error(it.friendly()) },
            )
            _flowLoading.value = false
        }
    }

    // ---- Flow temporary playlist (grows unless saved) -----------------------

    /** True once the current Flow temp playlist has been saved. Reset on each new session. */
    private val _flowSaved = MutableStateFlow(false)
    val flowSaved: StateFlow<Boolean> = _flowSaved.asStateFlow()

    private val _flowSaveNotice = MutableStateFlow<String?>(null)
    val flowSaveNotice: StateFlow<String?> = _flowSaveNotice.asStateFlow()
    fun consumeFlowSaveNotice() { _flowSaveNotice.value = null }

    private var flowAutoRefreshing = false

    /**
     * The launch restore of the saved mix, which [ensureFlowTracks] waits for
     * so a play in the moment after launch resumes that mix rather than
     * building a new one over it. Declared before the init that sets it.
     */
    private var flowRestore: Job? = null

    // Yesterday's mix, restored: Flow opens resumed, never re-rolled, until
    // the snapshot is a day old — at which point the next use rebuilds.
    // One mix stays for the day and refreshes itself every hour (see
    // [maybeAutoRefreshFlow]); a restart resumes it, never deletes it.
    //
    // Placed after every Flow val on purpose: init blocks run in textual
    // order, and this one reads _flowQueue/_flowSaved, which must exist.
    init {
        startShelfPageSync()
        flowRestore = viewModelScope.launch {
            // Decoded on IO: the snapshot is a JSON list of every song in the
            // mix, and this init runs inside the app's first composition, so
            // on the main thread it was a parse ahead of the first frame for a
            // page that is not on screen at launch.
            // The age comes back with it, for the refresh check below.
            val snapshot = withContext(Dispatchers.IO) {
                FlowStore.readSnapshot()?.let { (songs, builtAt) ->
                    val age = System.currentTimeMillis() - builtAt
                    val visible = if (age < FlowStore.FLOW_TTL_MS) {
                        songs.withoutBlockedArtists().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                    visible to age
                }
            }
            val (restored, age) = snapshot ?: return@launch
            // Only into the empty mix the view model starts with: a mix built
            // in the moment before this landed is newer than the snapshot.
            val applied = restored != null &&
                _flowQueue.compareAndSet(UiState.Success(emptyList()), UiState.Success(restored))
            // The snapshot's age only describes the mix on screen if the
            // snapshot is what's on screen. Otherwise the hourly check reads
            // the age of whatever was saved since.
            if (applied) maybeAutoRefreshFlow(snapshotAgeMs = age) else maybeAutoRefreshFlow()
        }
        viewModelScope.launch {
            while (true) {
                delay(FlowStore.FLOW_AUTO_REFRESH_MS)
                // Rebuilding Flow is a network job. The mix is not on screen
                // (and usually not even playing) when the app is backgrounded,
                // so it can wait for the next launch rather than waking for it.
                if (AndroidPresence.isForeground) maybeAutoRefreshFlow()
            }
        }
    }

    /**
     * The session's mix, building it only once. The screen and the player
     * both read this same list — building twice (once to show, once to
     * play) is how two different "flows" used to disagree with each other.
     * BACK never rebuilds: reopening resumes this list until New mix.
     */
    suspend fun ensureFlowTracks(limit: Int = FlowEngine.INITIAL_TRACKS): List<Song> {
        flowRestore?.join()
        ((_flowQueue.value as? UiState.Success)?.data?.takeIf { it.isNotEmpty() })?.let { return it }
        val built = buildFlowQueue(limit)
        _flowQueue.value = UiState.Success(built)
        _flowSaved.value = false
        FlowStore.saveSnapshot(built)
        return built
    }

    /** Explicit new mix: the only path that throws the session away. */
    fun newFlowMix(limit: Int = FlowEngine.INITIAL_TRACKS) {
        if (_flowLoading.value) return
        viewModelScope.launch {
            _flowLoading.value = true
            _flowQueue.value = UiState.Loading
            runCatching { buildFlowQueue(limit) }.fold(
                onSuccess = {
                    _flowQueue.value = UiState.Success(it)
                    _flowSaved.value = false
                    FlowStore.saveSnapshot(it)
                },
                onFailure = { _flowQueue.value = UiState.Error(it.friendly()) },
            )
            _flowLoading.value = false
        }
    }

    /**
     * The ids of the tracks played lately.
     *
     * What the radio must not hand back: a radio answers with what it knows,
     * and what it knows includes the last hour. A mix that repeats itself is
     * a replay, so the growth is closed to those ids too.
     *
     * Only the most recent [FLOW_RECENT_LIMIT] of them: the history is the
     * account's whole listening history, and every track ever played is not
     * what "lately" means.
     */
    private fun recentHistoryIds(): Set<String> =
        ((_history.value as? UiState.Success)?.data.orEmpty())
            .take(FLOW_RECENT_LIMIT)
            .map { it.videoId }
            .toSet()

    /**
     * Grow the temp playlist while it stays unsaved: fetch radio on the tail
     * and append fresh tracks. Called when the list nears its end and by the
     * endless top-up path. No-op once saved — a saved playlist is frozen.
     */
    fun growFlow(limit: Int = FlowEngine.TOPUP_TRACKS) {
        if (_flowSaved.value || _flowLoading.value) return
        val current = (_flowQueue.value as? UiState.Success)?.data.orEmpty()
        if (current.isEmpty()) {
            refreshFlow()
            return
        }
        viewModelScope.launch {
            _flowLoading.value = true
            runCatching {
                val tail = current.takeLast(3)
                val out = current.toMutableList()
                val played = recentHistoryIds()
                for (seed in tail) {
                    if (out.size >= current.size + limit) break
                    // One algorithm: the mix grows through the same radio it
                    // was built from, whichever catalogue the listener browses.
                    val related = YtMusicRepository.radio(seed.videoId).getOrNull().orEmpty()
                        .withoutBlockedArtists()
                        .filterNot { c -> c.videoId in played }
                        .filterNot { c ->
                            FlowEngine.isExcluded(
                                c, FlowStore.bannedIds.value, likeStatuses.value,
                                FlowStore.skipCounts.value, FlowStore.config.tuner, ::flowGenreOf,
                            )
                        }
                    val extra = com.music.bitchord.playback.QueueBuilder.extend(out, related, limit)
                    out += FlowEngine.tagFlow(extra).filter { c -> out.none { it.videoId == c.videoId } }
                    FlowStore.advanceSeedCursor()
                }
                out.distinctBy { it.videoId }
            }.fold(
                onSuccess = {
                    _flowQueue.value = UiState.Success(it)
                    FlowStore.saveSnapshot(it)
                },
                onFailure = { /* keep current list; growing is best-effort */ },
            )
            _flowLoading.value = false
        }
    }

    /** Persist the temp playlist to YouTube Music; freezes growing. */
    fun saveFlow(title: String = "My Flow") {
        val tracks = (_flowQueue.value as? UiState.Success)?.data.orEmpty()
        if (tracks.isEmpty() || _flowSaved.value) return
        viewModelScope.launch {
            YtMusicRepository.createPlaylist(
                title = title,
                privacy = com.music.bitchord.data.model.PlaylistPrivacy.PRIVATE,
                videoIds = tracks.map { it.videoId },
            ).fold(
                onSuccess = {
                    _flowSaved.value = true
                    libraryStale = true
                    _flowSaveNotice.value = text(R.string.flow_saved)
                },
                onFailure = { _flowSaveNotice.value = text(R.string.flow_save_failed) },
            )
        }
    }

    private fun Throwable.friendly(): String = when {
        message?.contains("resolve host", true) == true ||
            message?.contains("Unable to resolve", true) == true -> text(R.string.no_internet_connection)
        message?.contains("401") == true || message?.contains("403") == true -> text(
            if (this is com.music.bitchord.data.apple.AppleException) {
                R.string.apple_request_rejected
            } else {
                R.string.youtube_request_rejected
            },
        )
        else -> message ?: text(R.string.something_went_wrong)
    }

    private fun text(id: Int): String = getApplication<Application>().getString(id)
}

/** The page id of Library › Local. */
const val LOCAL_LIBRARY_ID = "apple:library:local"

/** The collaboration sheet's state: the last answer, and any request on it. */
data class AppleCollaborationUi(
    val playlistId: String,
    val status: ApplePlaylistCollaboration? = null,
    val checking: Boolean = false,
    val enabling: Boolean = false,
    val error: String? = null,
) {
    val busy: Boolean get() = checking || enabling
}

private val APPLE_LIBRARY_COLLECTIONS = setOf("playlists", "artists", "albums", "songs")

/** The Playlists page of each service, as its provider menu switches between them. */
internal val PLAYLIST_PROVIDER_PAGES = setOf("playlists", "spotify_playlists", "youtube_playlists")

private const val APPLE_RADIO_LIBRARY_ID = "apple:library:radio"
private const val EXTRAS_LIBRARY_ID = "apple:library:extras"

private val YOUTUBE_ID = Regex("^[A-Za-z0-9_-]{11}$")
const val SAVED_VIDEOS_HOME_ID = "apple:library:tv_and_movies"
private const val SAVED_VIDEOS_PREFIX = "apple:library:saved_videos:"

/** The kinds Library > Movies and videos lists, in its order. */
enum class SavedVideoKind(val key: String, val label: String) {
    MOVIES("movies", "Movies"),
    DOCUMENTARIES("documentaries", "Documentaries"),
    TV_SHOWS("tv_shows", "TV Shows"),
    APPLE_TV_PLUS("apple_tv_plus", "Apple TV+"),
    MUSIC_VIDEOS("music_videos", "Music Videos"),
    VIDEO_EXTRAS("video_extras", "Video Extras"),
}

/** Which kind a saved title is. Apple TV+ titles (`umc.` ids) are only that. */
fun savedVideoKind(item: ShelfItem): SavedVideoKind? = when {
    item.isAppleTvPlusTitle() -> SavedVideoKind.APPLE_TV_PLUS
    item.browseId?.startsWith(com.music.bitchord.data.apple.AppleSources.MUSIC_VIDEO_PREFIX) == true ->
        SavedVideoKind.MUSIC_VIDEOS
    item.browseId?.startsWith(com.music.bitchord.data.apple.AppleSources.VIDEO_EXTRA_PREFIX) == true ->
        SavedVideoKind.VIDEO_EXTRAS
    item.isDocumentary() -> SavedVideoKind.DOCUMENTARIES
    item.isSavedShow() -> SavedVideoKind.TV_SHOWS
    item.isSavedMovie() -> SavedVideoKind.MOVIES
    else -> null
}

/** An Apple TV+ title: the TV app's own ids start `umc.`; Apple Music's are numbers. */
private fun ShelfItem.isAppleTvPlusTitle(): Boolean {
    val id = browseId ?: return false
    val prefix = listOf(
        com.music.bitchord.data.apple.AppleSources.TV_MOVIE_PREFIX,
        com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX,
    ).firstOrNull { id.startsWith(it) } ?: return false
    return id.removePrefix(prefix).startsWith("umc.")
}

private fun ShelfItem.isSavedMovie(): Boolean =
    browseId?.startsWith(com.music.bitchord.data.apple.AppleSources.TV_MOVIE_PREFIX) == true

private fun ShelfItem.isSavedShow(): Boolean =
    browseId?.startsWith(com.music.bitchord.data.apple.AppleSources.TV_SHOW_PREFIX) == true

/** A documentary, as far as the saved row says: its genre line or its copy names one. */
private fun ShelfItem.isDocumentary(): Boolean =
    (isSavedMovie() || isSavedShow()) &&
        listOf(subtitle, editorialType, description).any { it.contains("documentar", ignoreCase = true) }
private val APPLE_OPTIONAL_LIBRARY_COLLECTIONS = setOf(
    "made_for_you", "made-for-you", "music_videos", "music-videos", "genres",
    "compilations", "composers", "shows", "tv_and_movies", "tv-and-movies",
    "music_videos", "music-videos", "tv-shows", "movies", "documentaries",
    "concerts", "genres",
)

/** Updates only the opening that owns an Apple response, never a same-id successor. */
internal fun List<DetailPage>.updateAppleRequest(
    browseId: String,
    requestId: Long,
    transform: (DetailPage) -> DetailPage,
): List<DetailPage> = map { page ->
    if (page.browseId == browseId && page.requestId == requestId) transform(page) else page
}

/** How old the New page may be before a visit to the tab reads it again. */
private const val APPLE_BROWSE_REREAD_MS = 5 * 60_000L

/** How many of a mood station's playlists are opened for its pool. */
private const val FLOW_MOOD_PLAYLISTS = 4

/** How many songs are taken from each of those playlists. */
private const val FLOW_MOOD_PLAYLIST_SONGS = 60

/** How many songs the mood's pool holds in total. */
private const val FLOW_MOOD_POOL_SIZE = 240

/**
 * How many of the most recent plays are kept out of the mix.
 *
 * The history is the account's whole listening history — hundreds of tracks
 * over the weeks — and keeping all of them out would leave the mix with only
 * what was never played.
 */
private const val FLOW_RECENT_LIMIT = 50

/** Coming back sooner than this reads nothing new from the addon's cache anyway. */
/** Back in front after this long re-reads the tabs: 3 h, like the live reads (was 2 min until 2026-12-13). */
private const val FOREGROUND_REFRESH_GAP_MS = 3 * 60 * 60 * 1000L
