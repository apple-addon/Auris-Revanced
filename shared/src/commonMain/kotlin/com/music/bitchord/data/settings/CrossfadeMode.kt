package com.music.bitchord.data.settings

/**
 * Apple Music's Crossfade setting: Automatic, Manual or Off.
 *
 * Automatic sets the length from what is playing, Manual uses one length for
 * every song ([com.music.bitchord.playback.AppleCrossfade.MIN_SECONDS] to
 * [com.music.bitchord.playback.AppleCrossfade.MAX_SECONDS]), Off joins songs
 * as they are. The names are stored, so they don't change.
 */
enum class CrossfadeMode { AUTOMATIC, MANUAL, OFF }
