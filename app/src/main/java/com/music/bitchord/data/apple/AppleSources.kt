package com.music.bitchord.data.apple

import com.music.bitchord.data.model.AppleEditorialElement
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.EditorialHero
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.RadioStation
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.addon.AddonManifest
import kotlinx.serialization.json.contentOrNull
import java.time.Instant

internal data class AppleEditorialDetails(
    val heroes: List<EditorialHero>,
    val shelves: List<HomeShelf>,
    val header: AppleCuratorHeader? = null,
    /** The page's own title (an apple-curator's short name), when Apple gives one. */
    val title: String = "",
)

internal data class AppleBrowseContent(
    val shelves: List<HomeShelf>,
    val elements: List<AppleEditorialElement>,
)

internal data class AppleHomeContent(
    val shelves: List<HomeShelf>,
    val elements: List<AppleEditorialElement>,
)

internal data class AppleDestinationContent(
    val title: String,
    val elements: List<AppleEditorialElement>,
    val concertHub: com.music.bitchord.data.model.AppleConcertHub?,
    /** Editorial blurb for the page header, when Apple/the addon publishes one. */
    val description: String = "",
    val heroArtworkUrl: String? = null,
    val heroIsEditorial: Boolean = false,
)

internal data class AppleShelfPage(
    val items: List<ShelfItem>,
    val nextOffset: Int?,
)

internal data class AppleSongPage(
    val items: List<Song>,
    val nextOffset: Int?,
)

/**
 * The Apple Music catalogue, as the app's own rows.
 *
 * [AppleCatalogue] speaks the addon's wire; this speaks the app's. A song
 * read from Apple becomes a [Song] whose id is packed for the addon that
 * holds the account, so pressing play asks that addon for the audio by the
 * very catalogue id it published — no search, no guessing.
 *
 * The rows carry Apple's own metadata whatever serves the audio later. That
 * is what the *source* axis means: Apple's spelling of a song, Apple's
 * cover, Apple's catalogue id. Where the bytes come from is a separate
 * question, and [SourceResolver] asks it separately.
 */
internal object AppleSources {

    /** A library playlist, opened as a page of its own. */
    const val PAGE_PREFIX = "apple:page:"
    /**
     * A playlist of Apple's catalogue, as opposed to one of the listener's.
     *
     * The two are read from different routes — the catalogue's by id, the
     * library's through the library — and an id from one is not an id in the
     * other. They were once the same prefix, which opened a catalogue
     * playlist as a library one and found nothing.
     */
    const val CPAGE_PREFIX = "apple:cpage:"

    /** An album, opened as a page of its own. */
    const val ALBUM_PREFIX = "apple:album:"

    /** An artist, opened as a page of its own. */
    const val ARTIST_PREFIX = "apple:artist:"

    /** A radio station, opened as a page of its own. */
    const val STATION_PREFIX = "apple:station:"

    /** An Apple editorial curator, including the genre tiles on Search. */
    const val GENRE_PREFIX = "apple:genre:"

    /** An ordinary curator and the complete playlist catalogue it publishes. */
    const val CURATOR_PREFIX = "apple:curator:"

    /** A music video, played from Apple's own preview asset. */
    const val MUSIC_VIDEO_PREFIX = "apple:mv:"

    /** An Apple TV show, opened as its episode list. */
    const val TV_SHOW_PREFIX = "apple:tvshow:"

    /** An Apple TV movie, played straight from its catalogue id. */
    const val TV_MOVIE_PREFIX = "apple:movie:"

    /** An Apple Music artist-uploaded Video Extra. */
    const val VIDEO_EXTRA_PREFIX = "apple:videoextra:"

    /** An Apple Music editorial multi-room, the page behind Search Categories. */
    const val MULTIROOM_PREFIX = "apple:multiroom:"

    /** Home's Replay card; it opens this app's own Replay page. */
    const val REPLAY_URL = "https://replay.music.apple.com/"


    /**
     * An album in the listener's own library.
     *
     * A library album is not a catalogue album: it is the listener's own
     * copy, and Apple knows it by a library id rather than a catalogue one.
     * It gets its own prefix so the two are never confused — opening a
     * library album has to ask the library, not the catalogue.
     */
    const val LIB_ALBUM_PREFIX = "apple:libalbum:"

    /**
     * The installed Apple Music manifest, as the two things the app needs
     * from it: where to ask, and which source its ids belong to.
     */
    data class Handle(
        /** The addon's own id in the source registry. */
        val configId: String,
        /** Where the addon lives. */
        val baseUrl: String,
        /** What the manifest says it publishes. */
        val manifest: AddonManifest,
    )

    /** The installed Apple Music manifest, or null when there is none. */
    suspend fun handle(): Handle? {
        val baseUrl = AppleManifestLocator.baseUrl() ?: return null
        val config = SourceRegistry.configs.value.firstOrNull { it.baseUrl == baseUrl } ?: return null
        val manifest = AppleManifestLocator.manifest()?.second ?: return null
        return Handle(configId = config.id, baseUrl = baseUrl, manifest = manifest)
    }

    /**
     * Apple's home, as the shelves this app draws.
     *
     * Apple's own order is kept. It is the order Apple's app draws, and the
     * order it draws it in is a large part of what it looks like.
     */
    suspend fun homeContent(handle: Handle, refresh: Boolean = false): Result<AppleHomeContent> =
        AppleCatalogue.home(handle.baseUrl, refresh = refresh).map { home ->
            val shelves = home.shelves.mapNotNull { shelf ->
                val items = shelf.items.explicitFirst().mapNotNull { item -> item.shelfItem(handle.configId) }
                if (items.isEmpty()) null
                else HomeShelf(
                    title = shelf.title,
                    subtitle = shelf.subtitle,
                    items = items,
                    layout = shelf.layout,
                    hasSeeAll = shelf.hasSeeAll,
                    roomId = shelf.roomId,
                )
            }
            AppleHomeContent(shelves = shelves, elements = home.countryElements(handle))
        }

    private fun AppleHome.countryElements(handle: Handle): List<AppleEditorialElement> =
        if (elements.isEmpty()) emptyList()
        else AppleEditorialPage(page = page, heroes = heroes, elements = elements).orderedElements(handle)

    /** The layout of a chosen country's Home as last read: without it a start drew plain rows first and Apple's page after. */
    suspend fun keptHomeElements(): List<AppleEditorialElement> {
        // Not [handle]: that asks the addon for its manifest first, and the first frame waited a second for it.
        val config = SourceRegistry.configs.value
            .firstOrNull { it.enabled && AppleManifestLocator.isOwnHost(it.baseUrl) } ?: return emptyList()
        return AppleCatalogue.keptCountryHome(config.baseUrl)
            ?.countryElements(Handle(config.id, config.baseUrl, AddonManifest())).orEmpty()
    }

    suspend fun home(handle: Handle, refresh: Boolean = false): Result<List<HomeShelf>> =
        homeContent(handle, refresh).map { it.shelves }

    /**
     * One library collection — playlists, albums or songs — as rows.
     */
    suspend fun library(
        handle: Handle,
        collection: String,
        offset: Int = 0,
        limit: Int = 50,
    ): Result<List<AppleItem>> =
        AppleCatalogue.library(handle.baseUrl, collection, offset, limit).map { it.tracks }

    /**
     * Every row of one library collection.
     *
     * A purchased TV/movie library can be larger than the service's 100-row
     * page; the category pages are complete lists, so they walk every page
     * rather than stopping at the first one.
     */
    suspend fun libraryAll(
        handle: Handle,
        collection: String,
        pageSize: Int = 100,
    ): Result<List<AppleItem>> =
        AppleCatalogue.libraryAll(handle.baseUrl, collection, pageSize)

    /**
     * The tracks of one library collection.
     */
    suspend fun libraryTracks(
        handle: Handle,
        collection: String,
        collectionId: String,
        onFirst: (List<AppleItem>) -> Unit = {},
    ): Result<List<AppleItem>> =
        AppleCatalogue.libraryTracksAll(handle.baseUrl, collection, collectionId, onFirst = onFirst)

    /** The songs behind a page of ours: an album, a playlist, an artist or a station. */
    suspend fun songsOf(handle: Handle, browseId: String): Result<List<Song>> {
        val id = browseId.substringAfterLast(':')
        return when {
            browseId.startsWith(STATION_PREFIX) -> stationTracks(handle, id)
            browseId.startsWith(LIB_ALBUM_PREFIX) -> libraryTracks(handle, "albums", id)
            // "p." is the library's own playlist, everything else is in the catalogue.
            id.startsWith("p.") -> libraryTracks(handle, "playlists", id)
            browseId.startsWith(ALBUM_PREFIX) -> catalogTracks(handle, "albums", id)
            browseId.startsWith(ARTIST_PREFIX) -> catalogTracks(handle, "artists", id)
            else -> catalogTracks(handle, "playlists", id)
        }.map { rows -> rows.map { it.song(handle.configId) } }
    }

