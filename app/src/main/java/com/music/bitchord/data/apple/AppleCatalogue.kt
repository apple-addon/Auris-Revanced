package com.music.bitchord.data.apple

import com.music.bitchord.data.account.Refusal
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.sources.addon.AddonClient
import com.music.bitchord.data.sources.addon.AddonManifest
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The Apple Music catalogue, as the app reads it.
 *
 * Apple's catalogue is not read from inside the app. It is read from an
 * addon — an installed Apple Music manifest — which holds the listener's
 * account, the developer token and the storefront, and which republishes
 * Apple's own catalogue in the shape this app reads.
 *
 * So the first thing this class does is find that addon. Nothing else is
 * asked of the manifest, and an addon that is not Apple's is never asked at
 * all: a listener with no Apple Music manifest installed has no Apple
 * catalogue, and the app says so rather than pretending.
 *
 * Every answer here is a [Result]. A missing manifest, a signed-out account
 * and a rate-limited Apple are three different failures, and the screens
 * above say different things about each of them.
 */
object AppleCatalogue {

    private const val TAG = "AppleCatalogue"

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    /**
     * One cached addon client per catalogue base URL.
     *
     * `/search/browse` goes through the addon client's [AddonClient] cache
     * rather than a raw GET, so moving between Search and a shelf reuses the
     * answer. The map matters: constructing a client per call would create a
     * fresh cache per call and cache nothing.
     */
    private val addonClients = ConcurrentHashMap<String, AddonClient>()

    private fun addonFor(baseUrl: String): AddonClient =
        addonClients.getOrPut(baseUrl) { AddonClient(baseUrl) }

    // Derived from the app-wide client so these calls share its connection
    // pool: a station tap or page open reuses the TLS connection playback
    // (and AddonSource's preconnect) already holds to the same host,
    // instead of paying a fresh handshake on a pool of its own.
    private val http = com.music.bitchord.data.Http.client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()
        .let { com.music.bitchord.data.Rescue.over(it) }

    /**
     * The installed Apple Music manifest, if there is one.
     *
     * Found by reading each configured addon's manifest and looking at what
     * it says, not by looking at its name or address. The manifest is cached
     * briefly because this is asked on every screen that draws Apple content,
     * and a manifest does not change often.
     */
    @Volatile
    private var cachedManifest: Pair<String, AddonManifest>? = null

    @Volatile
    private var cachedManifestAt: Long = 0L

    private const val MANIFEST_TTL_MS = 60_000L

    /**
     * The Apple Music manifest among [manifests], if one is installed.
     *
     * The manifests are given as the addon's own address and the manifest it
     * published, so this never makes a request of its own: the caller has
     * already read them.
     */
    fun find(manifests: List<Pair<String, AddonManifest>>): Pair<String, AddonManifest>? {
        val now = System.currentTimeMillis()
        cachedManifest?.let { (base, manifest) ->
            if (now - cachedManifestAt < MANIFEST_TTL_MS) {
                return manifests.firstOrNull { it.first == base }
            }
        }
        val found = manifests.firstOrNull { (_, manifest) ->
            AppleManifest.detect(manifest)
        }
        cachedManifest = found
        cachedManifestAt = now
        return found
    }

    /** Whether an Apple Music manifest is installed, by what it published. */
    fun isInstalled(manifests: List<Pair<String, AddonManifest>>): Boolean =
        find(manifests) != null

    /**
     * The addon's Apple home page: Apple's own shelves, in Apple's order.
     */
    suspend fun home(baseUrl: String, limit: Int = 40, refresh: Boolean = false): Result<AppleHome> =
        get(
            baseUrl,
            listOf("home"),
            buildMap {
                put("limit", limit.toString())
                // A live read (see MainViewModel.refreshAppleHomeLive): straight
                // from Apple, past the addon's saved copy, and never saved there.
                if (refresh) put("refresh", "1")
            },
            AppleHome.serializer(),
        )

    /**
     * Apple's recommendations for the listener — the rows Home and Autoplay
     * are built from when the recommendation axis points at Apple.
     */
    suspend fun recommendations(baseUrl: String, limit: Int = 40): Result<List<AppleItem>> =
        get(
            baseUrl,
            listOf("recommendations"),
            mapOf("limit" to limit.toString()),
            AppleRecommendationResponse.serializer(),
        ).map { it.tracks }

    /**
     * Asks the addon to get the next queue songs ready (playlist, index, key
     * and opening), so a skip of several lands on a song that starts at once.
     */
    suspend fun warmQueue(baseUrl: String, songIds: List<String>, atmos: Boolean): Result<AppleWarmResponse> =
        get(
            baseUrl,
            listOf("warm"),
            // [atmos]: whether this listener plays Dolby Atmos, so the addon
            // readies an opened album's songs in the format that will be asked.
            mapOf("ids" to songIds.joinToString(","), "quality" to "lossless", "atmos" to if (atmos) "auto" else "none"),
            AppleWarmResponse.serializer(),
        )

    /**
     * The album motion artwork of catalogue songs, by song id — one call for
     * a whole run of upcoming songs. A song missing from the answer is
     * unknown; a null clip means Apple has none for it.
     */
    suspend fun songMotion(baseUrl: String, songIds: List<String>): Result<Map<String, AppleSongMotion?>> =
        get(
            baseUrl,
            listOf("motion", "songs"),
            mapOf("ids" to songIds.joinToString(",")),
            AppleSongMotionResponse.serializer(),
        ).map { it.motion }

    /**
     * What Apple's AutoPlay queues after [songId]: the addon's `/autoplay`
     * route, up to 25 rows. A song's own station can be far thinner (two
     * rows for some), which left AutoPlay with nothing new after a few skips.
     */
    suspend fun seedAutoplay(
        baseUrl: String,
        songId: String,
        limit: Int = 25,
    ): Result<List<AppleItem>> =
        get(
            baseUrl,
            listOf("autoplay"),
            mapOf("seed" to songId, "limit" to limit.toString()),
            AppleRecommendationResponse.serializer(),
        ).map { it.tracks }

    /**
     * The rows Apple plays after a seed track — the station queue.
     *
     * [part] "first" is what Apple gives at once, in half the time; "rest", asked for
     * right after it, is what came later. Null is all of it. A server that does not
     * know parts gives all of it for either.
     */
    suspend fun stationTracks(
        baseUrl: String,
        stationId: String,
        part: String? = null,
        limit: Int = 20,
    ): Result<List<AppleItem>> =
        // A catalogue station — the ones on Top Stations and Stations by
        // Genre — is not one of the listener's own. `/me/stations/next-tracks`
        // only answers for a station the account started, so it came back
        // empty for every ra.… tile and the tap did nothing. The addon's
        // station route reads the catalogue station by id.
        get(
            baseUrl,
            listOf("radio", "station", stationId, "tracks"),
            buildMap {
                put("limit", limit.toString())
                part?.let { put("part", it) }
            },
            AppleRecommendationResponse.serializer(),
        ).map { it.tracks }

    /**
     * One page of the listener's Apple Music library.
     *
     * [collection] is one of `playlists`, `albums` or `songs` — the names the
     * manifest publishes.
     */
    suspend fun library(
        baseUrl: String,
        collection: String,
        offset: Int = 0,
        limit: Int = 50,
        /** A pull to refresh: Apple's answer, not the addon's kept copy. */
        refresh: Boolean = false,
    ): Result<AppleLibraryPage> =
        get(
            baseUrl,
            listOf("library", collection),
            buildMap {
                put("offset", offset.toString())
                put("limit", limit.toString())
                if (refresh) put("refresh", "1")
            },
            AppleLibraryPage.serializer(),
            // The first page is what a library list opens on.
            keepAs = if (offset == 0) "library-$collection-$limit" else null,
        )

    /** The first page of [library] as it was last read, for a first frame. */
    suspend fun keptLibrary(baseUrl: String, collection: String, limit: Int): AppleLibraryPage? =
        kept(baseUrl, "library-$collection-$limit", AppleLibraryPage.serializer(), KEPT_PAGE_MAX_AGE_MS)

    /**
     * Every page of one library collection, not just the first.
     *
     * A library page is capped by the service (100 rows); a collection with
     * more than that used to end at the cap with no way to reach the rest.
     * The walk stops when the service says there is no more; a page that
     * does not advance is the only other stop.
     */
    suspend fun libraryAll(
        baseUrl: String,
        collection: String,
        pageSize: Int = 100,
    ): Result<List<AppleItem>> {
        val first = library(baseUrl, collection, 0, pageSize)
            .getOrElse { failure -> return Result.failure(failure) }
        return rest(first, pageSize) { offset -> library(baseUrl, collection, offset, pageSize) }
    }

    /**
     * [first] and every page after it: several side by side when the first
     * says how many there are, else one by one as each names the next.
     */
    private suspend fun rest(
        first: AppleLibraryPage,
        pageSize: Int,
        read: suspend (Int) -> Result<AppleLibraryPage>,
    ): Result<List<AppleItem>> {
        if (!first.hasMore || first.tracks.isEmpty()) return Result.success(first.tracks)
        LibraryPages.offsets(first, pageSize)?.let { offsets ->
            val pages = coroutineScope {
                val gate = Semaphore(PAGES_SIDE_BY_SIDE)
                offsets.map { offset -> async { gate.withPermit { read(offset).getOrNull() } } }.awaitAll()
            }
            // Pages that are missing or don't line up are walked below.
            if (LibraryPages.lineUp(pages, pageSize)) {
                return Result.success(first.tracks + pages.flatMap { it!!.tracks })
            }
        }
        val out = first.tracks.toMutableList()
        var offset = first.nextOffset ?: first.tracks.size
        while (true) {
            val page = read(offset).getOrElse { failure -> return Result.failure(failure) }
            out += page.tracks
            val next = page.nextOffset ?: (offset + page.tracks.size)
            // A page that does not advance would otherwise spin here.
            if (!page.hasMore || page.tracks.isEmpty() || next <= offset) return Result.success(out)
            offset = next
        }
    }

    /**
     * The rows of one library collection — one playlist, one album, or the
     * songs of a page.
     *
     * Paged like any other collection: a long playlist is walked to its end
     * by [libraryTracksAll], not cut at the first page the route returns.
     */
    suspend fun libraryTracks(
        baseUrl: String,
        collection: String,
        collectionId: String,
        offset: Int = 0,
        limit: Int = 100,
    ): Result<AppleLibraryPage> =
        get(
            baseUrl,
            listOf("library", collection, collectionId, "tracks"),
            mapOf("offset" to offset.toString(), "limit" to limit.toString()),
            AppleLibraryPage.serializer(),
        )

    /**
     * Every track of one library playlist or album, not just the first page.
     *
     * [onFirst] gets the first page as soon as it lands, so a long playlist
     * shows its songs at once. The pages after it come several side by side,
     * or not at all when the addon's mark says the copy on the phone is the
     * same: one after the other, 2,722 songs took 46 s.
     */
    suspend fun libraryTracksAll(
        baseUrl: String,
        collection: String,
        collectionId: String,
        pageSize: Int = 100,
        onFirst: (List<AppleItem>) -> Unit = {},
    ): Result<List<AppleItem>> {
        val first = libraryTracks(baseUrl, collection, collectionId, 0, pageSize)
            .getOrElse { failure -> return Result.failure(failure) }
        val name = keptPageName("libtracks-$collection", collectionId)
        if (first.hasMore && first.tracks.isNotEmpty()) {
            val copy = first.version?.let { version ->
                name?.let { kept(baseUrl, it, AppleLibraryPage.serializer(), KEPT_PAGE_MAX_AGE_MS) }
                    ?.takeIf { it.version == version }
                    // Kept before the server said which songs are the best loved: read once more.
                    ?.takeIf { copy -> first.tracks.none { it.popularity != null } || copy.tracks.any { it.popularity != null } }
            }
            if (copy != null) return Result.success(copy.tracks)
            onFirst(first.tracks)
        }
        val out = rest(first, pageSize) { offset ->
            libraryTracks(baseUrl, collection, collectionId, offset, pageSize)
        }.getOrElse { failure -> return Result.failure(failure) }
        if (name != null) {
            withContext(Dispatchers.IO) {
                keep(
                    baseUrl, name,
                    json.encodeToString(
                        AppleLibraryPage.serializer(),
                        AppleLibraryPage(tracks = out, version = first.version),
                    ),
                )
            }
        }
        return Result.success(out)
    }

