package com.music.bitchord.data.canvas

import com.music.bitchord.data.apple.AppleSongMotion

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Finds the looping video that belongs behind a track's or a release's cover
 * art — Spotify's Canvas, Apple's motion artwork.
 *
 * Four sources, asked in turn until one answers. They cover genuinely
 * different ground rather than being four routes to the same catalogue:
 * Apple has the most, Tidal has square covers on a lot of what Apple misses,
 * the community index is the only one that reaches back catalogue, and
 * Spotify has the original Canvas but needs the listener's own session
 * cookie to reach (see [SpotifyCanvas]) and is a free no-op without one.
 * Spotify goes last by default even once it's set up: it's the heaviest of the
 * four to reach (an offscreen WebView, not just a request) and the other three
 * between them already cover most of what it would have answered. The Spotify
 * integration setting can deliberately put it first when its original Canvas
 * is more important to the listener than that lookup cost.
 *
 * Every one of them is a public endpoint belonging to someone else, reached
 * without an account, and all of them will confidently answer a search with
 * the wrong record. So the shape of this is: ask, then re-check the answer
 * against what was asked for ([CanvasArtwork.matches]), and treat any failure
 * — network, parse, mismatch — as simply no canvas. The still art is always
 * underneath, so nothing here can break the player or the album page.
 *
 * Results are cached, misses included: nothing having a canvas is the common
 * case, and without negative caching every revisit would pay for three
 * lookups again to learn the same thing.
 */
object CanvasRepository {

    private const val TAG = "CanvasRepository"
    private const val CACHE_SIZE = 64

    /**
     * A settled answer for one track or release.
     *
     * [withAlbum] records whether the album name was known when this was
     * worked out. It is the one thing that can turn a miss into a hit later:
     * the album is what makes the catalogue searches land, and on the player
     * it resolves a beat after the track starts. A miss reached without it is
     * therefore provisional; everything else is final.
     */
    private class Entry(val artwork: CanvasArtwork?, val withAlbum: Boolean)

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    // One lookup per track at a time, so a track asked for twice (the
    // player and the read-ahead) is fetched once and the second is answered
    // from the cache. It used to be one lock for every track: a run of skips
    // queued each skipped track's whole provider chain ahead of the one
    // landed on (5.5 s to its clip), and the next song's read-ahead held up
    // the song on screen. A small cap still keeps a burst off the wire.
    private val keyLocks = HashMap<String, Mutex>()
    private val inFlight = kotlinx.coroutines.sync.Semaphore(LOOKUPS_AT_ONCE)
    private const val LOOKUPS_AT_ONCE = 3

    private fun lockFor(key: String): Mutex = synchronized(keyLocks) {
        if (keyLocks.size > 256) keyLocks.entries.removeAll { !it.value.isLocked }
        keyLocks.getOrPut(key) { Mutex() }
    }

    /** The Apple catalogue id of [song], when it plays from the installed Apple manifest. */
    private suspend fun appleSongId(song: Song): String? {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return null
        appleConfigId = handle.configId
        return idUnder(song, handle.configId)
    }

    /** The Apple source's config, as last seen; for the quick, non-suspending check. */
    @Volatile
    private var appleConfigId: String? = null

    private fun idUnder(song: Song, configId: String): String? {
        val (config, trackId) = com.music.bitchord.data.sources.SourceRegistry
            .parseTrackKey(song.videoId) ?: return null
        return trackId.takeIf { config == configId && it.isNotEmpty() && it.all(Char::isDigit) }
    }

    private fun AppleSongMotion.artwork(song: Song): CanvasArtwork? {
        // The player is portrait: the 3:4 cut first, the square as the retry.
        val primary = tall?.takeIf { it.isNotBlank() } ?: square?.takeIf { it.isNotBlank() } ?: return null
        return CanvasArtwork(
            url = primary,
            fallbackUrl = square?.takeIf { it.isNotBlank() && it != primary },
            squareUrl = square?.takeIf { it.isNotBlank() },
            title = song.title,
            artist = song.artist,
            album = song.albumName,
        )
    }

    /**
     * Album motion for Apple catalogue songs, asked by id in one call for
     * the lot. A hit is seeded straight into the cache, so the player finds
     * the clip without a search. Songs without a clip are left to the
     * ordinary lookup, which also asks the other providers.
     */
    suspend fun prefetchAppleSongs(songs: List<Song>) {
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return
        val byId = songs.mapNotNull { song -> appleSongId(song)?.let { it to song } }
            .filter { (_, song) -> cachedFor(song) == null }
            .toMap()
        if (byId.isEmpty()) return
        val answer = com.music.bitchord.data.apple.AppleCatalogue
            .songMotion(handle.baseUrl, byId.keys.toList())
            .getOrNull() ?: return
        answer.forEach { (id, motion) ->
            val song = byId[id] ?: return@forEach
            val artwork = motion?.artwork(song) ?: return@forEach
            rememberSongMotion(song, artwork.url, artwork.fallbackUrl, artwork.squareUrl)
        }
    }