    /**
     * Apple's album, playlist or artist page, as rows.
     */
    suspend fun catalogTracks(
        handle: Handle,
        kind: String,
        id: String,
    ): Result<List<AppleItem>> =
        AppleCatalogue.catalogTracks(handle.baseUrl, kind, id)

    /** One Apple page with its metadata and related shelves. */
    suspend fun catalogDetail(
        handle: Handle,
        kind: String,
        id: String,
        refresh: Boolean = false,
    ): Result<com.music.bitchord.data.apple.AppleRecommendationResponse> =
        AppleCatalogue.catalogDetail(handle.baseUrl, kind, id, refresh)

    /** Apple's charts, as the rows the Top Charts page draws. */
    suspend fun charts(
        handle: Handle,
        genre: String = "",
        types: String = "songs,albums,playlists",
        limit: Int = 25,
        refresh: Boolean = false,
    ): Result<AppleChartsResponse> =
        AppleCatalogue.charts(handle.baseUrl, types, genre, limit = limit, refresh = refresh)
            .map { it.explicitFirst() }

    /** [charts] as they were last read, for a first frame. */
    suspend fun keptCharts(handle: Handle, genre: String, limit: Int): AppleChartsResponse? =
        AppleCatalogue.keptCharts(handle.baseUrl, genre = genre, limit = limit)?.explicitFirst()

    /** Apple's role-by-role credits for one recording. */
    suspend fun credits(handle: Handle, songId: String): Result<AppleCreditsResponse> =
        AppleCatalogue.credits(handle.baseUrl, songId)

    /** Apple's metadata and preview assets for one music video. */
    suspend fun musicVideo(handle: Handle, videoId: String): Result<AppleMusicVideo> =
        AppleCatalogue.musicVideo(handle.baseUrl, videoId)

    /** The signed-in account's Apple Music social profile. */
    suspend fun socialProfile(handle: Handle): Result<AppleSocialProfileEnvelope> =
        AppleCatalogue.socialProfile(handle.baseUrl)

    /** Apple Music profile search. */
    suspend fun socialSearch(
        handle: Handle,
        query: String,
        limit: Int = 25,
    ): Result<AppleSocialSearchEnvelope> =
        AppleCatalogue.socialSearch(handle.baseUrl, query, limit)

    /** One public Apple Music profile by handle or `sp.` id. */
    suspend fun socialPublicProfile(
        handle: Handle,
        identifier: String,
    ): Result<AppleSocialProfile> =
        AppleCatalogue.socialPublicProfile(handle.baseUrl, identifier)

    /** Collaboration state of one Apple library playlist. */
    suspend fun playlistCollaboration(
        handle: Handle,
        playlistId: String,
    ): Result<ApplePlaylistCollaboration> =
        AppleCatalogue.playlistCollaboration(handle.baseUrl, playlistId)

    /** Enable collaboration on one Apple library playlist. */
    suspend fun enableCollaboration(
        handle: Handle,
        playlistId: String,
        openInvitation: Boolean,
    ): Result<ApplePlaylistCollaboration> =
        AppleCatalogue.enableCollaboration(handle.baseUrl, playlistId, openInvitation)

    /** Full Apple Music lyrics for one catalogue song. */
    suspend fun lyrics(handle: Handle, songId: String): Result<AppleLyricsResponse> =
        AppleCatalogue.lyrics(handle.baseUrl, songId)

    /** One Apple TV show and the episodes this account can play. */
    suspend fun tvShow(handle: Handle, showId: String): Result<AppleTvShow> =
        AppleCatalogue.tvShow(handle.baseUrl, showId)

    /**
     * Apple TV+'s home: the whole channel from Apple's catalogue API (shelves
     * with "See All", the category rooms), or the rendered page's first
     * screen on an addon without that route.
     */
    suspend fun tvPlusHome(handle: Handle): Result<AppleTvPlusPage> =
        AppleCatalogue.tvPlusBrowse(handle.baseUrl).takeIf { it.isSuccess }
            ?: AppleCatalogue.tvPlusHome(handle.baseUrl)

    /** Every film, series and documentary: Apple TV+ and Apple Music's films. */
    suspend fun tvCatalogueSearch(handle: Handle, query: String): Result<AppleTvPlusPage> =
        AppleCatalogue.tvCatalogueSearch(handle.baseUrl, query)

    /** Apple TV+ search, in Apple's own shelf order. */
    suspend fun tvPlusSearch(handle: Handle, query: String): Result<AppleTvPlusPage> =
        AppleCatalogue.tvPlusSearch(handle.baseUrl, query)

    /** A playable Apple TV episode or movie, as the addon's HLS descriptor. */
    suspend fun tvPlayback(
        handle: Handle,
        kind: String,
        contentId: String,
        maxHeight: Int = 540,
        caps: String = "",
        format: String? = null,
        drm: String? = null,
        wvHeight: Int? = null,
    ): Result<AppleTvPlayback> =
        AppleCatalogue.tvPlayback(handle.baseUrl, kind, contentId, maxHeight, caps, format, drm, wvHeight)

    /** Rename a library playlist and replace its description. */
    suspend fun updatePlaylist(
        handle: Handle,
        playlistId: String,
        name: String,
        description: String? = null,
    ): Result<Unit> =
        AppleCatalogue.updatePlaylist(handle.baseUrl, playlistId, name, description).map { Unit }

    /** Rewrite a library playlist in a new track order, returning its new id. */
    suspend fun reorderPlaylist(
        handle: Handle,
        playlistId: String,
        order: List<String>,
    ): Result<String?> =
        AppleCatalogue.reorderPlaylist(handle.baseUrl, playlistId, order)
            .map { response -> response.id }

    /** Save an Auris-only cover for an Apple library playlist. */
    suspend fun setPlaylistCover(
        handle: Handle,
        playlistId: String,
        imageBytes: ByteArray,
        contentType: String,
    ): Result<ApplePlaylistCover> =
        AppleCatalogue.setPlaylistCover(
            handle.baseUrl,
            playlistId,
            imageBytes,
            contentType,
        )

    /** Reset an Auris-only cover to Apple's own artwork. */
    suspend fun resetPlaylistCover(
        handle: Handle,
        playlistId: String,
    ): Result<ApplePlaylistCover> =
        AppleCatalogue.resetPlaylistCover(handle.baseUrl, playlistId)

    /** Remove recordings from one Apple library playlist. */
    suspend fun removeFromPlaylist(
        handle: Handle,
        playlistId: String,
        songIds: List<String>,
    ): Result<AppleWriteResponse> =
        AppleCatalogue.removeFromPlaylist(handle.baseUrl, playlistId, songIds)

    /** Add or remove one catalogue item from the listener's Apple library. */
    suspend fun setLibrary(
        handle: Handle,
        kind: String,
        id: String,
        add: Boolean,
    ): Result<Unit> =
        AppleCatalogue.setLibrary(handle.baseUrl, kind, id, add).map { Unit }

    /**
     * Apple's own search, as this app's rows.
     *
     * Apple's songs are playable rows: the id published is the id the
     * addon streams. Apple's albums, playlists and artists are pages.
     */
    suspend fun search(
        handle: Handle,
        query: String,
        types: String = "songs,albums,playlists,artists",
        limit: Int = 25,
        offset: Int = 0,
    ): Result<List<SearchResult>> = searchPage(handle, query, types, limit, offset).map { it.rows }

    /** One search: its rows in Apple's ranking, and Apple's mixed Top Results. */
    class SearchPage(
        val rows: List<SearchResult>,
        val top: List<SearchResult>,
        /**
         * The result kinds that came back with something in them. Apple's
         * own app offers a tab only for these; a tab that can only answer
         * "nothing" is not offered.
         */
        val kinds: Set<com.music.bitchord.data.model.SearchFilter> = emptySet(),
        /** Apple's order of the sections for this query ("stations", "songs", …). */
        val order: List<String> = emptyList(),
        /** The mended query these rows answer, when the typed one was misspelt. */
        val corrected: String? = null,
    )