    /**
     * Takes rows out of a library playlist's kept copy, so a page opened next
     * does not draw a song the listener has just removed before the fresh
     * read lands.
     */
    suspend fun forgetKeptLibraryTracks(
        baseUrl: String,
        collection: String,
        collectionId: String,
        drop: (AppleItem) -> Boolean,
    ) {
        val name = keptPageName("libtracks-$collection", collectionId) ?: return
        val kept = kept(baseUrl, name, AppleLibraryPage.serializer(), KEPT_PAGE_MAX_AGE_MS) ?: return
        val left = kept.tracks.filterNot(drop)
        if (left.size == kept.tracks.size) return
        withContext(Dispatchers.IO) {
            keep(baseUrl, name, json.encodeToString(AppleLibraryPage.serializer(), kept.copy(tracks = left)))
        }
    }

    /** A library playlist's or album's tracks as they were last opened. */
    suspend fun keptLibraryTracks(baseUrl: String, collection: String, collectionId: String): List<AppleItem>? =
        keptPageName("libtracks-$collection", collectionId)?.let {
            kept(baseUrl, it, AppleLibraryPage.serializer(), KEPT_PAGE_MAX_AGE_MS)?.tracks
        }

    /** Whether the copy [keptLibraryTracks] reads is still the one of this moment: every edit writes it anew. */
    fun keptLibraryStamp(baseUrl: String, collection: String, collectionId: String): () -> Boolean {
        val file = keptPageName("libtracks-$collection", collectionId)?.let { keptFile(baseUrl, it) }
        val written = file?.lastModified() ?: 0L
        val long = file?.length() ?: 0L
        return { written > 0L && file?.lastModified() == written && file.length() == long }
    }

    /**
     * Apple's album, playlist or artist page, as rows.
     */
    suspend fun catalogTracks(
        baseUrl: String,
        kind: String,
        id: String,
    ): Result<List<AppleItem>> = catalogDetail(baseUrl, kind, id).map { it.tracks }

    /**
     * An Apple album, playlist or artist page, with the catalogue metadata and
     * related shelves the addon publishes alongside its tracks.
     *
     * The track-only route is still the contract older addons implement, so a
     * missing `meta`/`related` is an ordinary empty answer rather than a
     * failure.
     */
    suspend fun catalogDetail(
        baseUrl: String,
        kind: String,
        id: String,
        refresh: Boolean = false,
    ): Result<AppleRecommendationResponse> =
        get(
            baseUrl,
            listOf("catalog", kind, id),
            buildMap {
                if (refresh) put("refresh", "1")
                // An artist's page with every row Apple has on it.
                if (kind == "artists") put("views", "1")
            },
            AppleRecommendationResponse.serializer(),
            keepAs = keptPageName("catalog-$kind", id),
        )

