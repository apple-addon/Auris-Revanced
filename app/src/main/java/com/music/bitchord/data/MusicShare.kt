package com.music.bitchord.data

import android.content.Context
import android.content.Intent
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.canvas.AppleMusicCanvas
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry

/**
 * The public link of a song, an album, a playlist, an artist or a station.
 *
 * Apple's own addresses, because everybody can open them: with this app they
 * play here ([com.music.bitchord.playback.MusicLink]), without it on Apple's
 * page. Null for what only the listener has, such as a playlist of their own.
 */
internal object MusicShare {
    private const val APPLE = "https://music.apple.com"
    private val NUMBER = Regex("\\d{4,}")

    /** The country whose shop the listener's catalogue is; Apple leads a visitor from elsewhere to their own. */
    private val region: String
        get() = runCatching { AppleAddonDashboard.lastState()?.storefront }.getOrNull()?.lowercase()
            ?.takeIf { it.length == 2 } ?: AppleMusicCanvas.storefront

    fun link(song: Song): String? {
        val key = SourceRegistry.parseTrackKey(song.videoId)
        if (key == null) {
            // A YouTube row is its video; a file of the phone has nothing to share.
            return "https://music.youtube.com/watch?v=${song.videoId}"
                .takeIf { song.localUri == null && YOUTUBE_ID.matches(song.videoId) }
        }
        val id = key.second
        if (id.startsWith("ra.")) return "$APPLE/$region/station/${slug(song.radioName ?: song.title)}/$id"
        if (!NUMBER.matches(id)) return null
        val album = song.albumId?.takeIf { it.startsWith(AppleSources.ALBUM_PREFIX) }?.substringAfterLast(':')
            ?.takeIf(NUMBER::matches)
        return if (album != null) "$APPLE/$region/album/${slug(song.albumName ?: song.title)}/$album?i=$id"
        else "$APPLE/$region/song/${slug(song.title)}/$id"
    }

    fun link(browseId: String?, title: String): String? {
        val id = browseId?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: return null
        fun of(kind: String) = "$APPLE/$region/$kind/${slug(title)}/$id"
        return when {
            browseId.startsWith(AppleSources.ALBUM_PREFIX) -> of("album").takeIf { NUMBER.matches(id) }
            browseId.startsWith(AppleSources.ARTIST_PREFIX) -> of("artist").takeIf { NUMBER.matches(id) }
            browseId.startsWith(AppleSources.MUSIC_VIDEO_PREFIX) -> of("music-video").takeIf { NUMBER.matches(id) }
            browseId.startsWith(AppleSources.STATION_PREFIX) -> of("station").takeIf { id.startsWith("ra.") && !id.startsWith("ra.u-") }
            // "p." is a library's own playlist, which only its owner can open.
            browseId.startsWith(AppleSources.CPAGE_PREFIX) || browseId.startsWith(AppleSources.PAGE_PREFIX) ->
                of("playlist").takeIf { id.startsWith("pl.") }
            else -> null
        }
    }

    /** "Tum Hi Ho (From \"Aashiqui 2\")" as a part of an address; Apple goes by the number behind it. */
    private fun slug(title: String): String =
        title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60).ifBlank { "x" }

    fun send(context: Context, link: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")
}