    suspend fun searchPage(
        handle: Handle,
        query: String,
        types: String = "songs,albums,playlists,artists",
        limit: Int = 25,
        offset: Int = 0,
        refresh: Boolean = false,
        mend: Boolean = false,
        live: Boolean = false,
    ): Result<SearchPage> =
        AppleCatalogue.search(handle.baseUrl, query, types, limit, offset, refresh, mend, live).map { it.explicitFirst() }.map { response ->
            val requested = types.split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .toSet()
            // Each kind's rows, keyed by the response's bucket name.
            val buckets = linkedMapOf<String, () -> List<SearchResult>>(
                "tracks" to {
                    if ("songs" !in requested) emptyList()
                    else response.tracks.map { item -> SearchResult.Track(item.song(handle.configId)) }
                },
                "albums" to {
                    if ("albums" !in requested) emptyList()
                    else response.albums.map { item -> SearchResult.Browse(item.browseItem()) }
                },
                "playlists" to {
                    if ("playlists" !in requested) emptyList()
                    else response.playlists.map { item -> SearchResult.Browse(item.browseItem()) }
                },
                "artists" to {
                    if ("artists" !in requested) emptyList()
                    else response.artists.map { item -> SearchResult.Browse(item.browseItem()) }
                },
                "musicVideos" to {
                    if ("music-videos" !in requested || !PlanGate.video) emptyList()
                    else response.musicVideos.map { item -> SearchResult.Browse(item.browseItem()) }
                },
                "stations" to {
                    if ("stations" !in requested) emptyList()
                    else response.stations.map { station ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = AppleSources.STATION_PREFIX + station.id,
                                title = station.name.ifBlank { station.title.orEmpty() },
                                // Apple's own rows say "Station"; a broadcaster's
                                // live one says who airs it.
                                subtitle = when {
                                    station.isLive == true -> listOfNotNull(
                                        "Live",
                                        station.provider?.takeIf {
                                            it.isNotBlank() && !it.equals(station.title, true)
                                        },
                                    ).joinToString(" · ")
                                    else -> "Station"
                                },
                                thumbnailUrl = station.artworkURL,
                                type = BrowseType.OTHER,
                            ),
                        )
                    }
                },
                "curators" to {
                    if ("curators" !in requested) emptyList()
                    else response.curators.map { item ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = AppleSources.CURATOR_PREFIX + item.id,
                                title = item.title,
                                subtitle = item.artist,
                                thumbnailUrl = item.artworkURL,
                                type = BrowseType.OTHER,
                            ),
                        )
                    }
                },
                "videoExtras" to {
                    if ("video-extras" !in requested || !PlanGate.video) emptyList()
                    else response.videoExtras.map { item -> SearchResult.Browse(item.browseItem()) }
                },
                "categories" to {
                    if ("categories" !in requested) emptyList()
                    else response.categories.map { item -> SearchResult.Browse(item.browseItem()) }
                },
            )
            val kindOf = mapOf(
                "tracks" to com.music.bitchord.data.model.SearchFilter.SONGS,
                "albums" to com.music.bitchord.data.model.SearchFilter.ALBUMS,
                "playlists" to com.music.bitchord.data.model.SearchFilter.PLAYLISTS,
                "artists" to com.music.bitchord.data.model.SearchFilter.ARTISTS,
                "musicVideos" to com.music.bitchord.data.model.SearchFilter.MUSIC_VIDEOS,
                "stations" to com.music.bitchord.data.model.SearchFilter.STATIONS,
                "curators" to com.music.bitchord.data.model.SearchFilter.CURATORS,
                "videoExtras" to com.music.bitchord.data.model.SearchFilter.VIDEO_EXTRAS,
                "categories" to com.music.bitchord.data.model.SearchFilter.CATEGORIES,
            )
            val kinds = mutableSetOf<com.music.bitchord.data.model.SearchFilter>()
            val rows = buildList {
                buckets.forEach { (bucket, kind) ->
                    val found = kind()
                    if (found.isNotEmpty()) kindOf[bucket]?.let(kinds::add)
                    addAll(found)
                }
            }
            // A Top Results row is a song (no type, or "song") or a
            // page-opening row; stations need their own prefix.
            val top = response.topResults.mapNotNull { item -> topRow(item, handle) }
            SearchPage(rows, top, kinds, response.sectionOrder, response.correctedQuery?.takeIf { it.isNotBlank() })
        }

    /**
     * Apple's predicted searches and Top Results for what has been typed so
     * far, from its typing suggestions: on screen in about 0.3 s while the
     * full search follows.
     */
    suspend fun typing(handle: Handle, query: String): Result<Typing> {
        val key = handle.baseUrl + " " + query.lowercase()
        typed.of(key)?.let { return Result.success(it) }
        return AppleCatalogue.suggest(handle.baseUrl, query).map { response ->
            Typing(
                // For words Apple does not know it only sends back what was
                // typed: no prediction.
                predictions = response.terms.take(TYPING_PREDICTIONS)
                    .takeUnless { it.size == 1 && it.single().equals(query, ignoreCase = true) }
                    .orEmpty(),
                top = response.topResults.explicitFirst().mapNotNull { item -> topRow(item, handle) },
            )
        }.onSuccess { if (it.predictions.isNotEmpty() || it.top.isNotEmpty()) typed.keep(key, it) }
    }

    /** What the last words brought: a letter taken back, or typed again, shows its list at once. */
    private val typed = Lately<Typing>(most = 80, forMs = 10 * 60_000L)

    /** See [typing]. */
    data class Typing(val predictions: List<String>, val top: List<SearchResult>)

    /** As many predicted searches as Apple's own app shows. */
    private const val TYPING_PREDICTIONS = 3

    /** One Top Results row: a song plays; anything else opens its page. */
    private fun topRow(item: AppleItem, handle: Handle): SearchResult? =
                if (PlanGate.hides(item.type)) null else when (item.type) {
                    "song", "" -> SearchResult.Track(item.song(handle.configId))
                    "station" -> SearchResult.Browse(
                        BrowseItem(
                            browseId = AppleSources.STATION_PREFIX + item.id,
                            title = item.title,
                            subtitle = "Station",
                            thumbnailUrl = item.artworkURL,
                            type = BrowseType.OTHER,
                        ),
                    )
                    "curator" -> SearchResult.Browse(
                        BrowseItem(
                            browseId = AppleSources.CURATOR_PREFIX + item.id,
                            title = item.title,
                            subtitle = item.artist,
                            thumbnailUrl = item.artworkURL,
                            type = BrowseType.OTHER,
                        ),
                    )
                    else -> SearchResult.Browse(item.browseItem())
                }

    /**
     * Apple's stations: the listener's own, and the ones Apple builds.
     */
    suspend fun stations(handle: Handle): Result<List<AppleStation>> =
        AppleCatalogue.stations(handle.baseUrl)

    /** Apple's live stations — continuous streams rather than song queues. */
    suspend fun liveStations(handle: Handle, refresh: Boolean = false): Result<List<AppleStation>> =
        AppleCatalogue.liveStations(handle.baseUrl, refresh = refresh)

    /** Apple's station search. */
    suspend fun searchStations(
        handle: Handle,
        query: String,
    ): Result<List<AppleStation>> =
        AppleCatalogue.searchStations(handle.baseUrl, query)

    /** The tracks of one station — what plays after the seed. */
    suspend fun stationTracks(
        handle: Handle,
        stationId: String,
        /** See [AppleCatalogue.stationTracks]. */
        part: String? = null,
    ): Result<List<AppleItem>> =
        AppleCatalogue.stationTracks(handle.baseUrl, stationId, part)

    /**
     * Apple's Radio page, as the sections of rows it draws.
     *
     * A station plays from here; a playlist opens as a page of its own, the
     * way it does in Apple's own app.
     */
    suspend fun radioShelves(handle: Handle): Result<List<com.music.bitchord.data.model.AppleRadioShelf>> =
        AppleCatalogue.radioSections(handle.baseUrl).map { shelves ->
            shelves.map { shelf ->
                com.music.bitchord.data.model.AppleRadioShelf(
                    title = shelf.title,
                    items = shelf.items.map { row -> row.station() },
                )
            }
        }

    /** [radioElements] as last read, for the Radio page's first frame; null when none is kept. */
    suspend fun keptRadioElements(handle: Handle): List<AppleEditorialElement>? =
        AppleCatalogue.keptEditorialPage(handle.baseUrl, "radio")?.orderedElements(handle)

    /** The live and international stations as last read, for the same first frame. */
    suspend fun keptRadioStations(handle: Handle): List<RadioStation> {
        val live = AppleCatalogue.keptLiveStations(handle.baseUrl).orEmpty().map { it.station() }
        val international = AppleCatalogue.keptInternationalStations(handle.baseUrl).orEmpty().map { it.station() }
        return (live + international).distinctBy { it.id }
    }

    /** [browseContent] as last read, for the New page's first frame; null when none is kept. */
    suspend fun keptBrowseContent(handle: Handle): AppleBrowseContent? =
        AppleCatalogue.keptEditorialPage(handle.baseUrl, "new")?.let { editorial ->
            AppleBrowseContent(
                shelves = editorial.shelves.mapNotNull { it.toHomeShelf(handle) },
                elements = editorial.orderedElements(handle),
            )
        }

    /** Apple's ordered Radio grouping, including videos, links and empty rows. */
    suspend fun radioElements(
        handle: Handle,
        refresh: Boolean = false,
    ): Result<List<AppleEditorialElement>> =
        AppleCatalogue.editorialPage(handle.baseUrl, "radio", refresh).map { page ->
            page.orderedElements(handle)
        }

    /**
     * The stations other broadcasters run, as the rows the Radio page draws.
     *
     * They are Apple's own page's "International Broadcasters" row: live
     * streams from other people, with the broadcaster's own name under the
     * station's.
     */
    suspend fun internationalStations(handle: Handle, limit: Int = 12, refresh: Boolean = false): Result<List<RadioStation>> =
        AppleCatalogue.internationalStations(handle.baseUrl, limit, refresh).map { rows ->
            rows.map { it.station() }
        }

    /**
     * Apple's catalogue, as the New page browses it.
     *
     * Home is the listener's own things — what was played, what was made for
     * them. New is the catalogue itself: Apple's own playlists and albums,
     * its charts, its sessions and its mixes, and the directory of what else
     * there is to browse.
     *
     * The rows come from Apple's own catalogue, so a row here is a row of
     * Apple's, opened the way Apple's own page opens it.
     */
    /** New's complete ordered page, plus the flat shelves older screens use. */
    suspend fun browseContent(
        handle: Handle,
        refresh: Boolean = false,
    ): Result<AppleBrowseContent> =
        AppleCatalogue.editorialPage(handle.baseUrl, "new", refresh).map { editorial ->
            AppleBrowseContent(
                shelves = editorial.shelves.mapNotNull { it.toHomeShelf(handle) },
                elements = editorial.orderedElements(handle),
            )
        }

    /**
     * A genre's own page — every section Apple draws on it.
     *
     * A tile is an apple-curator and the curator names the grouping that is
     * the page, so the addon resolves one from the other. The rows are the
     * vendor's own: its playlists, its new releases, its essential albums.
     */
    suspend fun genrePage(handle: Handle, curatorId: String, refresh: Boolean = false): Result<AppleEditorialDetails> =
        AppleCatalogue.genrePage(handle.baseUrl, curatorId, refresh).map { it.toDetails(handle) }

    /** An ordinary curator's page — every playlist Apple publishes for it. */
    suspend fun curatorPage(handle: Handle, curatorId: String, refresh: Boolean = false): Result<AppleEditorialDetails> =
        AppleCatalogue.curatorPage(handle.baseUrl, curatorId, refresh).map { it.toDetails(handle) }

    /** A genre's or curator's page as last read, or read ahead; null without one. */
    suspend fun keptEditorial(handle: Handle, curatorId: String, ordinaryCurator: Boolean): AppleEditorialDetails? =
        (
            if (ordinaryCurator) AppleCatalogue.keptCuratorPage(handle.baseUrl, curatorId)
            else AppleCatalogue.keptGenrePage(handle.baseUrl, curatorId)
            )?.toDetails(handle)?.takeIf { it.heroes.isNotEmpty() || it.shelves.isNotEmpty() }

    /** [editorialDestination] as last read, or read ahead. */
    suspend fun keptDestination(
        handle: Handle,
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
    ): AppleDestinationContent? =
        AppleCatalogue.keptDestination(handle.baseUrl, destination)?.toDestination(handle)
            ?.takeIf { it.elements.isNotEmpty() }

    /** The pages these genre tiles and links open, read before they are tapped. */
    suspend fun readAhead(
        handle: Handle,
        genres: List<String>,
        destinations: List<com.music.bitchord.data.model.AppleEditorialDestination> = emptyList(),
    ) = AppleCatalogue.readAhead(
        handle.baseUrl,
        genres.filter { id -> id.isNotEmpty() && id.all(Char::isDigit) },
        destinations.filter { it.kind != "concerts" && it.id.isNotBlank() },
    )

    internal suspend fun readLibraryAhead(handle: Handle, items: List<ShelfItem>) =
        AppleCatalogue.readLibraryAhead(handle.baseUrl, libraryAhead(items))

    private fun AppleEditorialPage.toDetails(handle: Handle): AppleEditorialDetails =
        AppleEditorialDetails(
            heroes = heroes.mapNotNull { it.toEditorialHero(handle) },
            shelves = shelves.mapNotNull { it.toHomeShelf(handle) },
            header = header,
            title = title,
        )

    private fun AppleEditorialPage.orderedElements(handle: Handle): List<AppleEditorialElement> {
        if (elements.isNotEmpty()) {
            return elements.mapNotNull { shelf ->
                // A row of nothing but videos goes with them, title and all.
                if (shelf.items.isNotEmpty() && shelf.items.all { PlanGate.hides(it.type) }) null
                else shelf.toEditorialElement(handle)
            }
        }
        // Older addons expose separate heroes and flat shelves. Preserve that
        // contract without discarding feature cards or inventing directories.
        return buildList {
            val featureItems = heroes.mapNotNull { it.toShelfItem(handle) }
            if (featureItems.isNotEmpty()) {
                add(
                    AppleEditorialElement(
                        id = "legacy-heroes",
                        kind = "316",
                        displayStyle = "compact",
                        title = "",
                        items = featureItems,
                    ),
                )
            }
            shelves.forEachIndexed { index, shelf -> add(shelf.toEditorialElement(handle, index)) }
        }
    }

    /** Opens one of Apple's typed More to Explore destinations. */
    suspend fun editorialDestination(
        handle: Handle,
        destination: com.music.bitchord.data.model.AppleEditorialDestination,
        refresh: Boolean = false,
    ): Result<AppleDestinationContent> =
        AppleCatalogue.editorialDestination(handle.baseUrl, destination, refresh).map { it.toDestination(handle) }

    private fun AppleEditorialPage.toDestination(handle: Handle): AppleDestinationContent =
        AppleDestinationContent(
            title = title,
            elements = orderedElements(handle),
            concertHub = concertHub?.toModel(
                locationRequired = locationRequired,
                geoHashLocation = geoHashLocation,
            ),
            description = description.ifBlank { header?.description.orEmpty() },
            heroArtworkUrl = heroArtworkURL ?: header?.heroArtworkURL,
            heroIsEditorial = heroIsEditorial ||
                (heroArtworkURL == null && header?.heroArtworkURL != null),
        )

    /** Apple's search-page genres; empty on an addon without the route. */
    suspend fun genres(handle: Handle): Result<List<AppleGenre>> =
        AppleCatalogue.genres(handle.baseUrl)

    // ── Last copies, for a first frame ────────────────────────────────────
    //
    // What a list or page held when it was last read, drawn at once while the
    // fresh answer is asked for (it replaces the copy when it lands). Each is
    // mapped exactly as its live counterpart is.

    suspend fun keptGenres(handle: Handle): List<AppleGenre>? =
        AppleCatalogue.keptGenres(handle.baseUrl)

    suspend fun keptCatalogDetail(
        handle: Handle,
        kind: String,
        id: String,
    ): AppleRecommendationResponse? = AppleCatalogue.keptCatalogDetail(handle.baseUrl, kind, id)

    suspend fun keptLibraryTracks(
        handle: Handle,
        collection: String,
        collectionId: String,
    ): List<AppleItem>? = AppleCatalogue.keptLibraryTracks(handle.baseUrl, collection, collectionId)

    /** See [AppleCatalogue.keepLibraryTracks]. */
    internal suspend fun keepLibraryTracks(handle: Handle, collection: String, collectionId: String): Boolean =
        AppleCatalogue.keepLibraryTracks(handle.baseUrl, collection, collectionId)

    /** See [AppleCatalogue.keptLibraryStamp]. */
    fun keptLibraryStamp(handle: Handle, collection: String, collectionId: String): () -> Boolean =
        AppleCatalogue.keptLibraryStamp(handle.baseUrl, collection, collectionId)

    suspend fun keptLibrarySongPage(handle: Handle, limit: Int = 100): AppleSongPage? =
        AppleCatalogue.keptLibrary(handle.baseUrl, "songs", limit)?.let { page ->
            AppleSongPage(
                items = page.tracks.mapNotNull { item ->
                    val id = item.catalogId?.takeIf { it.isNotBlank() } ?: item.id
                    if (id.isBlank() || item.title.isBlank()) null else item.song(handle.configId)
                },
                nextOffset = page.followingOffset(0),
            )
        }

    /** Playlists, albums or artists, as [libraryPlaylistPage] and its siblings map them. */
    suspend fun keptLibraryShelfPage(handle: Handle, collection: String, limit: Int = 100): AppleShelfPage? {
        val page = AppleCatalogue.keptLibrary(handle.baseUrl, collection, limit)
            // The Library tab reads a first page of its own, a little shorter.
            ?: AppleCatalogue.keptLibrary(handle.baseUrl, collection, LIBRARY_TAB_ROWS)
            ?: return null
        val items = page.tracks.mapNotNull { item ->
            when (collection) {
                "playlists" -> item.libraryPlaylistRow()
                "albums" -> item.libraryAlbumRow()
                else -> item.libraryArtistRow()
            }
        }
        return AppleShelfPage(items = items, nextOffset = page.followingOffset(0))
    }

    /**
     * An artist's albums as the shelves its page draws, titled by the caller
     * because the heading is localised and this layer has no resources.
     */
    suspend fun artistShelves(
        handle: Handle,
        artistId: String,
        albumsTitle: String,
    ): Result<List<HomeShelf>> =
        AppleCatalogue.artistAlbums(handle.baseUrl, artistId).map { albumShelf(handle, it, albumsTitle) }

    /** [artistShelves] as they were last read; empty when none are kept. */
    suspend fun keptArtistShelves(handle: Handle, artistId: String, albumsTitle: String): List<HomeShelf> =
        albumShelf(handle, AppleCatalogue.keptArtistAlbums(handle.baseUrl, artistId).orEmpty(), albumsTitle)

    private fun albumShelf(handle: Handle, items: List<AppleItem>, title: String): List<HomeShelf> {
        val rows = items.explicitFirst().mapNotNull { it.shelfItem(handle.configId) }
        return if (rows.isEmpty()) emptyList() else listOf(HomeShelf(title = title, subtitle = "", items = rows))
    }

    /** One page of the listener's playlists. Library ids open library tracks. */
    suspend fun libraryPlaylistPage(
        handle: Handle,
        offset: Int = 0,
        limit: Int = 100,
        refresh: Boolean = false,
    ): Result<AppleShelfPage> = libraryShelfPage(handle, "playlists", offset, limit, refresh) {
        it.libraryPlaylistRow()
    }

    /** One page of the listener's albums. */
    suspend fun libraryAlbumPage(
        handle: Handle,
        offset: Int = 0,
        limit: Int = 100,
        refresh: Boolean = false,
    ): Result<AppleShelfPage> = libraryShelfPage(handle, "albums", offset, limit, refresh) {
        it.libraryAlbumRow()
    }

    /** One page of artists, including artists whose catalogue id is unresolved. */
    suspend fun libraryArtistPage(
        handle: Handle,
        offset: Int = 0,
        limit: Int = 100,
    ): Result<AppleShelfPage> = libraryShelfPage(handle, "artists", offset, limit) {
        it.libraryArtistRow()
    }

    /** One page of songs, published immediately rather than after a full walk. */
    suspend fun librarySongPage(
        handle: Handle,
        offset: Int = 0,
        limit: Int = 100,
    ): Result<AppleSongPage> = AppleCatalogue.library(handle.baseUrl, "songs", offset, limit).map { page ->
        AppleSongPage(
            items = page.tracks.mapNotNull { item ->
                val id = item.catalogId?.takeIf { it.isNotBlank() } ?: item.id
                if (id.isBlank() || item.title.isBlank()) null else item.song(handle.configId)
            },
            nextOffset = page.followingOffset(offset),
        )
    }

    /**
     * The Library tab's two first pages as last read, for its first frame:
     * a cold start waited 2-3 s on the network with grey cards showing.
     * Null when either was never read.
     */
    suspend fun keptLibraryFirstPages(handle: Handle, limit: Int): Pair<List<ShelfItem>, List<ShelfItem>>? {
        val playlists = AppleCatalogue.keptLibrary(handle.baseUrl, "playlists", limit) ?: return null
        val albums = AppleCatalogue.keptLibrary(handle.baseUrl, "albums", limit) ?: return null
        return playlists.tracks.mapNotNull { it.libraryPlaylistRow() } to
            albums.tracks.mapNotNull { it.libraryAlbumRow() }
    }

    /** How many playlists and albums the Library tab itself asks for. */
    const val LIBRARY_TAB_ROWS = 66

    /**
     * Keeps a first page of the library lists that have none yet, so the first
     * tap on Artists, Albums or Songs draws it at once.
     */
    suspend fun keepLibraryLists(handle: Handle) {
        for (collection in listOf("songs", "artists", "albums", "playlists")) {
            if (AppleCatalogue.keptLibrary(handle.baseUrl, collection, 100) == null) {
                AppleCatalogue.library(handle.baseUrl, collection, 0, 100)
            }
        }
    }

    private suspend fun libraryShelfPage(
        handle: Handle,
        collection: String,
        offset: Int,
        limit: Int,
        refresh: Boolean = false,
        mapper: (AppleItem) -> ShelfItem?,
    ): Result<AppleShelfPage> =
        AppleCatalogue.library(handle.baseUrl, collection, offset, limit, refresh).map { page ->
            AppleShelfPage(
                items = page.tracks.mapNotNull(mapper),
                nextOffset = page.followingOffset(offset),
            )
        }

    // ── Rows ──────────────────────────────────────────────────────────────
}