    /** An album, playlist or artist page as it was last opened, for a first frame. */
    suspend fun keptCatalogDetail(baseUrl: String, kind: String, id: String): AppleRecommendationResponse? =
        keptPageName("catalog-$kind", id)?.let {
            kept(baseUrl, it, AppleRecommendationResponse.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    /**
     * Apple's own search, over the catalogue the listener chose.
     */
    suspend fun search(
        baseUrl: String,
        query: String,
        types: String = "songs,albums,playlists,artists",
        limit: Int = 20,
        offset: Int = 0,
        refresh: Boolean = false,
        mend: Boolean = false,
        /** A pause in typing: the main kinds only, in one Apple request. */
        live: Boolean = false,
    ): Result<AppleSearchResponse> =
        get(
            baseUrl,
            listOf("search"),
            buildMap {
                put("q", query)
                put("types", types)
                put("limit", limit.toString())
                put("offset", offset.toString())
                // The open results page's live re-read: past every kept copy.
                if (refresh) put("refresh", "1")
                // A submitted search may be mended for typos; a half-typed
                // one (search as you type) never is.
                if (mend) put("mend", "1")
                if (live) put("live", "1")
            },
            AppleSearchResponse.serializer(),
        )

    /**
     * Apple's typing suggestions: word completions and Top Results for the
     * letters so far, in about a third of a full search's time.
     */
    suspend fun suggest(baseUrl: String, query: String): Result<AppleSuggestResponse> =
        get(baseUrl, listOf("suggest"), mapOf("q" to query), AppleSuggestResponse.serializer())

    /** Apple's charts, by genre and chart name. */
    suspend fun charts(
        baseUrl: String,
        types: String = "songs,albums,playlists",
        genre: String = "",
        chart: String = "most-played",
        limit: Int = 25,
        refresh: Boolean = false,
    ): Result<AppleChartsResponse> =
        get(
            baseUrl,
            listOf("charts"),
            buildMap {
                put("types", types)
                put("chart", chart)
                put("limit", limit.toString())
                if (genre.isNotBlank()) put("genre", genre)
                if (refresh) put("refresh", "1")
            },
            AppleChartsResponse.serializer(),
            keepAs = chartsName(types, genre, chart, limit),
        )

    /** One song by Apple's number, as an album lists it. */
    suspend fun song(baseUrl: String, songId: String): Result<AppleItem?> =
        get(baseUrl, listOf("catalog", "songs", songId), emptyMap(), AppleSongResponse.serializer()).map { it.song }

    /** The genres [charts] can be asked for in the listener's country. */
    suspend fun chartGenres(baseUrl: String): Result<List<AppleGenre>> =
        get(baseUrl, listOf("charts", "genres"), emptyMap(), AppleGenreList.serializer()).map { it.genres }

    private fun chartsName(types: String, genre: String, chart: String, limit: Int): String? =
        keptPageName("charts", "$types-$genre-$chart-$limit")

    /** [charts] as they were last read, for a first frame. */
    suspend fun keptCharts(
        baseUrl: String,
        types: String = "songs,albums,playlists",
        genre: String = "",
        chart: String = "most-played",
        limit: Int = 25,
    ): AppleChartsResponse? = chartsName(types, genre, chart, limit)?.let {
        kept(baseUrl, it, AppleChartsResponse.serializer(), KEPT_PAGE_MAX_AGE_MS)
    }

    /** Apple's music-video metadata and preview assets. */
    suspend fun musicVideo(baseUrl: String, videoId: String): Result<AppleMusicVideo> =
        get(
            baseUrl,
            listOf("music-video", videoId),
            emptyMap(),
            AppleMusicVideo.serializer(),
        )

    /**
     * The full Widevine stream for one Apple Music music video.
     *
     * The addon mints the stream through Apple's webPlayback endpoint, keeps
     * the account tokens, and answers with the same addon-proxied HLS manifest
     * and license broker an Apple TV episode uses. The phone's own CDM does the
     * decrypting; no Apple token or content key reaches the app.
     */
    suspend fun musicVideoPlayback(
        baseUrl: String,
        videoId: String,
        maxHeight: Int = 1080,
        fairplay: Boolean = true,
    ): Result<AppleTvPlayback> =
        get(
            baseUrl,
            listOf("tv", "music-video", videoId, "play"),
            buildMap {
                put("maxHeight", maxHeight.toString())
                if (fairplay) {
                    put("drm", "fairplay")
                    // The answer comes as soon as Apple has said where the video is; the keys follow at
                    // keysURL while the player reads the first playlists and segments.
                    put("keys", "later")
                }
            },
            AppleTvPlaybackResponse.serializer(),
        ).map { it.playback }

    /** The signed-in account's own Apple Music social profile. */
    suspend fun socialProfile(baseUrl: String): Result<AppleSocialProfileEnvelope> =
        get(
            baseUrl,
            listOf("social", "profile"),
            emptyMap(),
            AppleSocialProfileEnvelope.serializer(),
        )

    /** Apple Music profile search. */
    suspend fun socialSearch(
        baseUrl: String,
        query: String,
        limit: Int = 25,
    ): Result<AppleSocialSearchEnvelope> =
        get(
            baseUrl,
            listOf("social", "search"),
            mapOf("q" to query, "limit" to limit.toString()),
            AppleSocialSearchEnvelope.serializer(),
        )

    /** One public Apple Music profile by handle or `sp.` id. */
    suspend fun socialPublicProfile(
        baseUrl: String,
        identifier: String,
    ): Result<AppleSocialProfile> =
        get(
            baseUrl,
            listOf("social", "profile", identifier),
            emptyMap(),
            AppleSocialProfile.serializer(),
        )

    /** Collaboration state of one Apple library playlist. */
    suspend fun playlistCollaboration(
        baseUrl: String,
        playlistId: String,
    ): Result<ApplePlaylistCollaboration> =
        get(
            baseUrl,
            listOf("social", "playlist", playlistId),
            emptyMap(),
            ApplePlaylistCollaboration.serializer(),
        )

    /** Enable collaboration on an Apple library playlist. */
    suspend fun enableCollaboration(
        baseUrl: String,
        playlistId: String,
        openInvitation: Boolean = true,
    ): Result<ApplePlaylistCollaboration> =
        postJson(
            baseUrl,
            listOf("social", "playlist", playlistId, "collaboration"),
            """{"openInvitation":${if (openInvitation) "true" else "false"}}""",
            ApplePlaylistCollaboration.serializer(),
        )

    /** Full Apple Music TTML lyrics for one catalogue song. */
    suspend fun lyrics(baseUrl: String, songId: String): Result<AppleLyricsResponse> =
        get(
            baseUrl,
            listOf("lyrics", songId),
            emptyMap(),
            AppleLyricsResponse.serializer(),
        )

    /** An Apple TV film's page: about, info, cast and crew, related titles. */
    suspend fun tvMovie(baseUrl: String, movieId: String): Result<AppleTvMovieDetail> =
        get(
            baseUrl,
            listOf("tv", "movie", movieId),
            emptyMap(),
            AppleTvMovieDetail.serializer(),
            keepAs = keptPageName("tv-movie", movieId),
        )

    /** An actor's or director's page. */
    suspend fun tvPerson(baseUrl: String, personId: String): Result<AppleTvPersonPage> =
        get(
            baseUrl, listOf("tv", "person", personId), emptyMap(), AppleTvPersonPage.serializer(),
            keepAs = keptPageName("tv-person", personId),
        )

    // Apple TV pages as they were last read, for a first frame.

    suspend fun keptTvPerson(baseUrl: String, personId: String): AppleTvPersonPage? =
        keptPageName("tv-person", personId)?.let {
            kept(baseUrl, it, AppleTvPersonPage.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    suspend fun keptTvMovie(baseUrl: String, movieId: String): AppleTvMovieDetail? =
        keptPageName("tv-movie", movieId)?.let {
            kept(baseUrl, it, AppleTvMovieDetail.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    suspend fun keptTvShowAbout(baseUrl: String, showId: String): AppleTvMovieDetail? =
        keptPageName("tv-about", showId)?.let {
            kept(baseUrl, it, AppleTvMovieDetail.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    suspend fun keptTvShow(baseUrl: String, showId: String): AppleTvShow? =
        keptPageName("tv-show", showId)?.let {
            kept(baseUrl, it, AppleTvShow.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    /** [kind] is "browse", "all", "shelf", "room" or "section". */
    suspend fun keptTvPlus(baseUrl: String, kind: String, id: String = "page"): AppleTvPlusPage? =
        keptPageName("tvplus-$kind", id)?.let {
            kept(baseUrl, it, AppleTvPlusPage.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    /** An Apple TV series' page beside its episodes: info, cast and crew, related titles. */
    suspend fun tvShowAbout(baseUrl: String, showId: String): Result<AppleTvMovieDetail> =
        get(
            baseUrl,
            listOf("tv", "show", showId, "about"),
            emptyMap(),
            AppleTvMovieDetail.serializer(),
            keepAs = keptPageName("tv-about", showId),
        )

    /** One Apple TV show and the episodes the account can play. */
    suspend fun tvShow(baseUrl: String, showId: String): Result<AppleTvShow> =
        get(
            baseUrl,
            listOf("tv", "show", showId),
            emptyMap(),
            AppleTvShow.serializer(),
            keepAs = keptPageName("tv-show", showId),
        )

    /** Apple TV+'s own home shelves: shows and movies, in Apple's order. */
    suspend fun tvPlusHome(baseUrl: String): Result<AppleTvPlusPage> =
        get(
            baseUrl,
            listOf("tv", "tvplus", "home"),
            emptyMap(),
            AppleTvPlusPage.serializer(),
        )

    /** The whole Apple TV+ channel from Apple's catalogue API: shelves and rooms. */
    suspend fun tvPlusBrowse(baseUrl: String): Result<AppleTvPlusPage> =
        get(
            baseUrl, listOf("tv", "tvplus", "browse"), emptyMap(), AppleTvPlusPage.serializer(),
            keepAs = keptPageName("tvplus-browse", "page"),
        )

    /** Every title of one TV+ shelf ("See All"). */
    suspend fun tvPlusShelf(baseUrl: String, id: String): Result<AppleTvPlusPage> =
        get(
            baseUrl, listOf("tv", "tvplus", "shelf", id), emptyMap(), AppleTvPlusPage.serializer(),
            keepAs = keptPageName("tvplus-shelf", id),
        )

    /** One TV+ category room, every shelf in full. */
    suspend fun tvPlusRoom(baseUrl: String, id: String): Result<AppleTvPlusPage> =
        get(
            baseUrl, listOf("tv", "tvplus", "room", id), emptyMap(), AppleTvPlusPage.serializer(),
            keepAs = keptPageName("tvplus-room", id),
        )

    /** One section of the full list, a page from [offset]. */
    suspend fun tvPlusSection(baseUrl: String, id: String, offset: Int): Result<AppleTvPlusPage> =
        get(
            baseUrl,
            listOf("tv", "tvplus", "section", id),
            mapOf("offset" to offset.toString()),
            AppleTvPlusPage.serializer(),
            keepAs = if (offset == 0) keptPageName("tvplus-section", id) else null,
        )

    /** Every Apple Original: series, then films. */
    suspend fun tvPlusAll(baseUrl: String): Result<AppleTvPlusPage> =
        get(
            baseUrl, listOf("tv", "tvplus", "all"), emptyMap(), AppleTvPlusPage.serializer(),
            keepAs = keptPageName("tvplus-all", "page"),
        )

    /** Library > Apple TV+'s search: Apple TV+ and Apple Music's own films. */
    suspend fun tvCatalogueSearch(baseUrl: String, query: String): Result<AppleTvPlusPage> =
        get(baseUrl, listOf("tv", "catalogue", "search"), mapOf("q" to query), AppleTvPlusPage.serializer())

    /** Apple TV+ search, as the public TV web page renders it. */
    suspend fun tvPlusSearch(baseUrl: String, query: String): Result<AppleTvPlusPage> =
        get(
            baseUrl,
            listOf("tv", "tvplus", "search"),
            mapOf("q" to query),
            AppleTvPlusPage.serializer(),
        )

    /**
     * A playable Apple TV episode or movie.
     *
     * The addon answers with an HLS manifest and a Widevine license endpoint;
     * both are absolute URLs on the addon, because the phone's CDM asks the
     * addon for the license and the player reads the manifest from there.
     */
    suspend fun tvPlayback(
        baseUrl: String,
        kind: String,
        contentId: String,
        maxHeight: Int = 540,
        caps: String = "",
        format: String? = null,
        drm: String? = null,
        wvHeight: Int? = null,
    ): Result<AppleTvPlayback> =
        get(
            baseUrl,
            listOf("tv", kind, contentId, "play"),
            buildMap {
                put("maxHeight", maxHeight.toString())
                put("caps", caps)
                if (!format.isNullOrBlank()) put("format", format)
                if (!drm.isNullOrBlank()) put("drm", drm)
                if (wvHeight != null) put("wvHeight", wvHeight.toString())
            },
            AppleTvPlaybackResponse.serializer(),
        ).map { it.playback }

    /** Rename a library playlist and replace its description. */
    suspend fun updatePlaylist(
        baseUrl: String,
        playlistId: String,
        name: String,
        description: String? = null,
    ): Result<AppleWriteResponse> =
        postForm(
            baseUrl,
            listOf("playlist", "update"),
            buildMap {
                put("id", playlistId)
                put("name", name)
                if (description != null) put("description", description)
            },
        )

    /** Rewrite a library playlist in a new track order, returning its new id. */
    suspend fun reorderPlaylist(
        baseUrl: String,
        playlistId: String,
        order: List<String>,
    ): Result<AppleWriteResponse> =
        postForm(
            baseUrl,
            listOf("playlist", "reorder"),
            mapOf("id" to playlistId, "order" to order.joinToString(",")),
        )

    /** Save an Auris-only cover for an Apple library playlist, raw bytes. */
    suspend fun setPlaylistCover(
        baseUrl: String,
        playlistId: String,
        imageBytes: ByteArray,
        contentType: String,
    ): Result<ApplePlaylistCover> =
        postBytes(
            baseUrl,
            listOf("cover", playlistId),
            imageBytes,
            contentType.ifBlank { "application/octet-stream" },
            ApplePlaylistCover.serializer(),
        )

    /** Remove the Auris-only cover, returning the playlist to Apple's artwork. */
    suspend fun resetPlaylistCover(
        baseUrl: String,
        playlistId: String,
    ): Result<ApplePlaylistCover> =
        postJson(
            baseUrl,
            listOf("cover", playlistId, "reset"),
            "{}",
            ApplePlaylistCover.serializer(),
        )

    /**
     * Apple's audio analysis of up to 50 catalogue songs: beats, bars, the
     * loudness curve, fades and album position. What the crossfade plans from.
     */
    suspend fun audioAnalysis(
        baseUrl: String,
        songIds: List<String>,
    ): Result<com.music.bitchord.playback.AppleAudioAnalysisResponse> =
        get(
            baseUrl,
            listOf("analysis", "songs"),
            mapOf("ids" to songIds.take(50).joinToString(",")),
            com.music.bitchord.playback.AppleAudioAnalysisResponse.serializer(),
        )

    /** Apple's role-by-role credits for one recording. */
    suspend fun credits(baseUrl: String, songId: String): Result<AppleCreditsResponse> =
        get(
            baseUrl,
            listOf("credits", songId),
            emptyMap(),
            AppleCreditsResponse.serializer(),
        )

    /** Add or remove one catalogue item from the listener's Apple library. */
    suspend fun setLibrary(
        baseUrl: String,
        kind: String,
        id: String,
        add: Boolean,
    ): Result<AppleWriteResponse> =
        postForm(
            baseUrl,
            listOf("library", if (add) "add" else "remove"),
            mapOf("kind" to kind, "ids" to id),
        )

    /** Which of these catalogue songs are in the listener's Apple library. */
    suspend fun songsInLibrary(baseUrl: String, songIds: List<String>): Result<List<String>> =
        postForm(baseUrl, listOf("library", "has"), mapOf("kind" to "songs", "ids" to songIds.joinToString(","))).map { it.there }

    /**
     * Apple's album, playlist and artist rows for one search query.
     */
    suspend fun browse(
        baseUrl: String,
        query: String,
        types: String = "albums,playlists,artists",
        limit: Int = 15,
    ): Result<AppleSearchResponse> {
        val text = addonFor(baseUrl).browse(
            query, types, limit,
            storefront = CatalogueCountry.of(listOf("search")),
        ).getOrElse {
            return Result.failure(it)
        }
        return runCatching { json.decodeFromString(AppleSearchResponse.serializer(), text) }
    }

    /** Apple's catalogue genres: the wall its own search page opens with. */
    suspend fun genres(baseUrl: String, limit: Int = 50): Result<List<AppleGenre>> =
        get(
            baseUrl,
            listOf("search", "genres"),
            mapOf("limit" to limit.toString()),
            AppleGenreList.serializer(),
            keepAs = "genres-$limit",
        ).map { it.genres }

    /** [genres] as they were last read: the wall is drawn from this at once. */
    suspend fun keptGenres(baseUrl: String, limit: Int = 50): List<AppleGenre>? =
        kept(baseUrl, "genres-$limit", AppleGenreList.serializer(), KEPT_PAGE_MAX_AGE_MS)?.genres

    /**
     * The New page's rows and the directory beneath them, as the addon
     * defines them — a row Apple adds is a server edit, not a new build.
     */
    suspend fun browsePage(baseUrl: String): Result<AppleBrowseSectionList> =
        get(
            baseUrl,
            listOf("browse", "sections"),
            emptyMap(),
            AppleBrowseSectionList.serializer(),
        )

    /** Apple's storefronts for the catalogue-country picker. */
    suspend fun storefronts(baseUrl: String): Result<AppleStorefronts> =
        get(
            baseUrl,
            listOf("storefronts"),
            emptyMap(),
            AppleStorefronts.serializer(),
        )

    /**
     * One of Apple's own pages, as the shelves it is actually made of.
     *
     * The rows come from Apple's editorial grouping rather than from a search
     * for a label: a shelf is the shelf the vendor draws, and it refreshes
     * with the page instead of with this build.
     */
    suspend fun editorialPage(
        baseUrl: String,
        page: String = "new",
        refresh: Boolean = false,
    ): Result<AppleEditorialPage> =
        get(
            baseUrl,
            listOf("browse", "page"),
            // A nonce bypasses the HTTP cache. refresh=1 also bypasses the
            // addon's short editorial cache for an explicit user refresh.
            buildMap {
                put("page", page)
                put("n", System.currentTimeMillis().toString())
                if (refresh) put("refresh", "1")
            },
            AppleEditorialPage.serializer(),
            keepAs = "page-$page",
        )

    /** Opens a typed room, grouping, chart or location-based concert hub. */
    suspend fun editorialDestination(
        baseUrl: String,
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
        refresh: Boolean = false,
    ): Result<AppleEditorialPage> =
        get(
            baseUrl,
            listOf("browse", "destination"),
            buildMap {
                put("kind", destination.kind)
                if (destination.id.isNotBlank()) put("id", destination.id)
                if (destination.popId.isNotBlank()) put("popId", destination.popId)
                if (destination.geo.isNotBlank()) put("geo", destination.geo)
                // A live read of an open room (MainViewModel.refreshOpenApplePageLive).
                if (refresh) put("refresh", "1")
            },
            AppleEditorialPage.serializer(),
            keepAs = destinationName(destination),
        )

    private fun destinationName(destination: com.music.bitchord.data.model.AppleEditorialDestination): String? =
        // Concerts are read for where the listener is now.
        // and what was last played changes with every song.
        if (destination.kind == "concerts" || destination.kind == "recent") null
        else keptPageName(destination.kind, destination.id + destination.popId.let { if (it.isBlank()) "" else "-$it" })

    /**
     * A genre's own page, as the sections Apple draws on it.
     *
     * The tile is an apple-curator; the addon resolves the grouping behind it
     * and republishes that page's shelves — playlists, new releases, essential
     * albums, artists — without capping any of them.
     */
    suspend fun genrePage(baseUrl: String, curatorId: String, refresh: Boolean = false): Result<AppleEditorialPage> =
        get(
            baseUrl,
            listOf("browse", "genre"),
            buildMap {
                put("id", curatorId)
                put("n", System.currentTimeMillis().toString())
                if (refresh) put("refresh", "1")
            },
            AppleEditorialPage.serializer(),
            keepAs = keptPageName("genre", curatorId),
        )

    // Section pages as they were last read, or read ahead: drawn on the tap
    // itself, whatever the network is doing, and replaced by the fresh answer.

    suspend fun keptGenrePage(baseUrl: String, curatorId: String): AppleEditorialPage? =
        keptPageName("genre", curatorId)?.let {
            kept(baseUrl, it, AppleEditorialPage.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    suspend fun keptCuratorPage(baseUrl: String, curatorId: String): AppleEditorialPage? =
        keptPageName("curator", curatorId)?.let {
            kept(baseUrl, it, AppleEditorialPage.serializer(), KEPT_PAGE_MAX_AGE_MS)
        }

    suspend fun keptDestination(
        baseUrl: String,
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
    ): AppleEditorialPage? = destinationName(destination)?.let {
        kept(baseUrl, it, AppleEditorialPage.serializer(), KEPT_PAGE_MAX_AGE_MS)
    }

    /** Whether a copy of this page was read within [AHEAD_RENEW_MS]. */
    private fun readLately(baseUrl: String, name: String?): Boolean {
        val file = name?.let { keptFile(baseUrl, it) } ?: return true
        return file.isFile && System.currentTimeMillis() - file.lastModified() in 0 until AHEAD_RENEW_MS
    }

    /**
     * Keeps a copy of the pages the tiles on screen open, before any is tapped.
     * One at a time, and only those without a copy of the last half day: some
     * twenty kilobytes each.
     */
    suspend fun readAhead(
        baseUrl: String,
        genres: List<String>,
        destinations: List<com.music.bitchord.data.model.AppleEditorialDestination>,
    ) {
        var failures = 0
        for (id in genres.distinct()) {
            if (readLately(baseUrl, keptPageName("genre", id))) continue
            if (genrePage(baseUrl, id).isFailure && ++failures > 2) return
        }
        for (destination in destinations.distinct()) {
            if (readLately(baseUrl, destinationName(destination))) continue
            if (editorialDestination(baseUrl, destination).isFailure && ++failures > 2) return
        }
    }

    /**
     * One page of the library into its kept copy, read to its end; false when the addon could not be read. Of a list longer
     * than [WHOLE_AHEAD_MOST] nothing is kept: half of it must never pass for all.
     */
    internal suspend fun keepLibraryTracks(baseUrl: String, collection: String, id: String): Boolean {
        val name = keptPageName("libtracks-$collection", id) ?: return true
        val first = libraryTracks(baseUrl, collection, id).getOrElse { return false }
        if (first.tracks.isEmpty() || first.hasMore && first.total !in 1..WHOLE_AHEAD_MOST) return true
        val all = rest(first, PAGE_OF_TRACKS) { offset -> libraryTracks(baseUrl, collection, id, offset, PAGE_OF_TRACKS) }
            .getOrElse { return false }
        withContext(Dispatchers.IO) {
            keep(
                baseUrl, name,
                json.encodeToString(AppleLibraryPage.serializer(), AppleLibraryPage(tracks = all, version = first.version)),
            )
        }
        return true
    }

    private const val PAGE_OF_TRACKS = 100
    private const val WHOLE_AHEAD_MOST = 500

    /**
     * The library's first albums and playlists, kept before one is tapped: opened for the first time they stood
     * without songs for more than a second (2026-12-28). One at a time, and only those without a copy, so each is
     * asked for once. See [keepLibraryTracks] for long ones.
     */
    internal suspend fun readLibraryAhead(baseUrl: String, pages: List<LibraryAhead>) {
        var failures = 0
        for (page in pages) {
            val name = keptPageName((if (page.library) "libtracks-" else "catalog-") + page.collection, page.id) ?: continue
            val file = keptFile(baseUrl, name) ?: return
            if (file.isFile && System.currentTimeMillis() - file.lastModified() in 0 until KEPT_PAGE_MAX_AGE_MS) continue
            val failed = if (page.library) {
                !keepLibraryTracks(baseUrl, page.collection, page.id)
            } else {
                catalogDetail(baseUrl, page.collection, page.id).isFailure
            }
            if (failed && ++failures > 2) return
            kotlinx.coroutines.delay(150)
        }
    }

    private const val AHEAD_RENEW_MS = 12 * 60 * 60 * 1000L

    /** An ordinary curator's complete playlist catalogue, not a search for its name. */
    suspend fun curatorPage(baseUrl: String, curatorId: String, refresh: Boolean = false): Result<AppleEditorialPage> =
        get(
            baseUrl,
            listOf("browse", "curator"),
            buildMap {
                put("id", curatorId)
                put("n", System.currentTimeMillis().toString())
                if (refresh) put("refresh", "1")
            },
            AppleEditorialPage.serializer(),
            keepAs = keptPageName("curator", curatorId),
        )

    /** An Apple artist's albums, as the rows the artist page draws. */
    suspend fun artistAlbums(baseUrl: String, artistId: String): Result<List<AppleItem>> =
        get(
            baseUrl,
            listOf("catalog", "artists", artistId, "albums"),
            emptyMap(),
            AppleItemList.serializer(),
            keepAs = keptPageName("artist-albums", artistId),
        ).map { it.items }

    /** [artistAlbums] as they were last read, for a first frame. */
    suspend fun keptArtistAlbums(baseUrl: String, artistId: String): List<AppleItem>? =
        keptPageName("artist-albums", artistId)?.let {
            kept(baseUrl, it, AppleItemList.serializer(), KEPT_PAGE_MAX_AGE_MS)?.items
        }

    /** Apple's stations: the listener's own, and the ones Apple builds. */
    suspend fun stations(baseUrl: String): Result<List<AppleStation>> =
        get(baseUrl, listOf("radio", "stations"), emptyMap(), AppleStationList.serializer())
            .map { it.stations }

    /** Apple's live stations — continuous streams rather than song queues. */
    suspend fun liveStations(baseUrl: String, limit: Int = 25, refresh: Boolean = false): Result<List<AppleStation>> =
        get(
            baseUrl,
            listOf("radio", "live"),
            // A pull reads Apple, past the addon's copy and the phone's.
            buildMap {
                put("limit", limit.toString())
                if (refresh) {
                    put("refresh", "1")
                    put("n", System.currentTimeMillis().toString())
                }
            },
            AppleStationList.serializer(),
            keepAs = "radio-live-$limit",
        ).map { it.stations }

    /**
     * Apple's own Radio page, as its sections of stations and playlists.
     */
    suspend fun radioSections(baseUrl: String): Result<List<AppleRadioShelf>> =
        get(baseUrl, listOf("radio", "sections"), emptyMap(), AppleRadioShelves.serializer())
            .map { it.shelves }

    /**
     * Creates a playlist of the listener's own.
     *
     * Apple's own playlists are the ones Apple's own app creates, and they
     * are the only ones an Apple row can be filed into: a playlist of another
     * service holds that service's ids.
     */
    suspend fun createPlaylist(baseUrl: String, name: String): Result<AppleWriteResponse> =
        postForm(baseUrl, listOf("library", "playlists"), mapOf("name" to name.trim()))

    /**
     * The stations other broadcasters run, which Apple lists separately.
     *
     * They are live in the same way Apple's own are, and they come from
     * other people — which is what the row under them says.
     */
    suspend fun internationalStations(
        baseUrl: String,
        limit: Int = 12,
        refresh: Boolean = false,
    ): Result<List<AppleStation>> =
        get(
            baseUrl,
            listOf("radio", "international"),
            buildMap {
                put("limit", limit.toString())
                if (refresh) {
                    put("refresh", "1")
                    put("n", System.currentTimeMillis().toString())
                }
            },
            AppleStationList.serializer(),
            keepAs = "radio-international-$limit",
        ).map { it.stations }

    /** Apple's own station search. */
    suspend fun searchStations(
        baseUrl: String,
        term: String,
        limit: Int = 25,
    ): Result<List<AppleStation>> {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return Result.success(emptyList())
        return get(
            baseUrl,
            listOf("radio", "search"),
            mapOf("q" to trimmed, "limit" to limit.toString()),
            AppleStationList.serializer(),
        ).map { it.stations }
    }

    /**
     * One live station's playable stream.
     *
     * The addon reads Apple's own manifest and key identifiers and publishes
     * them here; the license itself stays on the addon, because it has to be
     * bought with the listener's account.
     */
    suspend fun liveStream(baseUrl: String, stationId: String): Result<AppleLiveStream> {
        if (stationId.isBlank()) return Result.failure(AppleException("That is not a station"))
        return get(
            baseUrl,
            listOf("radio", "station", stationId, "live"),
            emptyMap(),
            AppleLiveStreamResponse.serializer(),
        ).mapCatching { response ->
            response.live ?: throw AppleException("That station has no live stream")
        }
    }

    /** One station by its own id: its name, its picture and whether it is live. */
    suspend fun station(baseUrl: String, stationId: String): Result<AppleStation?> {
        if (stationId.isBlank()) return Result.success(null)
        return get(
            baseUrl,
            listOf("radio", "station", stationId),
            emptyMap(),
            AppleStationResponse.serializer(),
        ).map { it.station }
    }

    /** The station Apple built for one song, when it has one. */
    suspend fun stationForSong(baseUrl: String, songId: String): Result<AppleStation?> {
        if (songId.isBlank()) return Result.success(null)
        return get(
            baseUrl,
            listOf("radio", "song", songId, "station"),
            emptyMap(),
            AppleStationResponse.serializer(),
        ).map { it.station }
    }

    /**
     * How the listener has rated a track: a favourite, "suggest less", or neither.
     *
     * The addon answers from Apple's own ratings, which is the only answer
     * that agrees with the Apple Music app on another device.
     */
    suspend fun rating(baseUrl: String, songId: String): Result<AppleRatingResponse> =
        get(
            baseUrl,
            listOf("library", "ratings", songId),
            emptyMap(),
            AppleRatingResponse.serializer(),
        )

    /** "Suggest less", or that taken back. Only where [rating] answered with [AppleRatingResponse.disliked]: older addons take -1 for a star. */
    suspend fun setSuggestLess(baseUrl: String, songId: String, less: Boolean): Result<Boolean> =
        postForm(
            baseUrl,
            listOf("library", "ratings", songId),
            mapOf("liked" to if (less) "-1" else "0"),
        ).map { true }

    /**
     * Rates a track as a favourite, or takes the rating back.
     *
     * Taking a rating back is what removes the row from Apple's *Favourite
     * Songs*: Apple keeps the favourites playlist and the rating in step, so
     * the rating is the one that is written.
     */
    suspend fun setFavourite(
        baseUrl: String,
        songId: String,
        liked: Boolean,
    ): Result<Boolean> =
        postForm(
            baseUrl,
            listOf("library", "ratings", songId),
            mapOf("liked" to if (liked) "1" else "0"),
        ).map { true }

    /**
     * Removes tracks from Apple's Favourite Songs outright.
     *
     * Used when a track is *disliked* rather than merely unstarred: a
     * dislike in the player means "not this, ever", and Apple's own answer
     * to that is to take the row out of the favourites playlist.
     */
    suspend fun removeFromFavourites(
        baseUrl: String,
        songIds: List<String>,
    ): Result<Int> =
        postForm(
            baseUrl,
            listOf("library", "favorites", "remove"),
            mapOf("ids" to songIds.joinToString(",")),
        ).map { it.removed }

    /** Adds tracks to one Apple Music playlist. */
    suspend fun addToPlaylist(
        baseUrl: String,
        playlistId: String,
        songIds: List<String>,
    ): Result<AppleWriteResponse> =
        postForm(
            baseUrl,
            listOf("library", "playlists", playlistId, "tracks"),
            mapOf("ids" to songIds.joinToString(",")),
        )

    /** Removes tracks from one Apple Music playlist. */
    suspend fun removeFromPlaylist(
        baseUrl: String,
        playlistId: String,
        songIds: List<String>,
    ): Result<AppleWriteResponse> =
        deleteForm(
            baseUrl,
            listOf("library", "playlists", playlistId, "tracks"),
            mapOf("ids" to songIds.joinToString(",")),
        )

    // ── transport ──────────────────────────────────────────────────────────

    /**
     * Where the last answer of a tab's page is kept between launches.
     *
     * Radio and New used to open on a spinner for as long as the network
     * took, every launch. The page the listener saw last time is a better
     * first frame: it is drawn from here at once and the fresh answer
     * replaces it when it lands, as Home's own page does ([HomeFeedCache]).
     * Set once at startup; null keeps nothing.
     */
    @Volatile
    var keepDir: java.io.File? = null

    /** A kept answer older than this is not drawn: it is no longer "last time". */
    private const val KEPT_MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /**
     * Library lists, opened pages and the genre wall. These are drawn first
     * and replaced by the fresh answer a moment later, so a week-old copy is
     * still a better first frame than a skeleton.
     */
    private const val KEPT_PAGE_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
    private const val PAGES_SIDE_BY_SIDE = 6

    /** Opened pages kept per addon; the oldest go first. */
    private const val KEPT_PAGES_MAX = 450

    /** A file-safe name for one page's copy, or null for an id that is not one. */
    private fun keptPageName(prefix: String, id: String): String? =
        id.takeIf { it.isNotBlank() && it.length <= 120 }
            ?.let { "page~$prefix-" + it.replace(Regex("[^A-Za-z0-9._-]"), "_") }

    private val keepWrites = java.util.concurrent.atomic.AtomicInteger()

    /** Drops the oldest page copies once there are more than [KEPT_PAGES_MAX]. */
    private fun prunePages(dir: java.io.File) {
        val pages = dir.listFiles { file -> file.name.startsWith("page~") } ?: return
        if (pages.size <= KEPT_PAGES_MAX) return
        pages.sortedBy { it.lastModified() }
            .take(pages.size - KEPT_PAGES_MAX)
            .forEach { it.delete() }
    }

    /** Per addon, by a hash: the address carries the listener's own token. */
    private fun keptFile(baseUrl: String, name: String, sf: String = CatalogueCountry.ofKept(name)): java.io.File? {
        val dir = keepDir ?: return null
        val identity = if (sf.isBlank()) baseUrl else "$baseUrl|sf=$sf"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return java.io.File(dir, "$name-$digest.json")
    }

    private fun keep(baseUrl: String, name: String, text: String, sf: String = CatalogueCountry.ofKept(name)) {
        val target = keptFile(baseUrl, name, sf) ?: return
        runCatching {
            // A unique temp name and atomic replace: two writers for the same
            // target can no longer interleave on one .tmp or see a truncated
            // file, and a failed replace never writes into the target itself.
            com.music.bitchord.data.writeTextAtomically(target, text)
            if (name.startsWith("page~") && keepWrites.incrementAndGet() % 25 == 0) {
                target.parentFile?.let(::prunePages)
            }
        }
    }

    /** The answer last kept under [name], or null when there is none fit to draw. */
    private suspend fun <T> kept(
        baseUrl: String,
        name: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        maxAgeMs: Long = KEPT_MAX_AGE_MS,
    ): T? = withContext(Dispatchers.IO) {
        val file = keptFile(baseUrl, name) ?: return@withContext null
        if (!file.isFile) return@withContext null
        if (System.currentTimeMillis() - file.lastModified() !in 0 until maxAgeMs) {
            return@withContext null
        }
        runCatching { json.decodeFromString(serializer, withWholePictures(file.readText())) }.getOrNull()
    }

    /** [editorialPage] as it was last read, for a first frame. */
    suspend fun keptEditorialPage(baseUrl: String, page: String): AppleEditorialPage? =
        kept(baseUrl, "page-$page", AppleEditorialPage.serializer())

    /** [liveStations] as they were last read, for a first frame. */
    suspend fun keptLiveStations(baseUrl: String, limit: Int = 25): List<AppleStation>? =
        kept(baseUrl, "radio-live-$limit", AppleStationList.serializer())?.stations

    /** [internationalStations] as they were last read, for a first frame. */
    suspend fun keptInternationalStations(baseUrl: String, limit: Int = 12): List<AppleStation>? =
        kept(baseUrl, "radio-international-$limit", AppleStationList.serializer())?.stations

    /**
     * Requests on their way, by address. A second caller for the same address
     * waits for the first one's answer instead of asking again.
     *
     * The call itself runs here rather than in the caller's coroutine. OkHttp's
     * blocking call cannot be interrupted by a cancelled coroutine, so a screen
     * that had moved on (a new search, a page closed) still waited for its old
     * request to finish before its next one could start: Apple's type-ahead
     * search and the Search key's search of the same words were paid for one
     * after the other. Now the caller stops waiting at once and the old answer
     * still lands for whoever asks for it next.
     */
    private val flights = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<String>>()
    private val flightScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
    )

    /** Carries a cancellation out through [runCatching], which would keep it. */
    private class CancellationRethrow(override val cause: kotlinx.coroutines.CancellationException) :
        RuntimeException(cause)

    /**
     * A video's `/play` counts as pressing play for the server. Asked faster than the press itself
     * came through it is refused; once that is through, again.
     */
    private fun sound(request: Request): okhttp3.Response {
        val response = http.newCall(request).execute()
        if (response.code != 402 || !request.url.encodedPath.endsWith("/play")) return response
        if (com.music.bitchord.data.account.TurnAnswers.question(response) == null || !com.music.bitchord.data.account.Turn.claimed()) return response
        response.close()
        return http.newCall(request).execute()
    }

    private suspend fun fetchText(url: String): String {
        val flight = flights[url] ?: run {
            val fresh = flightScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                val request = Request.Builder().url(url).get().build()
                sound(request).use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code == 429) {
                        throw AppleBusyException(response.header("Retry-After")?.trim()?.toLongOrNull() ?: 5L)
                    }
                    if (response.code == 404) throw AppleMissingException()
                    if (response.code == 402) Refusal.inBody(text)?.let { throw AppleException(it.words) }
                    if (response.code in 502..504) throw AppleAwayException(response.code)
                    if (!response.isSuccessful) {
                        throw AppleException("Apple Music request failed (${response.code})")
                    }
                    text
                }
            }
            val earlier = flights.putIfAbsent(url, fresh)
            if (earlier != null) {
                fresh.cancel()
                earlier
            } else {
                fresh.invokeOnCompletion { flights.remove(url, fresh) }
                fresh.start()
                fresh
            }
        }
        return flight.await()
    }

    private suspend fun <T> get(
        baseUrl: String,
        segments: List<String>,
        params: Map<String, String>,
        serializer: kotlinx.serialization.KSerializer<T>,
        keepAs: String? = null,
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            if (segments.firstOrNull() in COUNTRY_PAGES) CatalogueCountry.learn(baseUrl)
            // Taken before the request: a page that arrives after the country was changed is still the old one's.
            val country = keepAs?.let(CatalogueCountry::ofKept).orEmpty()
            val text = try {
                val url = endpoint(baseUrl, segments, params)
                try {
                    fetchText(url)
                } catch (failure: AppleException) {
                    delay(failure.worthAMoment() ?: throw failure)
                    fetchText(url)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // This caller has moved on. It stops here; it is not handed a
                // "failed" answer it might draw.
                throw CancellationRethrow(cancelled)
            }
            json.decodeFromString(serializer, withWholePictures(text)).also {
                if (keepAs != null) keep(baseUrl, keepAs, text, country)
            }
        }.onFailure { failure ->
            if (failure is CancellationRethrow) throw failure.cause
        }.onFailure { failure ->
            if (failure !is kotlinx.coroutines.CancellationException) {
                TrackLog.d(TAG, "GET ${segments.joinToString("/")} failed: ${failure.message}")
            }
        }
    }

    /**
     * A POST whose body is JSON and whose failure keeps the addon's message.
     *
     * The social routes answer with a typed error — `needs_apple_friends`,
     * `apple_signature_required` — and the sheet has to say which one happened.
     * A bare status code would turn every one of them into "request failed".
     */
    /**
     * A POST whose body is the uploaded file itself.
     *
     * Covers are sent as their exact original bytes, not base64: a 24 MP
     * photo must not grow by a third before nginx sees it.
     */
    private suspend fun <T> postBytes(
        baseUrl: String,
        segments: List<String>,
        bytes: ByteArray,
        contentType: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        params: Map<String, String> = emptyMap(),
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(endpoint(baseUrl, segments, params))
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (response.code == 413) throw AppleTooLargeException()
                if (!response.isSuccessful) {
                    throw AppleException(
                        addonError(text) ?: "Apple Music request failed (${response.code})",
                    )
                }
                json.decodeFromString(serializer, text)
            }
        }.onFailure { failure ->
            if (failure !is kotlinx.coroutines.CancellationException) {
                TrackLog.d(TAG, "POST ${segments.joinToString("/")} failed: ${failure.message}")
            }
        }
    }

    private suspend fun <T> postJson(
        baseUrl: String,
        segments: List<String>,
        body: String,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(endpoint(baseUrl, segments, emptyMap()))
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AppleException(
                        addonError(text) ?: "Apple Music request failed (${response.code})",
                    )
                }
                json.decodeFromString(serializer, text)
            }
        }
    }

    /** The listener's imports from other services, the newest first. */
    suspend fun imports(baseUrl: String): Result<List<ImportJob>> =
        get(baseUrl, listOf("library", "import"), emptyMap(), ImportJobs.serializer()).map { it.jobs }

    /** One import with the songs that are still open. */
    suspend fun import(baseUrl: String, id: Long): Result<ImportJob> =
        get(baseUrl, listOf("library", "import", id.toString()), emptyMap(), ImportJob.serializer())

    suspend fun importLink(baseUrl: String, link: String): Result<ImportStarted> =
        postJson(baseUrl, listOf("library", "import"), buildJsonObject { put("link", link) }.toString(), ImportStarted.serializer())

    suspend fun importFile(baseUrl: String, name: String, bytes: ByteArray): Result<ImportStarted> =
        postBytes(
            baseUrl, listOf("library", "import"), bytes, "application/octet-stream", ImportStarted.serializer(),
            params = mapOf("name" to name),
        )

    suspend fun importLists(baseUrl: String, lists: ImportLists): Result<ImportStarted> =
        postJson(baseUrl, listOf("library", "import"), json.encodeToString(ImportLists.serializer(), lists), ImportStarted.serializer())

    /** The right recording for one song of an import; a blank [choice] says none of them is. */
    suspend fun chooseImport(baseUrl: String, id: Long, list: Int, pos: Int, choice: String): Result<Unit> =
        postJson(
            baseUrl,
            listOf("library", "import", id.toString(), "choose"),
            buildJsonObject { put("list", list); put("pos", pos); put("id", choice) }.toString(),
            kotlinx.serialization.json.JsonObject.serializer(),
        ).map { }

    suspend fun stopImport(baseUrl: String, id: Long): Result<Unit> =
        postJson(baseUrl, listOf("library", "import", id.toString(), "stop"), "{}", kotlinx.serialization.json.JsonObject.serializer()).map { }

    /** Takes the import off the list; the music it brought stays. */
    suspend fun forgetImport(baseUrl: String, id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(endpoint(baseUrl, listOf("library", "import", id.toString()), emptyMap())).delete().build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw AppleException("Apple Music request failed (${response.code})")
            }
        }
    }

    /** The message inside the addon's `{"error": {"message": ...}}`. */
    private fun addonError(text: String): String? = runCatching {
        json.parseToJsonElement(text)
            .jsonObject["error"]
            ?.jsonObject
            ?.get("message")
            ?.jsonPrimitive
            ?.content
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private suspend fun postForm(
        baseUrl: String,
        segments: List<String>,
        fields: Map<String, String>,
    ): Result<AppleWriteResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val body = fields.entries.joinToString("&") { (key, value) ->
                "${key.urlEncode()}=${value.urlEncode()}"
            }
            val request = Request.Builder()
                .url(endpoint(baseUrl, segments, emptyMap()))
                .post(body.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AppleException("Apple Music request failed (${response.code})")
                }
                json.decodeFromString(AppleWriteResponse.serializer(), text)
            }
        }
    }

    private suspend fun deleteForm(
        baseUrl: String,
        segments: List<String>,
        fields: Map<String, String>,
    ): Result<AppleWriteResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val body = fields.entries.joinToString("&") { (key, value) ->
                "${key.urlEncode()}=${value.urlEncode()}"
            }
            val request = Request.Builder()
                .url(endpoint(baseUrl, segments, emptyMap()))
                .delete(body.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw AppleException("Apple Music request failed (${response.code})")
                }
                json.decodeFromString(AppleWriteResponse.serializer(), text)
            }
        }
    }

    private fun endpoint(
        baseUrl: String,
        segments: List<String>,
        params: Map<String, String>,
    ): String {
        val base = baseUrl.toHttpUrlOrNull()
            ?: throw AppleException("That is not a usable address")
        val builder = base.newBuilder()
        segments.forEach(builder::addPathSegment)
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val sf = CatalogueCountry.of(segments)
        if (sf.isNotBlank() && "sf" !in params) builder.addQueryParameter("sf", sf)
        return builder.build().toString()
    }

    private fun String.urlEncode(): String =
        java.net.URLEncoder.encode(this, "UTF-8")
}