    /** Learns the Apple source's config, so [answersById] can answer from the first song. */
    suspend fun primeApple() {
        runCatching { com.music.bitchord.data.apple.AppleSources.handle() }
            .getOrNull()?.let { appleConfigId = it.configId }
    }

    /** Whether [song] is an Apple catalogue song, whose motion is asked for by id. */
    fun answersById(song: Song): Boolean = appleConfigId?.let { idUnder(song, it) } != null

    /** One song's album motion by id, or null when unknown or not an Apple song. */
    private suspend fun appleById(song: Song): CanvasArtwork? {
        val id = appleSongId(song) ?: return null
        val handle = com.music.bitchord.data.apple.AppleSources.handle() ?: return null
        val motion = com.music.bitchord.data.apple.AppleCatalogue
            .songMotion(handle.baseUrl, listOf(id))
            .getOrNull()?.get(id) ?: return null
        return motion.artwork(song)
    }

    /** What is already settled for [song], without a request. */
    private fun cachedFor(song: Song): CanvasArtwork? {
        val key = cacheKey(
            "song|${song.videoId}",
            AppSettings.prioritizeSpotifyCanvas.value,
            AppSettings.spotifyCanvasEnabled.value,
        )
        return synchronized(cache) { cache[key]?.artwork }
    }

    /**
     * The canvas for [song], or null when there isn't one. Never throws.
     *
     * A local file with no catalogue identity (no [Song.videoId]) is answered
     * as a miss without a request — there is nothing to search on.  Downloaded
     * tracks carry a videoId and full metadata, so they get the same canvas
     * lookup as streaming ones; network guards live in the caller
     * ([NowPlayingScreen], which checks [AppSettings.canvasOverCellular]).
     */
    suspend fun canvasFor(song: Song): CanvasArtwork? {
        // Only skip when there is no catalogue identity to search on.
        if (song.videoId.isBlank() && (song.localUri != null || song.localPath != null)) return null

        val title = song.title.cleaned()
        val artist = song.artist.cleaned()
        if (title.isBlank() || artist.isBlank()) return null

        // Keyed on the track alone. The album is deliberately not part of
        // this: it arrives after the player opens, and keying on it made the
        // late arrival look like a different question and run the whole chain
        // a second time. [reusable] decides when the earlier answer still
        // stands instead.
        val album = song.albumName
        val spotifyFirst = AppSettings.prioritizeSpotifyCanvas.value
        val spotify = AppSettings.spotifyCanvasEnabled.value
        val key = cacheKey("song|${song.videoId}", spotifyFirst, spotify)

        return resolve(key, album != null) {
            // An Apple catalogue song names its album motion by id: one
            // cached read on the addon, no title search, and no need to wait
            // for the album name to make a search land.
            appleById(song)?.let { return@resolve it }
            // A song search can miss while its album still carries the
            // motion — a feature credit, a renamed deluxe edition, or a
            // playlist row whose album lookup scores just under the bar.
            // Asking the album by name is the same clip Apple would show,
            // so it sits right after the song search rather than after the
            // other providers. The returned artwork is relabelled as the
            // song so the same [CanvasArtwork.matches] gate applies.
            val albumMotion: suspend () -> CanvasArtwork? = {
                album?.takeIf { it.isNotBlank() }?.let { name ->
                    AppleMusicCanvas.searchAlbum(name, artist)?.copy(
                        title = title,
                        album = name,
                    )
                }
            }
            if (spotifyFirst && spotify) {
                firstHit(
                    { SpotifyCanvas.search(title, artist, album) },
                    { AppleMusicCanvas.search(title, artist, album) },
                    albumMotion,
                ) { it.matches(title, artist, album) }
            } else {
                // Apple still wins, but Spotify is asked at the same time
                // rather than after both Apple searches have missed: a song
                // only Spotify animates used to wait for two empty Apple
                // round trips first (2026-12-14, user).
                kotlinx.coroutines.coroutineScope {
                    val spotifyEarly = if (spotify) {
                        async { runCatching { SpotifyCanvas.search(title, artist, album) }.getOrNull() }
                    } else {
                        null
                    }
                    val hit = firstHit(
                        { AppleMusicCanvas.search(title, artist, album) },
                        albumMotion,
                        { spotifyEarly?.await() },
                    ) { it.matches(title, artist, album) }
                    spotifyEarly?.cancel()
                    hit
                }
            }
        }
    }

    /**
     * Seeds the answer for [song] from motion artwork the caller already has.
     *
     * Apple publishes the motion rendition on the album page, and every track
     * on that album shares it. The player used to ignore that and search the
     * catalogue again from title and artist; when the search missed, the song
     * played with a still cover even though the album page had the clip in
     * hand. Seeding costs nothing and removes the network from the path.
     */
    fun rememberSongMotion(song: Song, url: String?, fallbackUrl: String? = null, squareUrl: String? = null) {
        if (url.isNullOrBlank()) return
        val key = cacheKey(
            base = "song|${song.videoId}",
            spotifyFirst = AppSettings.prioritizeSpotifyCanvas.value,
            spotifyEnabled = AppSettings.spotifyCanvasEnabled.value,
        )
        val artwork = CanvasArtwork(
            url = url,
            fallbackUrl = fallbackUrl?.takeIf { it.isNotBlank() && it != url },
            squareUrl = squareUrl?.takeIf { it.isNotBlank() && it != url },
        )
        synchronized(cache) { cache[key] = Entry(artwork, withAlbum = true) }
    }

