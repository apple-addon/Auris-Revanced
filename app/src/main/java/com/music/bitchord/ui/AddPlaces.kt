package com.music.bitchord.ui

import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.RADIO_KIND_EPISODE
import com.music.bitchord.data.model.RADIO_KIND_LIVE
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.SourceRegistry

/** A station or an episode, also one kept before rows said which they are. */
internal val Song.isRadio: Boolean
    get() = radioKind != null || stationId != null

internal val Song.stationId: String?
    get() = SourceRegistry.parseTrackKey(videoId)?.second?.takeIf { it.startsWith("ra.") }

/** A station or episode card as a row a playlist on the phone can hold. */
internal fun radioSong(item: ShelfItem, configId: String): Song? {
    val id = item.stationId ?: return null
    if (!item.isLive && !item.isEpisode) return null
    return Song(
        videoId = SourceRegistry.trackKey(configId, id),
        title = item.title,
        artist = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        radioName = item.title,
        playbackSource = item.title,
        playbackSourceType = PlaybackSourceType.RADIO,
        radioKind = if (item.isLive) RADIO_KIND_LIVE else RADIO_KIND_EPISODE,
        isExplicit = item.explicit.takeIf { it },
        queueTier = QueueTier.CONTEXT,
    )
}

/** One music video or one interview on film: it is played, and has no list of songs to shuffle, queue or download. */
internal fun isSingleVideo(browseId: String?): Boolean = browseId != null &&
    (browseId.startsWith(AppleSources.MUSIC_VIDEO_PREFIX) || browseId.startsWith(AppleSources.VIDEO_EXTRA_PREFIX))

/** What an Apple card opens, from its page id; null for another service's. */
internal fun appleCardType(browseId: String): BrowseType? = when {
    browseId.startsWith(AppleSources.ALBUM_PREFIX) || browseId.startsWith(AppleSources.LIB_ALBUM_PREFIX) -> BrowseType.ALBUM
    browseId.startsWith(AppleSources.ARTIST_PREFIX) -> BrowseType.ARTIST
    browseId.startsWith(AppleSources.PAGE_PREFIX) || browseId.startsWith(AppleSources.CPAGE_PREFIX) -> {
        val id = browseId.removePrefix(AppleSources.PAGE_PREFIX).removePrefix(AppleSources.CPAGE_PREFIX)
        if (id.startsWith("p.") || id.startsWith("pl.")) BrowseType.PLAYLIST else null
    }
    else -> null
}

/** A page of pages, with no songs of its own to play, queue or download. */
internal fun hasNoSongs(browseId: String?): Boolean = browseId != null && listOf(
    AppleSources.GENRE_PREFIX,
    AppleSources.CURATOR_PREFIX,
    AppleSources.MULTIROOM_PREFIX,
).any(browseId::startsWith)