/** A picture's address whose size is filled in and whose kind is not, ".../900x900bb.{f}". */
private val OPEN_KIND = Regex("""(/\d+x\d+[A-Za-z.-]{0,12})\.\{f\}""")

/**
 * [answer] with every picture's address complete. The whole Charts page came with that placeholder left in: Apple refuses such
 * an address, and all its covers stayed grey (2026-12-29). An address with its size open too is a template and stays one.
 */
internal fun withWholePictures(answer: String): String =
    if ("{f}" in answer) OPEN_KIND.replace(answer, "$1.jpg") else answer

/** The storefronts Apple publishes, for the catalogue-country picker. */
@kotlinx.serialization.Serializable
data class AppleStorefront(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("name") val name: String = "",
)

@kotlinx.serialization.Serializable
data class AppleStorefronts(
    @kotlinx.serialization.SerialName("storefronts") val storefronts: List<AppleStorefront> = emptyList(),
    /** The Apple account's own country: what its songs play from. */
    @kotlinx.serialization.SerialName("playback") val playback: String = "",
    /** The country this phone is in, by its internet address; "" where Apple Music has no catalogue. */
    @kotlinx.serialization.SerialName("here") val here: String = "",
)

/** The pages another country changes. */
private val COUNTRY_PAGES = setOf("browse", "catalog", "charts", "home", "radio", "search")

