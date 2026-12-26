package com.music.bitchord.ui

/** So many tries pass behind "loading"; then the page says there are none, and goes on asking. */
internal const val LYRICS_TRIES_WAITED_FOR = 3

/** About half an hour of asking; no song on a dead line is worth more. */
internal const val LYRICS_ASKED_AGAIN_MAX = 34

/** The wait before try number [tries] (from 0) for lyrics nobody answered for: 2, 5, 10, 20, 40, then every 60 s. */
internal fun lyricsAskedAgainAfterMs(tries: Int): Long =
    longArrayOf(2_000, 5_000, 10_000, 20_000, 40_000).getOrElse(tries) { 60_000L }