    /** Seeds every track of one album from the album's own motion artwork. */
    fun rememberAlbumMotion(
        songs: List<Song>,
        tallUrl: String?,
        squareUrl: String?,
    ) {
        val primary = tallUrl?.takeIf { it.isNotBlank() }
            ?: squareUrl?.takeIf { it.isNotBlank() }
            ?: return
        val fallback = squareUrl?.takeIf { it.isNotBlank() && it != primary }
        songs.forEach { rememberSongMotion(it, primary, fallback, squareUrl) }
    }

    /**
     * A canvas already worked out for [song], without going near the network.
     *
     * Lets a caller paint what it knows before it starts waiting on anything —
     * reopening the player on a track resolved a minute ago should not go
     * through the settling delay again to arrive back at the same clip.
     */
    fun cached(song: Song): CanvasArtwork? {
        val key = cacheKey(
            base = "song|${song.videoId}",
            spotifyFirst = AppSettings.prioritizeSpotifyCanvas.value,
            spotifyEnabled = AppSettings.spotifyCanvasEnabled.value,
        )
        return synchronized(cache) { cache[key]?.artwork }
    }

    /**
     * The canvas for a release, for the album page's header artwork.
     *
     * A separate lookup rather than the first track's: the services hang
     * motion artwork off the album, so asking for it directly is both fewer
     * requests and a better match than picking a song and hoping it sits on
     * the right edition.
     */
    suspend fun canvasForAlbum(album: String, artist: String): CanvasArtwork? {
        val name = album.cleaned()
        val credit = artist.cleaned()
        if (name.isBlank() || credit.isBlank()) return null

        val spotifyFirst = AppSettings.prioritizeSpotifyCanvas.value
        val spotify = AppSettings.spotifyCanvasEnabled.value
        return resolve(cacheKey("album|$name|$credit", spotifyFirst, spotify), withAlbum = true) {
            if (spotifyFirst && spotify) {
                firstHit(
                    { SpotifyCanvas.searchAlbum(name, credit) },
                    { AppleMusicCanvas.searchAlbum(name, credit) },
                ) { it.matches(name, credit, name) }
            } else {
                firstHit(
                    { AppleMusicCanvas.searchAlbum(name, credit) },
                    {
                        if (spotify) SpotifyCanvas.searchAlbum(name, credit) else null
                    },
                ) { it.matches(name, credit, name) }
            }
        }
    }

    /** Priority is part of the question, so a toggle never reuses the other order's answer. */
    private fun cacheKey(
        base: String,
        spotifyFirst: Boolean,
        spotifyEnabled: Boolean,
    ): String = "$base|spotifyFirst=$spotifyFirst|spotify=$spotifyEnabled"

    private suspend fun resolve(
        key: String,
        withAlbum: Boolean,
        lookUp: suspend () -> CanvasArtwork?,
    ): CanvasArtwork? = lockFor(key).withLock {
        synchronized(cache) {
            cache[key]?.let { if (it.reusable(withAlbum)) return@withLock it.artwork }
        }
        val found = inFlight.withPermit { withContext(Dispatchers.IO) { lookUp() } }
        synchronized(cache) { cache[key] = Entry(found, withAlbum) }
        found
    }

    /**
     * Whether this answer can stand in for a lookup that now knows [withAlbum].
     *
     * A hit is a hit — the album could only have confirmed it. A miss stands
     * too, unless it was reached blind and there is now an album name to try,
     * which is the one case worth spending a second round of requests on.
     */
    private fun Entry.reusable(withAlbum: Boolean): Boolean =
        artwork != null || this.withAlbum || !withAlbum

    /**
     * The first source that answers with something that survives [accept].
     *
     * Sources are passed unevaluated so each is only reached — and only paid
     * for — if the ones before it came up empty. One that throws is treated as
     * one that found nothing: none of these hosts are ours, and a missing
     * canvas is not worth surfacing as an error.
     */
    private suspend fun firstHit(
        vararg sources: suspend () -> CanvasArtwork?,
        accept: (CanvasArtwork) -> Boolean,
    ): CanvasArtwork? {
        for (source in sources) {
            val found = runCatching { source() }
                .onFailure { Log.d(TAG, "source failed: ${it.message}") }
                .getOrNull()
                ?: continue
            if (!accept(found)) {
                Log.d(TAG, "rejected '${found.title}' by '${found.artist}'")
                continue
            }
            return found
        }
        return null
    }

    /**
     * YouTube Music titles carry packaging the catalogue services never see —
     * "| Official Video", bracketed tags, "(Lyrical)". Searching with it finds
     * nothing and matching against it rejects everything, so it comes off
     * before either. Same treatment as the lyrics lookup gives it.
     */
    private fun String.cleaned(): String = replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    private val NOISE = Regex(
        """\((?:from|official|lyrical|video|audio)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