/** A failure that came from the Apple side rather than from the app. */
open class AppleException(message: String) : Exception(message)

/** Apple answered that it has no such thing: asking again will not help. */
class AppleMissingException : AppleException("Apple Music request failed (404)")

/** What was sent is larger than the server takes. */
class AppleTooLargeException : AppleException("Too large (413)")

/** Our server is just being restarted, or Apple's did not answer it: the next request comes through. */
class AppleAwayException(code: Int) : AppleException("Apple Music request failed ($code)")

/** How long a request waits before it is sent once more by itself, or null when the page had better say so. */
internal fun AppleException.worthAMoment(): Long? = when (this) {
    is AppleAwayException -> 700L
    is AppleBusyException -> (retryAfterS * 1000L).takeIf { it in 0L..2_000L }?.coerceAtLeast(500L)
    else -> null
}

/** Apple is taking no more searches for a moment; asking again after [retryAfterS] works. */
class AppleBusyException(val retryAfterS: Long) :
    AppleException("Apple Music is busy. Trying again shortly.")

/** The addon's answer to [AppleCatalogue.songMotion]. */
@kotlinx.serialization.Serializable
data class AppleSongMotionResponse(
    val motion: Map<String, AppleSongMotion?> = emptyMap(),
)

@Serializable
data class AppleSongMotion(
    val square: String? = null,
    val tall: String? = null,
)

