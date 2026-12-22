package com.music.bitchord.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * An entity the user tapped in search results — a track, album, artist, or playlist.
 *
 * Unlike raw query strings, these carry the exact identity (id, artwork, type) of what was
 * clicked, so recents render instantly with real cover art and tapping one navigates directly
 * to that entity instead of re-running a text search.
 */
@Serializable
data class SearchHistoryEntity(
    /** Unique id: videoId for tracks, browseId for albums/artists/playlists. */
    val id: String,
    /** Display title — song name, album name, artist name, etc. */
    val title: String,
    /** Subtitle — e.g. "Song • Drake", "Album • Artist", or just the type label. */
    val subtitle: String,
    /** Artwork URL for the cover/thumbnail. */
    val artworkUrl: String?,
    /** The kind of entity this represents. */
    val entityType: EntityType,
    /** Timestamp (epoch millis) — updated on each re-tap to bubble it to the top. */
    val timestamp: Long = System.currentTimeMillis(),
    val explicit: Boolean = false,
) {
    /**
     * A page that is none of the four (a category, a curator, a room). Rows
     * saved before [EntityType.PAGE] say TRACK and are told by their id.
     */
    val opensPage: Boolean
        get() = entityType == EntityType.PAGE || entityType == EntityType.TRACK &&
            PAGE_PREFIXES.any { id.startsWith(it) }
}

private val PAGE_PREFIXES =
    listOf("apple:curator:", "apple:genre:", "apple:multiroom:", "apple:page:", "apple:cpage:")

enum class EntityType {
    @SerialName("TRACK") TRACK,
    @SerialName("ALBUM") ALBUM,
    @SerialName("ARTIST") ARTIST,
    @SerialName("PLAYLIST") PLAYLIST,
    @SerialName("PAGE") PAGE,
    /** A submitted text query, replayed as a search rather than as a track id. */
    @SerialName("QUERY") QUERY,
}