/** The next real page, or null at a terminal, empty, or non-advancing answer. */
internal fun AppleLibraryPage.followingOffset(requestedOffset: Int): Int? {
    if (!hasMore || tracks.isEmpty()) return null
    val next = nextOffset ?: (requestedOffset + tracks.size)
    return next.takeIf { it > requestedOffset }
}

/**
 * A saved Apple playlist opens Apple's own page for it, as Apple Music does:
 * the catalogue page has the curator, the notes and the motion artwork that
 * the library copy lacks. The addon names that original as the row's
 * catalogId (Apple's globalId); the listener's own playlists have none and
 * open their library copy, where they can be edited.
 */
internal fun AppleItem.libraryPlaylistRow(): ShelfItem? {
    val original = catalogId?.takeIf { it.startsWith("pl.") && !it.startsWith("pl.u-") }
    return libraryRow(
        if (original != null) AppleSources.CPAGE_PREFIX + original else AppleSources.PAGE_PREFIX + id,
    )
}

internal fun AppleItem.libraryAlbumRow(): ShelfItem? =
    libraryRow(AppleSources.LIB_ALBUM_PREFIX + id)

/**
 * A library artist is not a catalogue artist. Without a resolved catalogue id
 * the row remains visible but has no destination, rather than a fake route
 * that would send its library id to the catalogue.
 */