/** The addon's answer to [AppleCatalogue.warmQueue]. */
@Serializable
data class AppleWarmResponse(
    @kotlinx.serialization.SerialName("ok") val ok: Boolean = false,
)

/** The addon's answer to a recommendations or tracks request. */
@kotlinx.serialization.Serializable
data class AppleRecommendationResponse(
    @kotlinx.serialization.SerialName("tracks") val tracks: List<AppleItem> = emptyList(),
    /** Catalogue metadata for an opened album, playlist or artist page. */
    @kotlinx.serialization.SerialName("meta") val meta: ApplePageMeta? = null,
    /** Related shelves — More By, Appears On, You Might Also Like, etc. */
    @kotlinx.serialization.SerialName("related") val related: List<AppleShelf> = emptyList(),
    /** An artist's every song, when [tracks] is only the first hundred. */
    @kotlinx.serialization.SerialName("tracksRoomId") val tracksRoomId: String = "",
)

/**
 * The square cover of a page that was opened without one, as from a link: the
 * addon's own, else its header when that is the plain cover at another size,
 * else the cover its first song carries.
 */
internal fun pageCover(meta: ApplePageMeta?, firstSongCover: String?): String? =
    meta?.artworkURL?.takeIf { it.isNotBlank() }
        ?: meta?.heroArtworkURL?.takeIf { it.isNotBlank() && !meta.heroIsEditorial }
            ?.replace(PAGE_COVER_SIZE, "/600x600$1")
        ?: firstSongCover?.takeIf { it.isNotBlank() }

private val PAGE_COVER_SIZE = Regex("""/1200x1600([a-z]{0,3}\.(?:jpg|jpeg|png|webp))(?=$|\?)""")

/** Apple's own metadata for one opened page. */
@kotlinx.serialization.Serializable
data class ApplePageMeta(
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("subtitle") val subtitle: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    /** Apple's first genre of the album, as its header shows it. */
    @kotlinx.serialization.SerialName("genre") val genre: String? = null,
    @kotlinx.serialization.SerialName("releaseDate") val releaseDate: String? = null,
    @kotlinx.serialization.SerialName("copyright") val copyright: String? = null,
    @kotlinx.serialization.SerialName("recordLabel") val recordLabel: String? = null,
    @kotlinx.serialization.SerialName("trackCount") val trackCount: Int? = null,
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long? = null,
    @kotlinx.serialization.SerialName("curator") val curator: String? = null,
    @kotlinx.serialization.SerialName("curatorId") val curatorId: String? = null,
    /** "curators" or "apple-curators". */
    @kotlinx.serialization.SerialName("curatorType") val curatorType: String? = null,
    @kotlinx.serialization.SerialName("lastModified") val lastModified: String? = null,
    /** The square cover, for a page opened without its card (a link). */
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("heroArtworkURL") val heroArtworkURL: String? = null,
    /** Whether [heroArtworkURL] is editorial art rather than the square cover. */
    @kotlinx.serialization.SerialName("heroIsEditorial") val heroIsEditorial: Boolean = false,
    /** Apple's Oklch-adjusted flat wash for the opened page, as #RRGGBB. */
    @kotlinx.serialization.SerialName("pageBackgroundColor") val pageBackgroundColor: String? = null,
    /** The artwork's unadjusted bgColor, for the header's contrast glow. */
    @kotlinx.serialization.SerialName("artworkBgColor") val artworkBgColor: String? = null,
    /** The type colour that comes with a moving cover; it decides whether the cover counts as dark. */
    /** A chart or a Replay: its songs carry their position beside the cover. */
    @kotlinx.serialization.SerialName("showsPositions") val showsPositions: Boolean = false,
    @kotlinx.serialization.SerialName("artworkTextColor") val artworkTextColor: String? = null,
    @kotlinx.serialization.SerialName("motionArtworkURL") val motionArtworkURL: String? = null,
    @kotlinx.serialization.SerialName("motionTallURL") val motionTallURL: String? = null,
    @kotlinx.serialization.SerialName("motionPreviewURL") val motionPreviewURL: String? = null,
    @kotlinx.serialization.SerialName("motionTallPreviewURL") val motionTallPreviewURL: String? = null,
    @kotlinx.serialization.SerialName("audioBadges") val audioBadges: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("digitalMaster") val digitalMaster: Boolean = false,
    @kotlinx.serialization.SerialName("inLibrary") val inLibrary: Boolean? = null,
    /** An artist's header, on an artist's page. */
    @kotlinx.serialization.SerialName("artistArt") val artistArt: AppleArtistHeader? = null,
)

/** The photo, logo, clip and colours at the top of an artist's page; the colours are RRGGBB. */
@kotlinx.serialization.Serializable
data class AppleArtistHeader(
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val logo: String? = null,
    val logoWidth: Int = 0,
    val logoHeight: Int = 0,
    val video: String? = null,
    val background: String = "",
    val accent: String = "",
)

/** The addon's answer to a typing suggestion request. */
@kotlinx.serialization.Serializable
data class AppleSuggestResponse(
    @kotlinx.serialization.SerialName("terms") val terms: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("topResults") val topResults: List<AppleItem> = emptyList(),
)

/** The addon's answer to a search. */
@kotlinx.serialization.Serializable
data class AppleSearchResponse(
    @kotlinx.serialization.SerialName("tracks") val tracks: List<AppleItem> = emptyList(),
    /** Apple's mixed Top Results for the query: songs, albums, artists, playlists… in Apple's order. */
    @kotlinx.serialization.SerialName("topResults") val topResults: List<AppleItem> = emptyList(),
    /** Apple's order of the All page's sections for this query. */
    @kotlinx.serialization.SerialName("sectionOrder") val sectionOrder: List<String> = emptyList(),
    /** What the query was mended to ("dance stashun" -> "dance station"); the rows are its. */
    @kotlinx.serialization.SerialName("correctedQuery") val correctedQuery: String? = null,
    @kotlinx.serialization.SerialName("albums") val albums: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("playlists") val playlists: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("artists") val artists: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("stations") val stations: List<AppleStation> = emptyList(),
    @kotlinx.serialization.SerialName("musicVideos") val musicVideos: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("curators") val curators: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("videoExtras") val videoExtras: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("categories") val categories: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("profiles") val profiles: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("genres") val genres: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("radioShows") val radioShows: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("radioEpisodes") val radioEpisodes: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("lyrics") val lyrics: List<AppleItem> = emptyList(),
)

/** Apple's chart page, as songs, albums and playlists. */
@kotlinx.serialization.Serializable
data class AppleChartsResponse(
    @kotlinx.serialization.SerialName("songs") val songs: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("albums") val albums: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("playlists") val playlists: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("musicVideos") val musicVideos: List<AppleItem> = emptyList(),
    @kotlinx.serialization.SerialName("chart") val chart: String = "most-played",
    @kotlinx.serialization.SerialName("genre") val genre: String = "",
)

/** Apple's role-by-role song credits. */
@kotlinx.serialization.Serializable
data class AppleCreditsResponse(
    @kotlinx.serialization.SerialName("songId") val songId: String = "",
    @kotlinx.serialization.SerialName("sections") val sections: List<AppleCreditSection> = emptyList(),
)

@kotlinx.serialization.Serializable
data class AppleCreditSection(
    @kotlinx.serialization.SerialName("kind") val kind: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("artists") val artists: List<AppleCreditArtist> = emptyList(),
)

@kotlinx.serialization.Serializable
data class AppleCreditArtist(
    @kotlinx.serialization.SerialName("name") val name: String = "",
    @kotlinx.serialization.SerialName("roles") val roles: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
)

/** Apple's own metadata and preview assets for one music video. */
@kotlinx.serialization.Serializable
data class AppleMusicVideo(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("artist") val artist: String = "",
    @kotlinx.serialization.SerialName("album") val album: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long = 0,
    @kotlinx.serialization.SerialName("releaseDate") val releaseDate: String? = null,
    @kotlinx.serialization.SerialName("genreNames") val genreNames: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("contentRating") val contentRating: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
    @kotlinx.serialization.SerialName("previewURL") val previewURL: String? = null,
    @kotlinx.serialization.SerialName("hlsURL") val hlsURL: String? = null,
    @kotlinx.serialization.SerialName("has4K") val has4K: Boolean = false,
    @kotlinx.serialization.SerialName("hasHDR") val hasHDR: Boolean = false,
)

/** Apple Music's full lyrics document for one song. */
@kotlinx.serialization.Serializable
data class AppleLyricsResponse(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("ttml") val ttml: String = "",
    @kotlinx.serialization.SerialName("wordSynced") val wordSynced: Boolean = false,
)

/** One Apple TV show, as the addon's episode browser reads it. */
@kotlinx.serialization.Serializable
data class AppleTvShow(    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("episodes") val episodes: List<AppleTvEpisode> = emptyList(),
)

/** One episode row under a show, with the id its playback session needs. */
@kotlinx.serialization.Serializable
data class AppleTvEpisode(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("type") val type: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("showTitle") val showTitle: String = "",
    @kotlinx.serialization.SerialName("seasonNumber") val seasonNumber: Int? = null,
    @kotlinx.serialization.SerialName("episodeNumber") val episodeNumber: Int? = null,
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long = 0,
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
)

/** One FairPlay key URI and its raw AES-128 key + content IV, both base64. */
@kotlinx.serialization.Serializable
data class AppleFairPlayKey(
    @kotlinx.serialization.SerialName("uri") val uri: String = "",
    @kotlinx.serialization.SerialName("key") val key: String = "",
    @kotlinx.serialization.SerialName("iv") val iv: String = "",
)

/**
 * The addon's playback descriptor for one Apple TV episode/movie or one full
 * Apple Music music video.
 *
 * [manifestURL] is the addon's proxied HLS playlist. [licenseURL] is where the
 * phone's Widevine CDM sends its challenge; the addon forwards it to Apple, so
 * no Apple token or content key ever reaches the app. Music videos can instead
 * ask for `drm=fairplay`: [keys] carries the raw keys, [licenseURL] is empty and
 * the phone decrypts Apple's cbcs segments itself.
 */
@kotlinx.serialization.Serializable
data class AppleTvPlayback(
    @kotlinx.serialization.SerialName("type") val type: String = "",
    @kotlinx.serialization.SerialName("drm") val drm: String = "",
    @kotlinx.serialization.SerialName("manifestURL") val manifestURL: String = "",
    @kotlinx.serialization.SerialName("licenseURL") val licenseURL: String = "",
    @kotlinx.serialization.SerialName("url") val url: String = "",
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long = 0,
    @kotlinx.serialization.SerialName("title") val title: String = "",
    /** The performing artist for a music video; empty for TV titles. */
    @kotlinx.serialization.SerialName("artist") val artist: String = "",
    @kotlinx.serialization.SerialName("showTitle") val showTitle: String = "",
    @kotlinx.serialization.SerialName("seasonNumber") val seasonNumber: Int? = null,
    @kotlinx.serialization.SerialName("episodeNumber") val episodeNumber: Int? = null,
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    /** The picture family playing: dv, hdr10, hevc or avc. */
    @kotlinx.serialization.SerialName("videoFormat") val videoFormat: String = "",
    /** The families this title has that the phone can play, best first. */
    @kotlinx.serialization.SerialName("videoFormats") val videoFormats: List<String> = emptyList(),
    /** FairPlay raw keys: only set when [drm] is "fairplay". */
    @kotlinx.serialization.SerialName("keys") val keys: List<AppleFairPlayKey> = emptyList(),
    /** FairPlay keys still on their way: fetched here (`?keys=later`), waited for by the first sample. */
    @kotlinx.serialization.SerialName("keysURL") val keysURL: String = "",
    /** The playlist at [manifestURL], brought along by the answer (FairPlay with keys later): not asked for again. */
    @kotlinx.serialization.SerialName("masterPlaylist") val masterPlaylist: String = "",
    /** Where to start: kept across a format switch. Never sent by the addon. */
    @kotlinx.serialization.Transient val startPositionMs: Long = 0L,
    /** Asked for smaller than the phone could show, for a slow line: 0 not at all, 1 up to 1080p, 2 up to 540p. */
    @kotlinx.serialization.Transient val light: Int = 0,
    /** Asked for no higher than this because the viewer chose a smaller picture; 0 for no limit. */
    @kotlinx.serialization.Transient val most: Int = 0,
    /** The sizes the player's menu showed before another list was asked for. */
    @kotlinx.serialization.Transient val sizes: List<String> = emptyList(),
) {
    /** Whether the app can hand this descriptor to a player. */
    val isPlayable: Boolean
        get() = manifestURL.isNotBlank() && when (drm) {
            "fairplay" -> keys.isNotEmpty() || keysURL.isNotBlank()
            "none" -> true
            else -> licenseURL.isNotBlank()
        }
}

