package com.music.bitchord.data.spotify

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.canvas.CANVAS_UA
import com.music.bitchord.data.canvas.SpotifyToken
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Request

/**
 * Spotify's own AutoPlay: the "song radio" its web player starts for a track.
 *
 * Two steps, as the web player takes them: the seed track is turned into its
 * radio playlist (`inspiredby-mix`), and that playlist's tracks are read
 * through the player's own `fetchPlaylist` query. The rows come back as
 * Spotify rows (`spotify:<id>`), which play through the listener's sources by
 * name like any other Spotify row.
 */
object SpotifyRadio {

    private const val TAG = "BitChord"
    private const val SPCLIENT = "https://spclient.wg.spotify.com"
    private val json = Json { ignoreUnknownKeys = true }

    /** What Spotify's radio plays after [seed], or null when it has nothing. */
    suspend fun after(seed: Song, limit: Int = 50): List<Song>? {
        // Asked side by side: the token alone can take most of a second.
        val (trackId, token) = coroutineScope {
            val token = async { token() }
            val id = async { spotifyIdOf(seed) }
            (id.await() ?: return@coroutineScope null) to (token.await() ?: return@coroutineScope null)
        } ?: return null
        val playlistUri = radioPlaylist(trackId, token) ?: return null
        val tracks = playlistTracks(playlistUri, token, limit)
        TrackLog.d(TAG, "Spotify AutoPlay: '${seed.title}' -> ${tracks.size} tracks", about = seed.videoId)
        return tracks
            .filter { it.id != trackId }
            .map(SpotifyHomeSource::songFor)
            .ifEmpty { null }
    }

    /** The seed's Spotify track id: its own, or the best Spotify match by name. */
    private suspend fun spotifyIdOf(seed: Song): String? {
        val prefix = SpotifyHomeSource.SPOTIFY_KEY_PREFIX
        if (seed.videoId.startsWith(prefix)) return seed.videoId.removePrefix(prefix)
        val target = TrackMatcher.targetOf(seed)
        for (query in TrackMatcher.queries(target)) {
            val rows = runCatching { SpotifySearch.searchPage(query, SearchFilter.SONGS).rows }
                .getOrNull() ?: continue
            val songs = rows.filterIsInstance<SearchResult.Track>().map { it.song }
            val match = TrackMatcher.ranked(songs, target).firstOrNull() ?: continue
            if (match.videoId.startsWith(prefix)) return match.videoId.removePrefix(prefix)
        }
        TrackLog.d(TAG, "Spotify AutoPlay: no Spotify match for '${seed.title}'", about = seed.videoId)
        return null
    }

    private suspend fun token(): String? =
        if (AppSettings.spotifySpdcToken.value.isNotBlank()) {
            SpotifyToken.accessToken() ?: SpotifyToken.anonymousToken()
        } else {
            SpotifyToken.anonymousToken()
        }

    /** The radio playlist Spotify builds for a track, as a `spotify:playlist:` uri. */
    private suspend fun radioPlaylist(trackId: String, token: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$SPCLIENT/inspiredby-mix/v2/seed_to_playlist/spotify:track:$trackId?response-format=json")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .header("app-platform", "WebPlayer")
            .header("Origin", "https://open.spotify.com")
            .header("Referer", "https://open.spotify.com/")
            .header("User-Agent", CANVAS_UA)
            .apply { SpotifyToken.clientToken()?.let { header("Client-Token", it) } }
            .build()
        val body = runCatching {
            Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    TrackLog.w(TAG, "Spotify AutoPlay: radio for $trackId answered HTTP ${response.code}")
                    null
                } else {
                    response.body?.string()
                }
            }
        }.getOrNull() ?: return@withContext null
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val uri = (root?.get("mediaItems") as? JsonArray)
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.get("uri")?.jsonPrimitive?.contentOrNull
        uri?.takeIf { it.startsWith("spotify:playlist:") }
    }

    /** The first [limit] tracks of a playlist, through the web player's own query. */
    private suspend fun playlistTracks(uri: String, token: String, limit: Int): List<SpotifyTrack> {
        val variables = buildJsonObject {
            put("uri", uri)
            put("offset", 0)
            put("limit", limit)
            put("enableWatchFeedEntrypoint", false)
        }
        val data = runCatching { SpotifyGraphQL.queryWithToken("fetchPlaylist", variables, token) }
            .onFailure { TrackLog.w(TAG, "Spotify AutoPlay: playlist read failed: ${it.message}") }
            .getOrNull() ?: return emptyList()
        val items = data.objAt("playlistV2")?.objAt("content")?.get("items") as? JsonArray
            ?: return emptyList()
        return items.mapNotNull { item ->
            val track = (item as? JsonObject)?.objAt("itemV2")?.objAt("data") ?: return@mapNotNull null
            val id = track.text("uri")?.removePrefix("spotify:track:")
                ?.takeIf { it.isNotBlank() && !it.contains(':') } ?: return@mapNotNull null
            val title = track.text("name")?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val artists = (track.objAt("artists")?.get("items") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.objAt("profile")?.text("name") }
            val album = track.objAt("albumOfTrack")
            val cover = (album?.objAt("coverArt")?.get("sources") as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
                ?.text("url")
            SpotifyTrack(
                id = id,
                title = title,
                artist = artists.joinToString(", "),
                album = album?.text("name"),
                durationMs = track.objAt("trackDuration")?.get("totalMilliseconds")
                    ?.jsonPrimitive?.intOrNull ?: 0,
                imageUrl = cover,
            )
        }
    }

    private fun JsonObject.objAt(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.text(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
}