internal fun AppleItem.libraryArtistRow(): ShelfItem? = libraryRow(
    catalogId?.takeIf { it.isNotBlank() }?.let { AppleSources.ARTIST_PREFIX + it },
    includeCredit = false,
)

private fun AppleItem.libraryRow(
    destination: String?,
    includeCredit: Boolean = true,
): ShelfItem? {
    if (title.isBlank()) return null
    rememberLook(destination)
    MosaicLooks.remember(destination, mosaicArtworkURLs)
    return ShelfItem(
        title = title,
        subtitle = if (includeCredit) artist else "",
        thumbnailUrl = artworkURL,
        videoId = null,
        browseId = destination,
        dateAdded = dateAdded,
        // Recently Added and the library lists animate like every other
        // card: the row kept the still and dropped the motion the addon sent.
        motionArtworkUrl = motionArtworkURL,
        motionTallUrl = motionTallURL,
        motionPreviewUrl = motionPreviewURL,
        motionTallPreviewUrl = motionTallPreviewURL,
        motionInLists = motionInLists,
        mosaicArtworkUrls = mosaicArtworkURLs,
        isFavoritesPlaylist = isFavorites,
    )
}

/** A page of the library to read before it is tapped: one of the library's own, or an album of the catalogue. */
internal data class LibraryAhead(val library: Boolean, val collection: String, val id: String)

/** As many as a tablet shows without scrolling. */
internal const val LIBRARY_AHEAD_MOST = 12

internal fun libraryAhead(items: List<ShelfItem>): List<LibraryAhead> = items.take(LIBRARY_AHEAD_MOST).mapNotNull { item ->
    val at = item.browseId ?: return@mapNotNull null
    when {
        at.startsWith(AppleSources.LIB_ALBUM_PREFIX) -> LibraryAhead(true, "albums", at.removePrefix(AppleSources.LIB_ALBUM_PREFIX))
        at.startsWith(AppleSources.ALBUM_PREFIX) -> LibraryAhead(false, "albums", at.removePrefix(AppleSources.ALBUM_PREFIX))
        at.startsWith(AppleSources.PAGE_PREFIX) -> LibraryAhead(true, "playlists", at.removePrefix(AppleSources.PAGE_PREFIX))
        else -> null
    }?.takeIf { it.id.isNotBlank() }
}.distinct()

