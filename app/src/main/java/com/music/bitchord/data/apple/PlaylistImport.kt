package com.music.bitchord.data.apple

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.spotify.SpotifyLibrary
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One import on the addon: a link, a file, or lists this app handed over. */
@Serializable
data class ImportJob(
    @SerialName("id") val id: Long = 0,
    /** waiting, running, done, failed or stopped. */
    @SerialName("state") val state: String = "",
    @SerialName("source") val source: String = "",
    @SerialName("title") val title: String = "",
    /** Why it failed, in words for the listener; mostly empty. */
    @SerialName("note") val note: String = "",
    @SerialName("total") val total: Int = 0,
    @SerialName("found") val found: Int = 0,
    @SerialName("unsure") val unsure: Int = 0,
    @SerialName("missing") val missing: Int = 0,
    @SerialName("left") val left: Int = 0,
    @SerialName("lists") val lists: List<ImportedList> = emptyList(),
    @SerialName("open") val open: List<ImportSong> = emptyList(),
) {
    val working: Boolean get() = state == "waiting" || state == "running"

    /** A playlist's own name; for several, what they came in. */
    val name: String get() = lists.singleOrNull()?.name?.ifBlank { null } ?: title.ifBlank { source }
}

@Serializable
data class ImportedList(
    @SerialName("n") val n: Int = 0,
    @SerialName("name") val name: String = "",
    @SerialName("songs") val songs: Int = 0,
)

/** A song the addon could not place by itself, with what it might be. */
@Serializable
data class ImportSong(
    @SerialName("list") val list: Int = 0,
    @SerialName("pos") val pos: Int = 0,
    @SerialName("title") val title: String = "",
    @SerialName("artist") val artist: String = "",
    @SerialName("album") val album: String = "",
    @SerialName("state") val state: String = "",
    @SerialName("choices") val choices: List<ImportChoice> = emptyList(),
)

@Serializable
data class ImportChoice(
    @SerialName("id") val id: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("artist") val artist: String = "",
    @SerialName("album") val album: String = "",
    @SerialName("explicit") val explicit: Boolean = false,
    @SerialName("art") val art: String = "",
)

@Serializable
data class ImportJobs(@SerialName("jobs") val jobs: List<ImportJob> = emptyList())

@Serializable
data class ImportStarted(@SerialName("job") val job: Long = 0)

/** Lists handed over song by song, from an account only this phone is signed in to. */
@Serializable
data class ImportLists(
    @SerialName("source") val source: String,
    @SerialName("title") val title: String,
    @SerialName("lists") val lists: List<ImportLines>,
)

@Serializable
data class ImportLines(
    @SerialName("name") val name: String,
    /** "liked" for the songs the listener starred there. */
    @SerialName("kind") val kind: String = "",
    @SerialName("songs") val songs: List<ImportLine>,
)

@Serializable
data class ImportLine(
    @SerialName("title") val title: String,
    @SerialName("artist") val artist: String,
    @SerialName("album") val album: String = "",
    @SerialName("ms") val ms: Int = 0,
    /** The recording's own number, where the service tells it: found without any guessing. */
    @SerialName("isrc") val isrc: String = "",
)

/** A playlist of the listener's own account elsewhere, to tick for the import. */
data class AccountPlaylist(val id: String, val name: String, val imageUrl: String?, val liked: Boolean = false)

/** The services this phone can read the listener's own library from. */
enum class ImportAccount(val label: String, val source: String) {
    SPOTIFY("Spotify", "spotify") {
        override suspend fun playlists() = SpotifyLibrary.playlists().map {
            AccountPlaylist(it.id, it.name, it.imageUrl, liked = it.id == SpotifyLibrary.LIKED_ID)
        }

        override suspend fun songs(playlist: AccountPlaylist) =
            SpotifyLibrary.tracks(playlist.id).map { ImportLine(it.title, it.artist, it.album.orEmpty(), it.durationMs, it.isrc.orEmpty()) }
    },
    YOUTUBE("YouTube Music", "youtube") {
        override suspend fun playlists(): List<AccountPlaylist> {
            val own = YtMusicRepository.libraryPlaylists().getOrThrow().mapNotNull { item ->
                item.browseId?.takeIf { it != LIKED }?.let { AccountPlaylist(it, item.title, item.thumbnailUrl) }
            }
            return listOf(AccountPlaylist(LIKED, "Liked Music", null, liked = true)) + own
        }

        override suspend fun songs(playlist: AccountPlaylist) =
            YtMusicRepository.browseSongsPaged(playlist.id).getOrThrow()
                .map { ImportLine(it.title, it.artist, it.albumName.orEmpty()) }
    }, ;

    abstract suspend fun playlists(): List<AccountPlaylist>

    abstract suspend fun songs(playlist: AccountPlaylist): List<ImportLine>

    private companion object {
        /** YouTube Music's own list of liked songs. */
        const val LIKED = "VLLM"
    }
}