@kotlinx.serialization.Serializable
data class AppleTvPlaybackResponse(
    @kotlinx.serialization.SerialName("playback") val playback: AppleTvPlayback = AppleTvPlayback(),
)

/** One Apple TV+ browse or search page, as tv.apple.com publishes it. */
@kotlinx.serialization.Serializable
data class AppleTvPlusPage(
    @kotlinx.serialization.SerialName("storefront") val storefront: String = "",
    /** The page's own title (a room's name, "All Apple Originals"). */
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("shelves") val shelves: List<AppleTvPlusShelf> = emptyList(),
    /** The titles Apple puts across the top of the page. */
    @kotlinx.serialization.SerialName("stage") val stage: AppleTvPlusShelf? = null,
)

/** One row of Apple TV+ titles, in Apple's own order. */
@kotlinx.serialization.Serializable
data class AppleTvPlusShelf(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("items") val items: List<AppleTvPlusItem> = emptyList(),
    /** "Browse All Apple Originals": the category rooms this shelf opens. */
    @kotlinx.serialization.SerialName("rooms") val rooms: List<AppleTvPlusRoom> = emptyList(),
    /** Set when Apple has more than this first page: the shelf gets "See All". */
    @kotlinx.serialization.SerialName("nextToken") val nextToken: String? = null,
    /** How Apple draws it: "chart", "lockup", "epicShowcase", "epicStageWithUpsell"… */
    @kotlinx.serialization.SerialName("display") val display: String = "",
    @kotlinx.serialization.SerialName("subtitle") val subtitle: String = "",
)

/** One Apple TV+ category room (Drama Series, Comedies, Kids & Family…). */
@kotlinx.serialization.Serializable
data class AppleTvPlusRoom(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("posterURL") val posterURL: String? = null,
)

/**
 * One Apple TV+ show or movie.
 *
 * [kind] is "show" or "movie"; [id] is the `umc.cmc.…` catalogue id the
 * existing show and playback routes consume.
 */
@kotlinx.serialization.Serializable
data class AppleTvPlusItem(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("kind") val kind: String = "",
    @kotlinx.serialization.SerialName("type") val type: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("subtitle") val subtitle: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("wideArtworkURL") val wideArtworkURL: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
    /**
     * How it can be watched here: "" or "play" (plays in the app) or
     * "upcoming" (announced, not yet streaming). Only titles the account can
     * actually play are listed; region-locked titles are not offered.
     */
    @kotlinx.serialization.SerialName("availability") val availability: String = "",
    /** "Coming 29 Jan 2027"… */
    @kotlinx.serialization.SerialName("note") val note: String = "",
    /** What Apple's own TV app shows of it (since 2026-12-30): the poster, the tall picture, its name as it is drawn. */
    @kotlinx.serialization.SerialName("posterURL") val posterURL: String? = null,
    @kotlinx.serialization.SerialName("heroURL") val heroURL: String? = null,
    @kotlinx.serialization.SerialName("heroWideURL") val heroWideURL: String? = null,
    @kotlinx.serialization.SerialName("logoURL") val logoURL: String? = null,
    @kotlinx.serialization.SerialName("logoWidth") val logoWidth: Int = 0,
    @kotlinx.serialization.SerialName("logoHeight") val logoHeight: Int = 0,
    @kotlinx.serialization.SerialName("genre") val genre: String = "",
    @kotlinx.serialization.SerialName("rating") val rating: String = "",
    @kotlinx.serialization.SerialName("badge") val badge: String = "",
    /** Apple's clip of half a minute that plays by itself behind the title, tall and wide. Not protected. */
    @kotlinx.serialization.SerialName("previewTallURL") val previewTallURL: String? = null,
    @kotlinx.serialization.SerialName("previewWideURL") val previewWideURL: String? = null,
) {
    val playable: Boolean get() = availability.isEmpty() || availability == "play"
}

/** One Apple Music social profile. */
@kotlinx.serialization.Serializable
data class AppleSocialProfile(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("handle") val handle: String = "",
    @kotlinx.serialization.SerialName("name") val name: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
    @kotlinx.serialization.SerialName("isOnboarded") val isOnboarded: Boolean = false,
    @kotlinx.serialization.SerialName("isPrivate") val isPrivate: Boolean = false,
    @kotlinx.serialization.SerialName("isVerified") val isVerified: Boolean = false,
    @kotlinx.serialization.SerialName("acceptedTerms") val acceptedTerms: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("collaborationAllowed") val collaborationAllowed: Boolean = false,
    @kotlinx.serialization.SerialName("canCollaborate") val canCollaborate: Boolean = false,
    /**
     * Signed read-only graph fields. Counts stay null when Apple did not
     * return a complete page, so the UI never turns a partial page into a
     * made-up total.
     */
    @kotlinx.serialization.SerialName("followerCount") val followerCount: Int? = null,
    @kotlinx.serialization.SerialName("followingCount") val followingCount: Int? = null,
    @kotlinx.serialization.SerialName("sharedPlaylistCount") val sharedPlaylistCount: Int? = null,
    @kotlinx.serialization.SerialName("followers") val followers: List<AppleSocialProfile> = emptyList(),
    @kotlinx.serialization.SerialName("following") val following: List<AppleSocialProfile> = emptyList(),
    @kotlinx.serialization.SerialName("sharedPlaylists") val sharedPlaylists: List<AppleSocialPlaylist> = emptyList(),
    @kotlinx.serialization.SerialName("followersNext") val followersNext: String? = null,
    @kotlinx.serialization.SerialName("followingNext") val followingNext: String? = null,
    @kotlinx.serialization.SerialName("sharedPlaylistsNext") val sharedPlaylistsNext: String? = null,
    @kotlinx.serialization.SerialName("followersAvailable") val followersAvailable: Boolean = false,
    @kotlinx.serialization.SerialName("followingAvailable") val followingAvailable: Boolean = false,
    @kotlinx.serialization.SerialName("sharedPlaylistsAvailable") val sharedPlaylistsAvailable: Boolean = false,
)

/** One shared Apple Music playlist on a social profile. */
@kotlinx.serialization.Serializable
data class AppleSocialPlaylist(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("type") val type: String = "playlist",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
    @kotlinx.serialization.SerialName("curatorName") val curatorName: String? = null,
    @kotlinx.serialization.SerialName("playlistType") val playlistType: String? = null,
    @kotlinx.serialization.SerialName("catalogId") val catalogId: String? = null,
)

@kotlinx.serialization.Serializable
data class AppleSocialProfileEnvelope(
    @kotlinx.serialization.SerialName("profile") val profile: AppleSocialProfile = AppleSocialProfile(),
    @kotlinx.serialization.SerialName("needsAppleFriends") val needsAppleFriends: Boolean = false,
)

@kotlinx.serialization.Serializable
data class AppleSocialSearchEnvelope(
    @kotlinx.serialization.SerialName("profiles") val profiles: List<AppleSocialProfile> = emptyList(),
)

/** Collaboration state of one Apple library playlist. */
@kotlinx.serialization.Serializable
data class AppleCollaborativePlaylist(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("canEdit") val canEdit: Boolean = false,
    @kotlinx.serialization.SerialName("canDelete") val canDelete: Boolean = false,
    @kotlinx.serialization.SerialName("hasCollaboration") val hasCollaboration: Boolean = false,
    @kotlinx.serialization.SerialName("isCollaborativeHost") val isCollaborativeHost: Boolean = false,
    @kotlinx.serialization.SerialName("isPublic") val isPublic: Boolean = false,
    @kotlinx.serialization.SerialName("approvalRequired") val approvalRequired: Boolean = false,
    /**
     * The link Apple hands out for joining, when its response carried one.
     *
     * Deliberately nullable rather than assembled from the playlist URL: an
     * invitation link is Apple's to mint, and a made-up one would open a
     * playlist nobody can join.
     */
    @kotlinx.serialization.SerialName("invitationURL") val invitationURL: String? = null,
    @kotlinx.serialization.SerialName("catalogId") val catalogId: String? = null,
    @kotlinx.serialization.SerialName("url") val url: String? = null,
)

@kotlinx.serialization.Serializable
data class ApplePlaylistCollaboration(
    @kotlinx.serialization.SerialName("playlist") val playlist: AppleCollaborativePlaylist = AppleCollaborativePlaylist(),
    @kotlinx.serialization.SerialName("profile") val profile: AppleSocialProfile = AppleSocialProfile(),
    @kotlinx.serialization.SerialName("needsAppleFriends") val needsAppleFriends: Boolean = false,
    @kotlinx.serialization.SerialName("canCollaborate") val canCollaborate: Boolean = false,
)

/** The addon's answer to a rating read. */
@kotlinx.serialization.Serializable
data class AppleRatingResponse(
    @kotlinx.serialization.SerialName("liked") val liked: Boolean = false,
    /** Null from an addon that does not know "Suggest less" yet. */
    @kotlinx.serialization.SerialName("disliked") val disliked: Boolean? = null,
)

/** The addon's answer to a write. */
@kotlinx.serialization.Serializable
data class AppleWriteResponse(
    @kotlinx.serialization.SerialName("ok") val ok: Boolean = false,
    /** The id of the playlist that was just created, when one was. */
    @kotlinx.serialization.SerialName("id") val id: String? = null,
    @kotlinx.serialization.SerialName("removed") val removed: Int = 0,
    @kotlinx.serialization.SerialName("added") val added: Int = 0,
    /** The songs Apple did not take into the playlist. */
    @kotlinx.serialization.SerialName("left") val left: List<String> = emptyList(),
    /** Those of the asked ones that are in the library. */
    @kotlinx.serialization.SerialName("there") val there: List<String> = emptyList(),
)

/** The addon's answer to saving or resetting an Auris playlist cover. */
@kotlinx.serialization.Serializable
data class ApplePlaylistCover(
    @kotlinx.serialization.SerialName("ok") val ok: Boolean = false,
    /** "auris" while Apple cloud artwork is unavailable for this account. */
    @kotlinx.serialization.SerialName("status") val status: String = "",
    @kotlinx.serialization.SerialName("url") val url: String = "",
    @kotlinx.serialization.SerialName("message") val message: String = "",
)

/** One genre tile on Apple's search page. */
@Serializable
data class AppleGenre(
    @SerialName("id") val id: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("artworkURL") val artworkURL: String? = null,
    /** "curator", "editorial", "playlist" or "replay". */
    @SerialName("kind") val kind: String = "curator",
    /** The Apple page an editorial or playlist tile opens. */
    @SerialName("url") val url: String? = null,
)

@Serializable
data class AppleSongResponse(
    @SerialName("song") val song: AppleItem? = null,
)

@Serializable
data class AppleGenreList(
    @SerialName("genres") val genres: List<AppleGenre> = emptyList(),
)

/** One catalogue row of the New page. */
@Serializable
data class AppleBrowseSection(
    @SerialName("title") val title: String = "",
    @SerialName("term") val term: String = "",
    @SerialName("types") val types: String = "playlists",
)

/** One row of the directory at the foot of the New page. */
@Serializable
data class AppleDirectoryEntry(
    @SerialName("label") val label: String = "",
    @SerialName("term") val term: String = "",
)

@Serializable
data class AppleBrowseSectionList(
    @SerialName("sections") val sections: List<AppleBrowseSection> = emptyList(),
    @SerialName("directory") val directory: List<AppleDirectoryEntry> = emptyList(),
)