/** Apple's mixed Recently Added order; undated rows keep their upstream order last. */
internal fun appleRecentlyAdded(
    playlists: List<ShelfItem>,
    albums: List<ShelfItem>,
): List<ShelfItem> = (playlists + albums).sortedByDescending { it.dateAdded.orEmpty() }

/** Leaves this row's look for the page it opens; see [ReleaseLooks]. */
private fun AppleItem.rememberLook(browseId: String?) {
    if (!ReleaseLooks.isRelease(browseId)) return
    ReleaseLooks.remember(
        browseId,
        ReleaseLooks.look(
            hero = detailHeroArtworkURL,
            heroIsEditorial = heroIsEditorial,
            pageColour = pageBackgroundColor,
            motion = motionArtworkURL,
            motionTall = motionTallURL,
            motionPreview = motionPreviewURL,
            motionTallPreview = motionTallPreviewURL,
            artworkColour = artworkBgColor,
        ),
    )
}

/** The song as this app's player knows it. */
internal fun AppleItem.song(configId: String): Song {
    if (hasAtmos) com.music.bitchord.data.KnownAtmos.learn(catalogId?.takeIf { it.isNotBlank() } ?: id)
    val song = Song(
        // A library id identifies the library row, not the recording's audio.
        videoId = SourceRegistry.trackKey(configId, catalogId?.takeIf { it.isNotBlank() } ?: id),
        title = title,
        artist = artist,
        thumbnailUrl = artworkURL,
        durationText = runtimeMs.takeIf { it > 0 }?.let(::durationText),
        albumName = album.takeIf { it.isNotBlank() },
        albumId = albumPage,
        artistId = artistPage,
        // The recording's identity across catalogues, for a cross-source match.
        isrc = isrc?.trim()?.takeIf { it.isNotEmpty() },
        sourceQuality = audioQuality,
        // What the player needs to know to offer the rendition switch: whether
        // Apple holds an Atmos mix of this recording, and whether it holds a
        // Hi-Res master.
        atmosAvailable = hasAtmos,
        hiResAvailable = hasHiRes,
        catalogueDateAddedMs = appleDateAddedMillis(dateAdded),
        isExplicit = explicit ?: contentRating?.equals("explicit", ignoreCase = true),
        // Without films and videos in the plan, a row Apple greys out.
        unavailable = !playable || (video && !PlanGate.video),
        musicVideo = video,
        trackNumber = trackNumber?.takeIf { it > 0 },
        discNumber = discNumber?.takeIf { it > 0 },
        // From 0.7 up, as Apple's own app has it (Musicify `MediaEntity.isPopular`).
        popular = (popularity ?: 0.0) >= 0.7,
        releaseYear = releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) },
    )
    // When the row already names a motion rendition, hand it to the player
    // instead of making it search the catalogue again.
    com.music.bitchord.data.canvas.CanvasRepository.rememberSongMotion(
        song = song,
        url = motionTallURL ?: motionArtworkURL,
        fallbackUrl = motionArtworkURL,
        squareUrl = motionArtworkURL,
    )
    return song
}

internal fun appleDateAddedMillis(value: String?): Long? = value?.let { timestamp ->
    runCatching { Instant.parse(timestamp).toEpochMilli() }.getOrNull()
}

/** The card this app draws for the row. */
internal fun AppleItem.shelfItem(
    configId: String,
    albumBrowsePrefix: String = AppleSources.ALBUM_PREFIX,
): ShelfItem? {
    if (title.isBlank() || PlanGate.hides(type)) return null
    val item = when (type.lowercase()) {
        "song" -> ShelfItem(
            title = title,
            subtitle = artist,
            thumbnailUrl = artworkURL,
            videoId = SourceRegistry.trackKey(configId, id),
            browseId = null,
        )
        "album" -> ShelfItem(
            title = title,
            subtitle = artist,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = albumBrowsePrefix + id,
        )
        "external" -> {
            // Themed collections, curators, playlists and Apple's editorial
            // destinations are pages this app draws itself; only links with
            // no in-app page stay external.
            val (linkBrowseId, externalUrl) = appleLinkRoute(url) {
                it.startsWith("https://music.apple.com/") || it.startsWith(AppleSources.REPLAY_URL)
            }
            ShelfItem(
                title = title,
                subtitle = artist,
                thumbnailUrl = artworkURL,
                videoId = null,
                browseId = linkBrowseId,
                externalUrl = externalUrl,
            )
        }
        "music-video" -> ShelfItem(
            title = title,
            subtitle = artist.ifBlank { album },
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.MUSIC_VIDEO_PREFIX + (catalogId ?: id),
            externalUrl = null,
        )
        "tv-show" -> ShelfItem(
            title = title,
            subtitle = artist.ifBlank { album },
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.TV_SHOW_PREFIX + (catalogId ?: id),
            externalUrl = null,
        )
        "movie" -> ShelfItem(
            title = title,
            subtitle = artist.ifBlank { album },
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.TV_MOVIE_PREFIX + (catalogId ?: id),
            externalUrl = null,
        )
        else -> ShelfItem(
            title = title,
            subtitle = artist.ifBlank { album },
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = browseIdOf(),
        )
    }
    return item.copy(
        heroArtworkUrl = heroArtworkURL,
        heroWideArtworkUrl = heroWideArtworkURL,
        heroIsEditorial = heroIsEditorial,
        detailHeroArtworkUrl = detailHeroArtworkURL,
        pageBackgroundColor = pageBackgroundColor,
        artworkBgColor = artworkBgColor,
        cardNote = cardNote.orEmpty(),
        badge = badge,
        description = description,
        stationId = id.takeIf { type.equals("station", true) || type.equals("stations", true) },
        isLive = isLive,
        isEpisode = isEpisode,
        editorialType = type,
        motionArtworkUrl = motionArtworkURL,
        motionTallUrl = motionTallURL,
        motionPreviewUrl = motionPreviewURL,
        motionTallPreviewUrl = motionTallPreviewURL,
        motionInLists = motionInLists,
        explicit = explicit ?: contentRating?.equals("explicit", ignoreCase = true) == true,
        dateAdded = dateAdded,
        showName = showName,
        albumName = album.takeIf { it.isNotBlank() },
        year = releaseYear(releaseDate),
        releaseDate = releaseDate,
        trackCount = trackCount,
    ).also { card -> ReleaseLooks.remember(card) }
}

/** The year of "2025-06-06", or of a bare "2025". */
private fun releaseYear(date: String?): Int? = date?.take(4)?.toIntOrNull()

/** A row of an artist's, album's or playlist's page, or null when it holds nothing. */
internal fun AppleShelf.pageShelf(configId: String): HomeShelf? {
    val cards = items.explicitFirst().mapNotNull { it.shelfItem(configId) }
    if (cards.isEmpty()) return null
    return HomeShelf(
        title = title,
        subtitle = subtitle,
        layout = layout.ifBlank { view.takeIf { it == LATEST_RELEASE_VIEW || it == ESSENTIAL_ALBUMS_VIEW }.orEmpty() },
        items = cards,
        roomId = roomId,
    )
}

/** Apple's newest release of an artist, which the page shows as a card of its own. */
internal const val LATEST_RELEASE_VIEW = "latest-release"

/** An artist's Essential Albums, which Apple lists with a line about each. */
internal const val ESSENTIAL_ALBUMS_VIEW = "featured-albums"

/**
 * Catalogue ids are the Adam ids Apple's uploaded-video endpoint accepts.
 * A malformed editorial row stays visible without pretending it can play.
 */
private val UPLOADED_VIDEO_ID_RE = Regex("""\d{5,}""")

/** The page this row opens, when it is a page and not a track. */
internal fun AppleItem.browseIdOf(): String? = when (type.lowercase()) {
    "album" -> AppleSources.ALBUM_PREFIX + id
    "playlist" -> AppleSources.CPAGE_PREFIX + id
    "artist" -> AppleSources.ARTIST_PREFIX + id
    "station" -> AppleSources.STATION_PREFIX + id
    "music-video" -> AppleSources.MUSIC_VIDEO_PREFIX + id
    "video-extra", "video-extras", "uploaded-video", "uploaded-videos" ->
        if (UPLOADED_VIDEO_ID_RE.matches(id)) {
            AppleSources.VIDEO_EXTRA_PREFIX + id
        } else {
            null
        }
    "category", "multiroom", "multi-room" -> AppleSources.MULTIROOM_PREFIX + id
    "tv-show" -> AppleSources.TV_SHOW_PREFIX + id
    "movie" -> AppleSources.TV_MOVIE_PREFIX + id
    "curator", "curators" -> AppleSources.CURATOR_PREFIX + id
    // Apple's own pages: radio shows, genres and moods.
    "apple-curator", "apple-curators" -> AppleSources.GENRE_PREFIX + id
    else -> null
}

/**
 * One lockup of an editorial shelf, as the card this app draws.
 *
 * A song lockup carries the catalogue's own key, so tapping it plays the
 * recording; the rest carry the page their kind opens.
 */
internal fun AppleEditorialItem.toShelfItem(handle: AppleSources.Handle): ShelfItem? {
    if (name.isBlank() || PlanGate.hides(type)) return null
    val item = when (type.lowercase()) {
        "song", "songs" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = SourceRegistry.trackKey(handle.configId, id),
            browseId = null,
            unavailable = !playable,
        ).also { if (atmos) com.music.bitchord.data.KnownAtmos.learn(id) }
        "album", "albums" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.ALBUM_PREFIX + id,
        )
        "playlist", "playlists" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.CPAGE_PREFIX + id,
        )
        "station", "stations" -> ShelfItem(
            // A live station on air: the show, as Apple's On Air tile names it.
            title = if (isLive && showTitle.isNotBlank()) showTitle else name,
            // What an episode is about, as Apple's cards say; when it aired
            // only where Apple wrote nothing.
            subtitle = artistName.ifBlank { description }
                .ifBlank { if (isLive) "" else episodeScheduleText(airTimeStart, durationMs) }
                .ifBlank { provider.orEmpty() },
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.STATION_PREFIX + id,
            stationId = id,
        )
        // One show of a live station's schedule: the one on air plays the
        // station, a later one opens its page where it has one.
        "radio-event" -> ShelfItem(
            title = name,
            subtitle = "",
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = if (!isLive && id.isNotBlank()) AppleSources.GENRE_PREFIX + id else null,
            stationId = id.takeIf { isLive },
        )
        "artist", "artists" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.ARTIST_PREFIX + id,
        )
        "curator", "curators" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.CURATOR_PREFIX + id,
        )
        "apple-curator", "apple-curators" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.GENRE_PREFIX + id,
            description = description,
        )
        "music-video", "music-videos" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.MUSIC_VIDEO_PREFIX + id,
            externalUrl = null,
        )
        "video-extra", "video-extras", "uploaded-video", "uploaded-videos" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = if (UPLOADED_VIDEO_ID_RE.matches(id)) {
                AppleSources.VIDEO_EXTRA_PREFIX + id
            } else {
                null
            },
            externalUrl = if (UPLOADED_VIDEO_ID_RE.matches(id)) {
                null
            } else {
                url?.takeIf { it.startsWith("http") }
            },
            description = description,
        )
        "category", "multiroom", "multi-room" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.MULTIROOM_PREFIX + id,
            externalUrl = null,
        )
        "tv-show", "tv-shows" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.TV_SHOW_PREFIX + id,
            externalUrl = null,
        )
        "movie", "movies" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = AppleSources.TV_MOVIE_PREFIX + id,
            externalUrl = null,
        )
        "uploaded-video", "uploaded-videos",
        "music-movie", "music-movies" -> ShelfItem(
            title = name,
            subtitle = artistName,
            thumbnailUrl = artworkURL,
            videoId = null,
            browseId = null,
            // Open Apple's url/postUrl destination. With neither, the lockup
            // stays visible but deliberately has no action.
            externalUrl = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        )
        "external" -> {
            val (linkBrowseId, externalUrl) = appleLinkRoute(url) {
                it.startsWith("https://") || it.startsWith("http://")
            }
            ShelfItem(
                title = name,
                subtitle = artistName,
                thumbnailUrl = artworkURL,
                videoId = null,
                browseId = linkBrowseId,
                externalUrl = externalUrl,
            )
        }
        else -> null
    }
    // Apple's On Air eyebrow: "Apple Music 1 • 1:30 – 3:30 pm", in the
    // phone's own time zone, from the station's live schedule.
    val slot = if (airTimeStart != null && airTimeEnd != null) liveSlotText(airTimeStart, airTimeEnd) else null
    val event = type.equals("radio-event", ignoreCase = true)
    val onAir = if (!event && isLive && airTimeStart != null && airTimeEnd != null) {
        slot?.let { "$name \u2022 $it" }
    } else {
        null
    }
    return item?.copy(
        // On Air Now shows the show; the station's own mark stays on its tile.
        heroArtworkUrl = heroArtworkURL ?: showArtworkURL?.takeIf { isLive },
        heroWideArtworkUrl = heroWideArtworkURL,
        badge = onAir ?: badge,
        description = description,
        isLive = isLive,
        isEpisode = isEpisode,
        showName = if (event) listOfNotNull("On air".takeIf { isLive }, slot).joinToString(" \u2022 ") else showName,
        logoUrl = logoURL,
        nextLine = nextShow.takeIf { it.isNotBlank() && it != showTitle }
            ?.let { next -> listOfNotNull("Next: $next", clockText(nextShowStart)).joinToString(", ") }.orEmpty(),
        editorialType = type,
        heroKind = heroKind,
        designTag = designTag,
        footerTitle = footerTitle,
        footerArtworkUrl = footerArtworkURL,
        motionArtworkUrl = motionArtworkURL,
        motionTallUrl = motionTallURL,
        motionPreviewUrl = motionPreviewURL,
        motionTallPreviewUrl = motionTallPreviewURL,
        motionInLists = motionInLists,
        pageBackgroundColor = item.pageBackgroundColor ?: showBackgroundColor?.takeIf { isLive } ?: pageBackgroundColor,
        explicit = item.explicit || explicit == true ||
            contentRating?.equals("explicit", ignoreCase = true) == true,
        albumName = albumName.takeIf { it.isNotBlank() },
        year = releaseYear(releaseDate),
        releaseDate = releaseDate,
        trackCount = trackCount,
    )?.also { card -> ReleaseLooks.remember(card) }
}

/** Apple's feature-card metadata stays attached to its real destination. */
internal fun AppleEditorialItem.toEditorialHero(handle: AppleSources.Handle): EditorialHero? =
    toShelfItem(handle)?.let { item ->
        EditorialHero(item = item, badge = badge, description = description)
    }

/** One editorial shelf as a row of the page, or null when it holds nothing. */
internal fun AppleEditorialShelf.toHomeShelf(handle: AppleSources.Handle): HomeShelf? {
    val cards = items.mapNotNull { it.toShelfItem(handle) }
    if (cards.isEmpty()) return null
    return HomeShelf(
        title = title,
        subtitle = "",
        items = cards,
        roomId = id.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }.orEmpty(),
    )
}

internal fun AppleEditorialShelf.toEditorialElement(
    handle: AppleSources.Handle,
    legacyIndex: Int = 0,
): AppleEditorialElement = AppleEditorialElement(
    id = id.ifBlank { "legacy-$legacyIndex-$title" },
    kind = kind.ifBlank { if (resourceTypes.any { it.equals("songs", true) }) "327" else "326" },
    displayStyle = displayStyle,
    title = title,
    items = items.mapNotNull { it.toShelfItem(handle) },
    links = links.mapNotNull { link ->
        if (link.label.isBlank() ||
            !(link.url.startsWith("https://") || link.url.startsWith("http://"))
        ) {
            null
        } else {
            com.music.bitchord.data.model.AppleEditorialLink(
                label = link.label,
                url = link.url,
                target = link.target,
                destination = link.destination?.toModel(),
            )
        }
    },
    itemIds = itemIds,
    destination = destination?.toModel(),
)

internal fun AppleDestination.toModel(): com.music.bitchord.data.model.AppleEditorialDestination =
    com.music.bitchord.data.model.AppleEditorialDestination(
        kind = kind,
        id = id,
        popId = popId,
        geo = geo,
        route = route,
    )