/** One lockup of an editorial shelf: an album, playlist or station. */
@Serializable
data class AppleEditorialItem(
    @SerialName("id") val id: String = "",
    @SerialName("type") val type: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("artistName") val artistName: String = "",
    @SerialName("artworkURL") val artworkURL: String? = null,
    @SerialName("url") val url: String? = null,
    @SerialName("badge") val badge: String = "",
    @SerialName("description") val description: String = "",
    @SerialName("isLive") val isLive: Boolean = false,
    @SerialName("provider") val provider: String? = null,
    @SerialName("brandType") val brandType: String = "",
    @SerialName("heroArtworkURL") val heroArtworkURL: String? = null,
    @SerialName("heroWideArtworkURL") val heroWideArtworkURL: String? = null,
    @SerialName("heroKind") val heroKind: String = "",
    @SerialName("designTag") val designTag: String = "",
    @SerialName("footerTitle") val footerTitle: String = "",
    @SerialName("footerArtworkURL") val footerArtworkURL: String? = null,
    @SerialName("durationMs") val durationMs: Long = 0,
    @SerialName("airTimeStart") val airTimeStart: String? = null,
    @SerialName("airTimeEnd") val airTimeEnd: String? = null,
    /** A live station's current show, from its schedule (stations/{id}/events). */
    @SerialName("showTitle") val showTitle: String = "",
    /** The show after it, and when it starts. */
    @SerialName("nextShow") val nextShow: String = "",
    @SerialName("nextShowStart") val nextShowStart: String? = null,
    /** The picture and colour of the show that is on now. */
    @SerialName("showArtworkURL") val showArtworkURL: String? = null,
    @SerialName("showBackgroundColor") val showBackgroundColor: String? = null,
    @SerialName("logoURL") val logoURL: String? = null,
    @SerialName("isEpisode") val isEpisode: Boolean = false,
    /** The radio show this episode belongs to. */
    @SerialName("showName") val showName: String = "",
    /** A song Apple also holds in Dolby Atmos. */
    @SerialName("atmos") val atmos: Boolean = false,
    /** Apple's content rating, `explicit` or `clean`, for the card's E. */
    @SerialName("contentRating") val contentRating: String? = null,
    @SerialName("explicit") val explicit: Boolean? = null,
    @SerialName("motionArtworkURL") val motionArtworkURL: String? = null,
    @SerialName("motionTallURL") val motionTallURL: String? = null,
    @SerialName("motionPreviewURL") val motionPreviewURL: String? = null,
    @SerialName("motionTallPreviewURL") val motionTallPreviewURL: String? = null,
    @SerialName("motionInLists") val motionInLists: Boolean = false,
    /** Apple's wash for the page this card opens, so it opens on it. */
    @SerialName("pageBackgroundColor") val pageBackgroundColor: String? = null,
    /** The album a song comes from. */
    @SerialName("albumName") val albumName: String = "",
    @SerialName("releaseDate") val releaseDate: String? = null,
    @SerialName("trackCount") val trackCount: Int? = null,
    /** False for a song of another country that the Apple account's own country does not have. */
    @SerialName("playable") val playable: Boolean = true,
)

@Serializable
data class AppleDestination(
    @SerialName("kind") val kind: String = "",
    @SerialName("id") val id: String = "",
    @SerialName("popId") val popId: String = "",
    @SerialName("geo") val geo: String = "",
    @SerialName("route") val route: String = "",
)

@Serializable
data class AppleEditorialLink(
    @SerialName("label") val label: String = "",
    @SerialName("url") val url: String = "",
    @SerialName("target") val target: String = "",
    @SerialName("destination") val destination: AppleDestination? = null,
)

/** One ordered editorial element; older servers populate only title/items. */
@Serializable
data class AppleEditorialShelf(
    @SerialName("id") val id: String = "",
    @SerialName("kind") val kind: String = "",
    @SerialName("displayStyle") val displayStyle: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("resourceTypes") val resourceTypes: List<String> = emptyList(),
    @SerialName("items") val items: List<AppleEditorialItem> = emptyList(),
    @SerialName("links") val links: List<AppleEditorialLink> = emptyList(),
    @SerialName("itemIds") val itemIds: List<String> = emptyList(),
    @SerialName("destination") val destination: AppleDestination? = null,
)

/** A page Apple publishes — New or Radio — as the shelves it is made of. */
@Serializable
data class AppleEditorialPage(
    @SerialName("page") val page: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("destination") val destination: AppleDestination? = null,
    @SerialName("updatedAt") val updatedAt: String = "",
    /** Room/grouping editorial blurb, when the addon publishes one. */
    @SerialName("description") val description: String = "",
    /** Full-bleed editorial hero artwork, when the addon publishes one. */
    @SerialName("heroArtworkURL") val heroArtworkURL: String? = null,
    @SerialName("heroIsEditorial") val heroIsEditorial: Boolean = false,
    @SerialName("heroes") val heroes: List<AppleEditorialItem> = emptyList(),
    @SerialName("elements") val elements: List<AppleEditorialShelf> = emptyList(),
    @SerialName("shelves") val shelves: List<AppleEditorialShelf> = emptyList(),
    @SerialName("locationRequired") val locationRequired: Boolean = false,
    @SerialName("geoHashLocation") val geoHashLocation: String? = null,
    @SerialName("concertHub") val concertHub: AppleConcertHubWire? = null,
    /** A curator page's own header: banner, round logo, name and note. */
    @SerialName("header") val header: AppleCuratorHeader? = null,
)

@Serializable
data class AppleCuratorHeader(
    @SerialName("name") val name: String = "",
    @SerialName("description") val description: String = "",
    @SerialName("heroArtworkURL") val heroArtworkURL: String? = null,
    @SerialName("logoURL") val logoURL: String? = null,
    @SerialName("logoBackgroundColor") val logoBackgroundColor: String? = null,
)

@Serializable
data class AppleConcertHubWire(
    @SerialName("order") val order: List<String> = emptyList(),
    @SerialName("containers") val containers: List<AppleConcertContainerWire> = emptyList(),
)

@Serializable
data class AppleConcertContainerWire(
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("href") val href: String? = null,
    @SerialName("data") val data: List<AppleConcertEventWire> = emptyList(),
)

@Serializable
data class AppleConcertEventWire(
    @SerialName("id") val id: String = "",
    @SerialName("attributes") val attributes: Attributes = Attributes(),
    @SerialName("relationships") val relationships: Relationships = Relationships(),
) {
    @Serializable
    data class Attributes(
        @SerialName("name") val name: String = "",
        @SerialName("startISODateTime") val startIso: String = "",
        @SerialName("endISODateTime") val endIso: String = "",
        @SerialName("timezone") val timezone: String = "",
        @SerialName("tickets") val tickets: List<AppleConcertTicket> = emptyList(),
    )

    @Serializable
    data class Relationships(
        @SerialName("artists") val artists: Related = Related(),
        @SerialName("venues") val venues: Related = Related(),
    )

    @Serializable
    data class Related(
        @SerialName("data") val data: List<RelatedItem> = emptyList(),
    )

    @Serializable
    data class RelatedItem(
        @SerialName("attributes") val attributes: RelatedAttributes = RelatedAttributes(),
    )

    @Serializable
    data class RelatedAttributes(
        @SerialName("name") val name: String = "",
        @SerialName("artwork") val artwork: Artwork? = null,
        /** A picture, or a list of them inside one another: Apple sends both. See [heroUrl]. */
        @SerialName("hero") val hero: kotlinx.serialization.json.JsonElement? = null,
        @SerialName("structuredAddress") val structuredAddress: kotlinx.serialization.json.JsonElement? = null,
    ) {
        val heroUrl: String? get() = hero?.let(::firstUrl)

        private fun firstUrl(of: kotlinx.serialization.json.JsonElement): String? = when (of) {
            is kotlinx.serialization.json.JsonObject ->
                (of["url"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.startsWith("http") }
                    ?: of.values.firstNotNullOfOrNull(::firstUrl)
            is kotlinx.serialization.json.JsonArray -> of.firstNotNullOfOrNull(::firstUrl)
            else -> null
        }
    }

    @Serializable
    data class Artwork(
        @SerialName("url") val url: String = "",
    )
}

@Serializable
data class AppleConcertTicket(
    @SerialName("vendor") val vendor: String = "",
    @SerialName("url") val url: String = "",
)

/** Rows of one kind, as a catalogue route answers them. */
@Serializable
data class AppleItemList(
    @SerialName("items") val items: List<AppleItem> = emptyList(),
)

/** An Apple TV film's page, as tv.apple.com shows it under the title. */
@kotlinx.serialization.Serializable
data class AppleTvMovieDetail(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("genres") val genres: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("year") val year: String = "",
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long = 0,
    /** The local rating's label ("A", "PG-13"…). */
    @kotlinx.serialization.SerialName("rating") val rating: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("people") val people: List<AppleTvPerson> = emptyList(),
    @kotlinx.serialization.SerialName("related") val related: List<AppleTvPlusItem> = emptyList(),
    /** "New Episode Every Wednesday". */
    @kotlinx.serialization.SerialName("caption") val caption: String = "",
    /** "4K", "Dolby Vision", "Dolby Atmos", "CC"… as Apple marks the title. */
    @kotlinx.serialization.SerialName("badges") val badges: List<String> = emptyList(),
    /** Trailers and bonus clips, a row each. */
    @kotlinx.serialization.SerialName("extras") val extras: List<AppleTvExtraRow> = emptyList(),
    /** Directors, region, languages. */
    @kotlinx.serialization.SerialName("info") val info: List<AppleTvInfo> = emptyList(),
    /** "Explore the Collection on Apple TV". */
    @kotlinx.serialization.SerialName("collections") val collections: List<AppleTvCollection> = emptyList(),
    @kotlinx.serialization.SerialName("posterURL") val posterURL: String? = null,
    @kotlinx.serialization.SerialName("heroURL") val heroURL: String? = null,
    @kotlinx.serialization.SerialName("heroWideURL") val heroWideURL: String? = null,
    @kotlinx.serialization.SerialName("logoURL") val logoURL: String? = null,
    @kotlinx.serialization.SerialName("logoWidth") val logoWidth: Int = 0,
    @kotlinx.serialization.SerialName("logoHeight") val logoHeight: Int = 0,
    /** Apple's clip of half a minute that plays by itself behind the title, tall and wide. Not protected. */
    @kotlinx.serialization.SerialName("previewTallURL") val previewTallURL: String? = null,
    @kotlinx.serialization.SerialName("previewWideURL") val previewWideURL: String? = null,
)

/** A room of Apple TV a title belongs to, by the room's [id]. */
@kotlinx.serialization.Serializable
data class AppleTvCollection(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("label") val label: String = "",
    @kotlinx.serialization.SerialName("tagline") val tagline: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
)

/** An actor's or director's page: who they are and the titles they are in. */
@kotlinx.serialization.Serializable
data class AppleTvPersonPage(
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("description") val description: String = "",
    @kotlinx.serialization.SerialName("born") val born: String = "",
    @kotlinx.serialization.SerialName("died") val died: String = "",
    @kotlinx.serialization.SerialName("birthplace") val birthplace: String = "",
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
    @kotlinx.serialization.SerialName("shelves") val shelves: List<AppleTvPlusShelf> = emptyList(),
)

@kotlinx.serialization.Serializable
data class AppleTvExtraRow(
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("items") val items: List<AppleTvExtra> = emptyList(),
)

/** One trailer or bonus clip; [id] plays as a film's does. */
@kotlinx.serialization.Serializable
data class AppleTvExtra(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("title") val title: String = "",
    @kotlinx.serialization.SerialName("durationMs") val durationMs: Long = 0,
    @kotlinx.serialization.SerialName("artworkURL") val artworkURL: String? = null,
)

@kotlinx.serialization.Serializable
data class AppleTvInfo(
    @kotlinx.serialization.SerialName("label") val label: String = "",
    @kotlinx.serialization.SerialName("text") val text: String = "",
)

/** One of a film's cast and crew. */
@kotlinx.serialization.Serializable
data class AppleTvPerson(
    @kotlinx.serialization.SerialName("id") val id: String = "",
    @kotlinx.serialization.SerialName("name") val name: String = "",
    /** The character played, or the job ("Director"). */
    @kotlinx.serialization.SerialName("role") val role: String = "",
    @kotlinx.serialization.SerialName("imageURL") val imageURL: String? = null,
)