private fun AppleConcertHubWire.toModel(
    locationRequired: Boolean,
    geoHashLocation: String?,
): com.music.bitchord.data.model.AppleConcertHub =
    com.music.bitchord.data.model.AppleConcertHub(
        locationRequired = locationRequired,
        geoHashLocation = geoHashLocation,
        containers = containers.map { container ->
            com.music.bitchord.data.model.AppleConcertContainer(
                id = container.id,
                title = container.title,
                href = container.href,
                events = container.data.mapNotNull { event ->
                    val attrs = event.attributes
                    if (event.id.isBlank() || attrs.name.isBlank()) return@mapNotNull null
                    val artist = event.relationships.artists.data.firstOrNull()?.attributes
                    val venue = event.relationships.venues.data.firstOrNull()?.attributes
                    val ticket = attrs.tickets.firstOrNull {
                        it.url.startsWith("https://") || it.url.startsWith("http://")
                    }
                    com.music.bitchord.data.model.AppleConcertEvent(
                        id = event.id,
                        name = attrs.name,
                        startIso = attrs.startIso,
                        endIso = attrs.endIso,
                        timezone = attrs.timezone,
                        artistName = artist?.name.orEmpty(),
                        artworkUrl = (artist?.artwork?.url?.takeIf { it.isNotBlank() } ?: artist?.heroUrl)?.let(::filledArtwork),
                        venueName = venue?.name.orEmpty(),
                        address = (venue?.structuredAddress as? kotlinx.serialization.json.JsonObject).displayAddress(),
                        ticketVendor = ticket?.vendor.orEmpty(),
                        ticketUrl = ticket?.url,
                    )
                },
            )
        },
    )

private fun kotlinx.serialization.json.JsonObject?.displayAddress(): String {
    if (this == null) return ""
    fun of(vararg names: String) = entries.firstOrNull { (key, _) -> names.any { key.contains(it, true) } }
        ?.let { (it.value as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotBlank() }
    // Beside the hall the town says where it is; the street, the codes and the post number do not.
    return of("city", "locality", "town") ?: of("region", "state", "country").orEmpty()
}

/** Apple's address of a picture with its blanks filled in; a row asks for its own size later. */
private fun filledArtwork(template: String): String =
    template.replace("{w}", "600").replace("{h}", "600").replace("{c}", "bb").replace("{f}", "jpg")

/** The page this row opens, as the model the detail stack holds. */
internal fun AppleItem.browseItem(): BrowseItem {
    val directBrowseId = browseIdOf()
    val (linkBrowseId, linkExternalUrl) = appleLinkRoute(url) {
        it.startsWith("https://") || it.startsWith("http://")
    }
    val browseId = directBrowseId ?: linkBrowseId
    return BrowseItem(
        browseId = (browseId ?: "").also(::rememberLook),
        title = title,
        subtitle = artist.ifBlank { album },
        thumbnailUrl = artworkURL,
        type = when (type.lowercase()) {
            "album" -> BrowseType.ALBUM
            "playlist" -> BrowseType.PLAYLIST
            "artist" -> BrowseType.ARTIST
            else -> BrowseType.OTHER
        },
        // A page this app opens in-app never carries an external link that
        // could take precedence over its own browse id. tv-show and movie
        // rows in particular open their in-app show/movie page.
        externalUrl = if (browseId != null) null else linkExternalUrl,
        isExplicit = explicit ?: contentRating?.equals("explicit", ignoreCase = true) ?: false,
    )
}

/** Apple's broadcast time and runtime, as a card row can show it. */
/** "1:30 – 3:30 pm" for a live show, as Apple's On Air tile writes it. */
private fun liveSlotText(start: String, end: String): String? = runCatching {
    val zone = java.time.ZoneId.systemDefault()
    val from = java.time.OffsetDateTime.parse(start).atZoneSameInstant(zone)
    val to = java.time.OffsetDateTime.parse(end).atZoneSameInstant(zone)
    val clock = java.time.format.DateTimeFormatter.ofPattern("h:mm", java.util.Locale.getDefault())
    val half = java.time.format.DateTimeFormatter.ofPattern("a", java.util.Locale.ENGLISH)
    val endHalf = to.format(half).lowercase()
    val startHalf = from.format(half).lowercase()
    // The half of the day once, at the end, unless the show crosses noon.
    val first = if (startHalf == endHalf) from.format(clock) else "${from.format(clock)} $startHalf"
    "$first \u2013 ${to.format(clock)} $endHalf"
}.getOrNull()

/** "5:30 am" on the phone's own clock. */
private fun clockText(at: String?): String? = runCatching {
    java.time.OffsetDateTime.parse(at).atZoneSameInstant(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)).lowercase()
}.getOrNull()

private fun episodeScheduleText(start: String?, durationMs: Long): String {
    val whenText = runCatching {
        java.time.OffsetDateTime.parse(start)
            .atZoneSameInstant(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a"))
    }.getOrNull().orEmpty()
    val minutes = (durationMs / 60_000L).toInt()
    val length = if (minutes > 0) {
        if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    } else {
        ""
    }
    return listOf(whenText, length).filter { it.isNotBlank() }.joinToString(" · ")
}

/** A runtime as a display string, the way the rows show it. */
internal fun durationText(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

    /**
     * The station, as the radio page draws it.
 *
 * A live station carries Apple's own address rather than audio: its stream
 * is Widevine-protected and only Apple's player plays it, so the page opens
 * Apple's page for it and says so with the LIVE mark.
 */
internal fun AppleStation.station(): RadioStation = RadioStation(
    id = id,
    name = name,
    subtitle = subtitle,
    artworkUrl = artworkURL,
    isLive = isLive == true,
    deepLink = url?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
    provider = provider,
)

/** One row of Apple's Radio page, as the page draws it. */
internal fun AppleRadioRow.station(): com.music.bitchord.data.model.AppleRadioRow =
    com.music.bitchord.data.model.AppleRadioRow(
        id = id,
        name = name,
        kind = kind,
        isLive = isLive,
        subtitle = subtitle,
        artworkUrl = artworkURL,
        provider = provider,
        // A playlist opens as a page of its own; a station plays from here.
        browseId = when (kind.lowercase()) {
            "playlists" -> AppleSources.PAGE_PREFIX + id
            "albums" -> AppleSources.ALBUM_PREFIX + id
            "artists" -> AppleSources.ARTIST_PREFIX + id
            else -> null
        },
    )

/**
 * A live station, as a row this app can play.
 *
 * The row carries the stream itself: a live station is one continuous
 * playlist, not a song to be looked up, and its audio is Widevine-protected,
 * so the device needs the playlist and somewhere to get the license. The
 * license endpoint is the addon's, because the license can only be bought
 * with the listener's own Apple account — which never leaves the server.
 */
internal suspend fun AppleLiveStream.song(
    handle: AppleSources.Handle,
    station: RadioStation,
): Song {
    // The device no longer reads Apple's playlist itself to name the key in
    // the license request. That read came between the tap and the player and
    // held every start back by about a second. The addon keeps the keys of
    // every playlist it serves this device and buys the license for the one
    // the challenge names (radio/live.py, _remember_playlist_keys), which is
    // the key the device is playing by construction.
    return song(handle, station, null)
}

private fun AppleLiveStream.song(
    handle: AppleSources.Handle,
    station: RadioStation,
    key: AppleLiveKey?,
): Song = Song(
    videoId = SourceRegistry.trackKey(handle.configId, station.id),
    title = station.name,
    artist = station.subtitle?.takeIf { it.isNotBlank() } ?: "Apple Music",
    thumbnailUrl = station.artworkUrl,
    durationText = null,
    radioName = station.name,
    playbackSource = station.name,
    playbackSourceType = PlaybackSourceType.RADIO,
    // The playlist comes from the addon, cleaned: the key the stream's own
    // playlist names is not the key the audio is encrypted under, and the
    // addon publishes the right one.
    liveStreamUrl = playlistUrl(handle.baseUrl, station.id),
    liveLicenseUrl = licenseUrl(handle.baseUrl, station.id, key),
    radioKind = if (station.isLive) {
        com.music.bitchord.data.model.RADIO_KIND_LIVE
    } else {
        com.music.bitchord.data.model.RADIO_KIND_EPISODE
    },
    isExplicit = station.explicit.takeIf { it },
)

/** Where the device asks the addon for a live station's playlist. */
internal fun playlistUrl(baseUrl: String, stationId: String): String =
    baseUrl.trimEnd('/') + "/radio/playlist/" +
        java.net.URLEncoder.encode(stationId, "UTF-8") + "/master.m3u8"

/** Where the device asks the addon for a live stream's license. */
internal fun licenseUrl(
    baseUrl: String,
    stationId: String,
    key: AppleLiveKey? = null,
): String {
    val url = StringBuilder(baseUrl.trimEnd('/'))
    url.append("/radio/license?station=")
    url.append(java.net.URLEncoder.encode(stationId, "UTF-8"))
    if (key != null) {
        // The key the device is playing, named the way the playlist names it,
        // so the server asks Apple about this key and not about another one.
        url.append("&pssh=")
        url.append(java.net.URLEncoder.encode(key.widevineUri, "UTF-8"))
        if (!key.skd.isNullOrBlank()) {
            url.append("&skd=")
            url.append(java.net.URLEncoder.encode(key.skd, "UTF-8"))
        }
    }
    return url.toString()
}

